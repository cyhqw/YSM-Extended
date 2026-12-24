package com.elfmcys.yesstevemodel.client.upload;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.util.ResourceCleanupHelper;
import com.google.common.collect.Queues;
import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.Pair;
import it.unimi.dsi.fastutil.objects.ReferenceIntMutablePair;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureProvider;
import net.minecraft.resources.Identifier;

import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class UploadManager {

    private static final long UPLOAD_TIME_LIMIT_NS = 4_000_000L;

    private static long textureCounter = 0;

    private static final IdentityHashMap<OuterFileTexture, WeakReference<TextureLocatable>> textureCache = new IdentityHashMap<>();

    private static final Queue<Pair<TextureLocatable, OuterFileTexture>> pendingUploads = Queues.newArrayDeque();
    private static final Map<OuterFileTexture, Integer> uploadPriorities = new IdentityHashMap<>();

    private static boolean prioritiesChanged;

    public static void prioritize(OuterFileTexture texture, int priority) {
        Integer previous = uploadPriorities.get(texture);
        if (previous != null && previous <= priority) return;
        if (getOrCreateLocatable(texture, false).getResourceLocation().isPresent()) return;
        uploadPriorities.put(texture, priority);
        prioritiesChanged = true;
    }

    private static void orderPendingUploads() {
        if (!prioritiesChanged) return;
        prioritiesChanged = false;
        if (pendingUploads.size() < 2) return;
        List<Pair<TextureLocatable, OuterFileTexture>> ordered = new ArrayList<>(pendingUploads);
        ordered.sort(Comparator.comparingInt(pair -> uploadPriorities.getOrDefault(pair.right(), 3)));
        pendingUploads.clear();
        pendingUploads.addAll(ordered);
    }

    private static final Map<Identifier, TextureLocatable> namedTextures = new HashMap<>();

    private static final ConcurrentHashMap<OuterFileTexture, ReferenceIntMutablePair<Identifier>> expiredTextures = new ConcurrentHashMap<>();

    private static final Queue<Identifier> pendingReleases = Queues.newArrayDeque();

    /** Pack icons keep their stable resource names while sharing the normal upload budget. */
    public static void enqueueNamedTexture(Identifier location, OuterFileTexture texture) {
        RenderSystem.assertOnRenderThread();
        cancelNamedUpload(location);
        pendingReleases.removeIf(location::equals);
        TextureLocatable locatable = new TextureLocatable(location, 0, false);
        namedTextures.put(location, locatable);
        texture.prepareAsync();
        pendingUploads.add(Pair.of(locatable, texture));
    }

    public static boolean isNamedTextureReady(Identifier location) {
        TextureLocatable locatable = namedTextures.get(location);
        return locatable != null && locatable.registered;
    }

    public static void releaseNamedTexture(Identifier location) {
        RenderSystem.assertOnRenderThread();
        cancelNamedUpload(location);
        pendingReleases.add(location);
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
        WeakReference<TextureLocatable> weakReference = textureCache.get(texture);
        if (weakReference != null) {
            TextureLocatable locatable = weakReference.get();
            if (locatable != null) {
                if (register && !locatable.registered) {
                    registerTexture(texture, locatable);
                }
                return locatable;
            }
            textureCache.remove(texture);
        }
        ReferenceIntMutablePair<Identifier> removed = expiredTextures.remove(texture);
        TextureLocatable locatable;
        if (removed != null) {
            locatable = new TextureLocatable(removed.first(), sizeHint);
        } else {
            locatable = new TextureLocatable(sizeHint);
        }
        // Iris owns its PBR copies; registering suffixes here also uploaded unused duplicates.
        textureCache.put(texture, new WeakReference<>(locatable));
        if (register) {
            registerTexture(texture, locatable);
        } else {
            texture.prepareAsync();
            pendingUploads.add(Pair.of(locatable, texture));
        }
        return locatable;
    }

    public static void removeTexture(OuterFileTexture abstractTexture) {
        RenderSystem.assertOnRenderThread();
        textureCache.remove(abstractTexture);
        uploadPriorities.remove(abstractTexture);
        abstractTexture.discardPreparedImage();
        pendingUploads.removeIf(pair -> pair.right() == abstractTexture);
    }

    public static void processPendingUploads() {
        RenderSystem.assertOnRenderThread();
        if (!expiredTextures.isEmpty()) {
            Iterator<Map.Entry<OuterFileTexture, ReferenceIntMutablePair<Identifier>>> it = expiredTextures.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<OuterFileTexture, ReferenceIntMutablePair<Identifier>> next = it.next();
                int iSecondInt = next.getValue().secondInt();
                if (iSecondInt <= 0) {
                    pendingReleases.add(next.getValue().first());
                    it.remove();
                } else {
                    next.getValue().second(iSecondInt - 1);
                }
            }
        }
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
            Identifier location = pendingReleases.poll();
            if (location == null) break;
            textureManager.release(location);
            performedWork = true;
        }
    }

    private static void registerTexture(OuterFileTexture texture, TextureLocatable locatable) {
        if (!locatable.registered) {
            if (!texture.doLoad()) return;
            TextureManager textureManager = Minecraft.getInstance().getTextureManager();
            textureManager.registerProvider(locatable.resourceLocation, new OuterFileTextureProvider(texture));
            if (textureManager.getTexture(locatable.resourceLocation) != texture) return;
            if (locatable.managedLifetime) {
                ResourceCleanupHelper.registerBiCleanup(locatable, locatable.resourceLocation, locatable.resolution, (resourceLocation, num) -> {
                    expiredTextures.put(texture, ReferenceIntMutablePair.of(resourceLocation, num));
                });
            }
            locatable.markRegistered();
            uploadPriorities.remove(texture);
        }
    }

    private static final class OuterFileTextureProvider implements TextureProvider<TextureContents, OuterFileTexture> {
        private final OuterFileTexture texture;

        private OuterFileTextureProvider(OuterFileTexture texture) {
            this.texture = texture;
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
            handle.close();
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
