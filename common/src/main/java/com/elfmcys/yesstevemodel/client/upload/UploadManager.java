package com.elfmcys.yesstevemodel.client.upload;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.renderer.CustomEntityTranslucentRenderType;
import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.google.common.collect.Queues;
import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.Pair;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureProvider;
import net.minecraft.resources.Identifier;

import java.lang.ref.ReferenceQueue;
import java.lang.ref.WeakReference;
import java.util.*;

public class UploadManager {

    private static final long UPLOAD_TIME_LIMIT_NS = 4_000_000L;
    private static final int DEFAULT_PRIORITY = 3;

    private static long textureCounter = 0;

    private static final IdentityHashMap<OuterFileTexture, TextureReference> textureCache = new IdentityHashMap<>();
    private static final ReferenceQueue<TextureLocatable> unusedTextures = new ReferenceQueue<>();

    private static final Queue<Pair<TextureLocatable, OuterFileTexture>> pendingUploads = Queues.newArrayDeque();
    private static final Map<OuterFileTexture, Integer> uploadPriorities = new IdentityHashMap<>();

    private static boolean prioritiesChanged;

    public static void prioritize(OuterFileTexture texture, int priority) {
        Integer previous = uploadPriorities.get(texture);
        if (previous != null && previous <= priority) return;
        getOrCreateLocatable(texture, false);
        TextureReference reference = textureCache.get(texture);
        // A failed upload may still have a live locator, but no consumer for another prepared image.
        if (reference == null || !reference.queued) return;
        uploadPriorities.put(texture, priority);
        texture.prepareForUpload(priority);
        prioritiesChanged = true;
    }

    private static void orderPendingUploads() {
        if (!prioritiesChanged) return;
        prioritiesChanged = false;
        if (pendingUploads.size() < 2) return;
        List<Pair<TextureLocatable, OuterFileTexture>> ordered = new ArrayList<>(pendingUploads);
        ordered.sort(Comparator.comparingInt(pair -> uploadPriorities.getOrDefault(pair.right(), DEFAULT_PRIORITY)));
        pendingUploads.clear();
        pendingUploads.addAll(ordered);
    }

    private static final Map<Identifier, TextureLocatable> namedTextures = new HashMap<>();

    private static final List<TextureReference> expiredTextures = new ArrayList<>();
    private static final Queue<Release> pendingReleases = Queues.newArrayDeque();

    private record Release(Identifier location, TextureReference reference) {}

    private static final class TextureReference extends WeakReference<TextureLocatable> {
        final OuterFileTexture texture;
        final Identifier location;
        int remainingTicks;
        boolean registered;
        boolean queued;

        TextureReference(TextureLocatable locatable, OuterFileTexture texture) {
            super(locatable, unusedTextures);
            this.texture = texture;
            location = locatable.resourceLocation;
            remainingTicks = locatable.resolution;
            registered = locatable.registered;
        }
    }

    /** Pack icons keep their stable resource names while sharing the normal upload budget. */
    public static void enqueueNamedTexture(Identifier location, OuterFileTexture texture) {
        RenderSystem.assertOnRenderThread();
        cancelNamedUpload(location);
        pendingReleases.removeIf(release -> release.location.equals(location));
        TextureLocatable locatable = new TextureLocatable(location, 0, false);
        namedTextures.put(location, locatable);
        texture.prepareForUpload(DEFAULT_PRIORITY);
        pendingUploads.add(Pair.of(locatable, texture));
    }

    public static boolean isNamedTextureReady(Identifier location) {
        TextureLocatable locatable = namedTextures.get(location);
        return locatable != null && locatable.registered;
    }

    public static void releaseNamedTexture(Identifier location) {
        RenderSystem.assertOnRenderThread();
        cancelNamedUpload(location);
        pendingReleases.add(new Release(location, null));
    }

    private static void cancelNamedUpload(Identifier location) {
        TextureLocatable previous = namedTextures.remove(location);
        if (previous == null) return;
        pendingUploads.removeIf(pair -> {
            if (pair.left() != previous) return false;
            pair.right().discardPreparedImage();
            return true;
        });
    }

    public static IResourceLocatable getOrCreateLocatable(OuterFileTexture texture, boolean register) {
        return getOrCreateLocatableWithSize(texture, register, 200);
    }

    public static IResourceLocatable getOrCreateLocatableWithSize(OuterFileTexture texture, boolean register, int sizeHint) {
        RenderSystem.assertOnRenderThread();
        TextureReference reference = textureCache.get(texture);
        if (reference != null) {
            TextureLocatable locatable = reference.get();
            if (locatable != null) {
                if (register && !locatable.registered) {
                    registerTexture(texture, locatable);
                }
                return locatable;
            }
            // During the grace period the provider and GPU image are still usable. A fresh reference
            // also invalidates a stale expiry already queued for this location.
            if (reference.registered) {
                locatable = new TextureLocatable(reference.location, sizeHint);
                locatable.markRegistered();
                textureCache.put(texture, new TextureReference(locatable, texture));
                return locatable;
            }
        }
        TextureLocatable locatable = new TextureLocatable(sizeHint);
        // Iris owns its PBR copies; registering suffixes here also uploaded unused duplicates.
        reference = new TextureReference(locatable, texture);
        textureCache.put(texture, reference);
        if (register) {
            registerTexture(texture, locatable);
        } else {
            reference.queued = true;
            texture.prepareForUpload(DEFAULT_PRIORITY);
            pendingUploads.add(Pair.of(locatable, texture));
        }
        return locatable;
    }

