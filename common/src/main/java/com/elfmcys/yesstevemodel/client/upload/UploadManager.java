package com.elfmcys.yesstevemodel.client.upload;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.util.ResourceCleanupHelper;
import com.google.common.collect.Queues;
import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.Pair;
import it.unimi.dsi.fastutil.objects.ReferenceIntMutablePair;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.ResourceLocation;

import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class UploadManager {

    private static final long UPLOAD_TIME_LIMIT_NS = 4_000_000L;

    private static long textureCounter = 0;

    private static final IdentityHashMap<AbstractTexture, WeakReference<TextureLocatable>> textureCache = new IdentityHashMap<>();

    private static final Queue<Pair<TextureLocatable, AbstractTexture>> pendingUploads = Queues.newArrayDeque();
    private static final Map<AbstractTexture, Integer> uploadPriorities = new IdentityHashMap<>();

    public static void prioritize(AbstractTexture texture, int priority) {
        Integer previous = uploadPriorities.get(texture);
        if (previous != null && previous <= priority) return;
        if (getOrCreateLocatable(texture, false).getResourceLocation().isPresent()) return;
        uploadPriorities.put(texture, priority);
        List<Pair<TextureLocatable, AbstractTexture>> ordered = new ArrayList<>(pendingUploads);
        ordered.sort(Comparator.comparingInt(pair -> uploadPriorities.getOrDefault(pair.right(), 3)));
        pendingUploads.clear();
        pendingUploads.addAll(ordered);
    }

    private static final Map<ResourceLocation, TextureLocatable> namedTextures = new HashMap<>();

    private static final ConcurrentHashMap<AbstractTexture, ReferenceIntMutablePair<ResourceLocation>> expiredTextures = new ConcurrentHashMap<>();

    private static final Queue<ResourceLocation> pendingReleases = Queues.newArrayDeque();

    /** Pack icons keep their stable resource names while sharing the normal upload budget. */
    public static void enqueueNamedTexture(ResourceLocation location, AbstractTexture texture) {
        RenderSystem.assertOnRenderThread();
        cancelNamedUpload(location);
        pendingReleases.removeIf(location::equals);
        TextureLocatable locatable = new TextureLocatable(location, 0, false);
        namedTextures.put(location, locatable);
        if (texture instanceof OuterFileTexture outer) outer.prepareAsync();
        pendingUploads.add(Pair.of(locatable, texture));
    }

    public static boolean isNamedTextureReady(ResourceLocation location) {
        TextureLocatable locatable = namedTextures.get(location);
        return locatable != null && locatable.registered;
    }

    public static void releaseNamedTexture(ResourceLocation location) {
        RenderSystem.assertOnRenderThread();
        cancelNamedUpload(location);
        pendingReleases.add(location);
    }

    private static void cancelNamedUpload(ResourceLocation location) {
        TextureLocatable previous = namedTextures.remove(location);
        if (previous == null) return;
        pendingUploads.removeIf(pair -> {
            if (pair.left() != previous) return false;
            if (pair.right() instanceof OuterFileTexture outer) outer.discardPreparedImage();
            return true;
        });
    }

    public static IResourceLocatable getOrCreateLocatable(AbstractTexture texture, boolean register) {
        return getOrCreateLocatableWithSize(texture, register, 200);
    }

    public static IResourceLocatable getOrCreateLocatableWithSize(AbstractTexture texture, boolean register, int sizeHint) {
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
        ReferenceIntMutablePair<ResourceLocation> removed = expiredTextures.remove(texture);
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
            if (texture instanceof OuterFileTexture outer) outer.prepareAsync();
            pendingUploads.add(Pair.of(locatable, texture));
        }
        return locatable;
    }

    public static void removeTexture(AbstractTexture abstractTexture) {
        RenderSystem.assertOnRenderThread();
        textureCache.remove(abstractTexture);
        uploadPriorities.remove(abstractTexture);
        if (abstractTexture instanceof OuterFileTexture outer) outer.discardPreparedImage();
        pendingUploads.removeIf(pair -> pair.right() == abstractTexture);
    }

    public static void processPendingUploads() {
        RenderSystem.assertOnRenderThread();
        if (!expiredTextures.isEmpty()) {
            Iterator<Map.Entry<AbstractTexture, ReferenceIntMutablePair<ResourceLocation>>> it = expiredTextures.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<AbstractTexture, ReferenceIntMutablePair<ResourceLocation>> next = it.next();
                int iSecondInt = next.getValue().secondInt();
                if (iSecondInt <= 0) {
                    pendingReleases.add(next.getValue().first());
                    it.remove();
                } else {
                    next.getValue().second(iSecondInt - 1);
                }
            }
        }
        long started = System.nanoTime();
        int remaining = pendingUploads.size();
        boolean attemptedUpload = false;
        while (remaining-- > 0 && (!attemptedUpload || System.nanoTime() - started < UPLOAD_TIME_LIMIT_NS)) {
            Pair<TextureLocatable, AbstractTexture> pairPoll = pendingUploads.poll();
            if (pairPoll == null) break;
            if (pairPoll.left().registered) continue;
            if (pairPoll.right() instanceof OuterFileTexture outer && outer.isPreparationPending()) {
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
            ResourceLocation location = pendingReleases.poll();
            if (location == null) break;
            textureManager.release(location);
            performedWork = true;
        }
    }

    private static void registerTexture(AbstractTexture texture, TextureLocatable locatable) {
        if (!locatable.registered) {
            Minecraft.getInstance().getTextureManager().register(locatable.resourceLocation, texture);
            // 1.21.1 loads during register; a failed upload installs the missing-texture fallback.
            if (texture instanceof OuterFileTexture outer && !outer.hasUploadedImage()) return;
            if (locatable.managedLifetime) {
                ResourceCleanupHelper.registerBiCleanup(locatable, locatable.resourceLocation, locatable.resolution, (resourceLocation, num) -> {
                    expiredTextures.put(texture, ReferenceIntMutablePair.of(resourceLocation, num));
                });
            }
            locatable.markRegistered();
            uploadPriorities.remove(texture);
        }
    }

    private static class TextureLocatable implements IResourceLocatable {

        private final ResourceLocation resourceLocation;

        private final int resolution;

        private final boolean managedLifetime;

        private volatile boolean registered;

        public TextureLocatable(ResourceLocation resourceLocation, int resolution) {
            this(resourceLocation, resolution, true);
        }

        private TextureLocatable(ResourceLocation resourceLocation, int resolution, boolean managedLifetime) {
            this.resourceLocation = resourceLocation;
            this.resolution = resolution;
            this.managedLifetime = managedLifetime;
        }

        TextureLocatable(int resolution) {
            this(ResourceLocation.fromNamespaceAndPath(YesSteveModel.MOD_ID, "textures/" + ++textureCounter), resolution);
        }

        @Override
        public Optional<ResourceLocation> getResourceLocation() {
            return this.registered ? Optional.of(this.resourceLocation) : Optional.empty();
        }

        public void markRegistered() {
            this.registered = true;
        }
    }
}