    public static void removeTexture(OuterFileTexture abstractTexture) {
        RenderSystem.assertOnRenderThread();
        TextureReference reference = textureCache.get(abstractTexture);
        if (reference != null && !reference.registered) textureCache.remove(abstractTexture);
        uploadPriorities.remove(abstractTexture);
        abstractTexture.discardPreparedImage();
        pendingUploads.removeIf(pair -> pair.right() == abstractTexture);
    }

    private static void collectExpiredTextures() {
        for (TextureReference ref; (ref = (TextureReference) unusedTextures.poll()) != null; ) {
            if (textureCache.get(ref.texture) != ref) continue;
            if (ref.registered) expiredTextures.add(ref);
            else textureCache.remove(ref.texture);
        }
        expiredTextures.removeIf(ref -> {
            if (textureCache.get(ref.texture) != ref) return true;
            if (ref.remainingTicks-- > 0) return false;
            pendingReleases.add(new Release(ref.location, ref));
            return true;
        });
    }

    public static void processPendingUploads() {
        RenderSystem.assertOnRenderThread();
        collectExpiredTextures();
        // A gallery page can promote many textures between drains. Sort the queue once.
        orderPendingUploads();
        long started = System.nanoTime();
        int remaining = pendingUploads.size();
        boolean attemptedUpload = false;
        while (remaining-- > 0 && (!attemptedUpload || System.nanoTime() - started < UPLOAD_TIME_LIMIT_NS)) {
            Pair<TextureLocatable, OuterFileTexture> pairPoll = pendingUploads.poll();
            if (pairPoll == null) break;
            if (pairPoll.left().registered) continue;
            if (pairPoll.right().isPreparationPending()) {
                pendingUploads.add(pairPoll);
                // Inspect each queued texture once; an unfinished decode never blocks a ready upload.
                continue;
            }
            attemptedUpload = true;
            registerTexture(pairPoll.right(), pairPoll.left());
        }

        // A queue full of decoding PNGs must not prevent expired GPU textures from being released.
        // The first ready upload (or release, if no upload is ready) always makes progress.
        TextureManager textureManager = Minecraft.getInstance().getTextureManager();
        boolean performedWork = attemptedUpload;
        while (!performedWork || System.nanoTime() - started < UPLOAD_TIME_LIMIT_NS) {
            Release release = pendingReleases.poll();
            if (release == null) break;
            TextureReference ref = release.reference;
            if (ref != null && !textureCache.remove(ref.texture, ref)) continue;
            textureManager.release(release.location);
            performedWork = true;
        }
    }

    private static void registerTexture(OuterFileTexture texture, TextureLocatable locatable) {
        if (locatable.registered) return;
        TextureReference reference = locatable.managedLifetime ? textureCache.get(texture) : null;
        if (reference != null && reference.get() != locatable) return;
        if (reference != null) reference.queued = false;
        uploadPriorities.remove(texture);
        if (!texture.doLoad()) return;
        TextureManager textureManager = Minecraft.getInstance().getTextureManager();
        Identifier location = locatable.resourceLocation;
        textureManager.registerProvider(location, new OuterFileTextureProvider(texture, location));
        if (textureManager.getTexture(location) != texture) return;
        if (reference != null) reference.registered = true;
        locatable.markRegistered();
    }

    private static final class OuterFileTextureProvider implements TextureProvider<TextureContents, OuterFileTexture> {
        private final OuterFileTexture texture;
        private final Identifier location;

        private OuterFileTextureProvider(OuterFileTexture texture, Identifier location) {
            this.texture = texture;
            this.location = location;
        }

        @Override
        public TextureContents prepareState(net.minecraft.server.packs.resources.ResourceManager resourceManager,
                                            Identifier location) {
            return null;
        }

        @Override
        public TextureContents missingState() {
            return null;
        }

        @Override
        public OuterFileTexture createTexture(TextureContents contents, Identifier location) {
            if (!texture.ensureLoaded()) {
                throw new IllegalStateException("Failed to upload YSM texture " + location);
            }
            return texture;
        }

        @Override
        public void dumpContents(Identifier location, java.nio.file.Path path, OuterFileTexture handle) {
        }

        @Override
        public void releaseTexture(OuterFileTexture handle) {
            try {
                handle.close();
            } finally {
                CustomEntityTranslucentRenderType.release(location);
            }
        }
    }

    private static class TextureLocatable implements IResourceLocatable {

        private final Identifier resourceLocation;

        private final int resolution;

        private final boolean managedLifetime;

        private volatile boolean registered;

        public TextureLocatable(Identifier resourceLocation, int resolution) {
            this(resourceLocation, resolution, true);
        }

        private TextureLocatable(Identifier resourceLocation, int resolution, boolean managedLifetime) {
            this.resourceLocation = resourceLocation;
            this.resolution = resolution;
            this.managedLifetime = managedLifetime;
        }

        TextureLocatable(int resolution) {
            this(Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "textures/" + ++textureCounter), resolution);
        }

        @Override
        public Optional<Identifier> getResourceLocation() {
            return this.registered ? Optional.of(this.resourceLocation) : Optional.empty();
        }

        public void markRegistered() {
            this.registered = true;
        }
    }
}
