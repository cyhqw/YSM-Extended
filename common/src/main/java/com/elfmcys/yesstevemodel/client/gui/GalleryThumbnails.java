package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.ClientModelBlacklist;
import com.elfmcys.yesstevemodel.client.ClientOnlyMode;
import com.elfmcys.yesstevemodel.config.ModelFolders;
import com.elfmcys.yesstevemodel.model.cache.ModelCacheStore;
import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.client.upload.IResourceLocatable;
import com.elfmcys.yesstevemodel.client.upload.UploadManager;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Keeps the last rendered card preview for models selected across gallery pages. */
public final class GalleryThumbnails implements AutoCloseable {
    private static final int MAX_CAPTURE_SIZE = 256;
    // One full gallery page can be marked at once. Reserve slots before creating GPU buffers.
    private static final int MAX_CAPTURES = 64;
    private static final int MAX_READS = 16;
    private static final Semaphore CAPTURE_SLOTS = new Semaphore(MAX_CAPTURES);
    private static final Semaphore READ_SLOTS = new Semaphore(MAX_READS);
    private static final ThreadPoolExecutor WORKER = new ThreadPoolExecutor(0, 1, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(MAX_CAPTURES + MAX_READS + 2),
            Thread.ofPlatform().daemon().name("YSM Gallery Thumbnails").factory());
    private static final byte[] DELETE = new byte[0];
    private static final Map<PreviewKey, byte[]> DISK_CHANGES = new ConcurrentHashMap<>();
    private static final AtomicBoolean FLUSH_QUEUED = new AtomicBoolean();
    private static final Set<GalleryThumbnails> INSTANCES = ConcurrentHashMap.newKeySet();
    // Only the client thread touches these requests, including work surviving a screen close.
    private static final Map<PreviewKey, CaptureRequest> IN_FLIGHT = new HashMap<>();
    private static long nextTexture;
    private final String namespace = currentNamespace();
    private final Map<String, RenderTarget> targets = new HashMap<>();
    private final ArrayDeque<RenderTarget> spareTargets = new ArrayDeque<>();
    private final Map<String, byte[]> captures = new HashMap<>();
    private final Map<String, ThumbnailTexture> textures = new HashMap<>();
    private final Set<String> missing = new HashSet<>();
    private final Map<String, Object> reading = new HashMap<>();
    private final Set<String> requested = new HashSet<>();
    private boolean closed;

    public GalleryThumbnails() { INSTANCES.add(this); }

    private static String currentNamespace() {
        Minecraft client = Minecraft.getInstance();
        if (client.getSingleplayerServer() != null || ClientOnlyMode.isActive()) return "local";
        var server = client.getCurrentServer();
        if (server != null) return "server:" + server.ip;
        var listener = client.getConnection();
        return listener == null ? "local" : "server:" + listener.getConnection().getRemoteAddress();
    }

    /** The immediate renderer keeps the last complete preview until its card leaves the page. */
    public RenderTarget previewTarget(String id, int width, int height) {
        RenderTarget target = targets.get(id);
        if (target == null) {
            target = spareTargets.pollFirst();
            if (target == null) {
                target = new TextureTarget(width, height, true, Minecraft.ON_OSX);
                target.setClearColor(0, 0, 0, 0);
            }
            targets.put(id, target);
        }
        if (target.width != width || target.height != height) {
            target.resize(width, height, Minecraft.ON_OSX);
        }
        return target;
    }

    void releaseTarget(String id) {
        RenderTarget target = targets.remove(id);
        if (target != null) spareTargets.addLast(target);
    }

    // Cards share one size per page. Reuse released attachments before trimming the surplus.
    void finishFrame() {
        if (spareTargets.isEmpty()) return;
        while (!spareTargets.isEmpty()) spareTargets.removeLast().destroyBuffers();
        Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
    }

    void requestCapture(String id) {
        RenderSystem.assertOnRenderThread();
        RenderTarget target = targets.get(id);
        if (closed || target == null || captures.containsKey(id)) return;
        PreviewKey key = new PreviewKey(namespace, id);
        if (IN_FLIGHT.containsKey(key) || !CAPTURE_SLOTS.tryAcquire()) return;

        CaptureRequest request = new CaptureRequest(key);
        int previousRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int previousPack = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
        int buffer = GL15.glGenBuffers();
        boolean queued = false;
        try {
            int width = target.width, height = target.height;
            int size = Math.multiplyExact(Math.multiplyExact(width, height), 4);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, target.frameBufferId);
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
            GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, size, GL15.GL_STREAM_READ);
            GL11.glReadPixels(0, 0, width, height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, 0L);
            IN_FLIGHT.put(key, request);
            requested.add(id);
            // Queue the mapping after this frame, even if the screen closes before the next draw.
            Minecraft.getInstance().tell(() -> finishCapture(id, request, buffer, width, height));
            queued = true;
        } catch (RuntimeException error) {
            YesSteveModel.LOGGER.warn("[YSM] Failed to capture the last model preview frame for {}", id, error);
        } finally {
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, previousPack);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead);
            if (!queued) {
                IN_FLIGHT.remove(key);
                GL15.glDeleteBuffers(buffer);
                CAPTURE_SLOTS.release();
            }
        }
    }

    private void finishCapture(String id, CaptureRequest request, int buffer, int pixelWidth, int pixelHeight) {
        RenderSystem.assertOnRenderThread();
        int previousPack = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
        boolean queued = false;
        try {
            if (IN_FLIGHT.get(request.key) != request || (closed && !ClientModelBlacklist.isDisabled(id))) return;
            byte[] pixels = new byte[pixelWidth * pixelHeight * 4];
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, buffer);
            var mapped = GL30.glMapBufferRange(GL21.GL_PIXEL_PACK_BUFFER, 0, pixels.length, GL30.GL_MAP_READ_BIT);
            if (mapped == null) return;
            try {
                mapped.get(pixels);
            } finally {
                GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER);
            }
            WORKER.execute(() -> encodeCapture(id, request, pixels, pixelWidth, pixelHeight));
            queued = true;
        } catch (RuntimeException error) {
            YesSteveModel.LOGGER.warn("[YSM] Failed to read model preview pixels for {}", id, error);
        } finally {
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, previousPack);
            GL15.glDeleteBuffers(buffer);
            if (!queued) {
                if (IN_FLIGHT.get(request.key) == request) IN_FLIGHT.remove(request.key);
                CAPTURE_SLOTS.release();
            }
        }
    }

    private void encodeCapture(String id, CaptureRequest request, byte[] pixels, int pixelWidth, int pixelHeight) {
        byte[] image = null;
        try {
            image = encodePng(pixels, pixelWidth, pixelHeight);
        } catch (IOException | RuntimeException error) {
            YesSteveModel.LOGGER.warn("[YSM] Failed to encode the model preview for {}", id, error);
        } finally {
            byte[] result = image;
            Minecraft.getInstance().execute(() -> {
                CAPTURE_SLOTS.release();
                if (IN_FLIGHT.get(request.key) != request) return;
                IN_FLIGHT.remove(request.key);
                if (result == null) return;
                if (ClientModelBlacklist.isDisabled(id)) queueChange(request.key, result);
                if (requested.contains(id)) {
                    captures.put(id, result);
                    release(id);
                }
            });
        }
    }

    private static byte[] encodePng(byte[] pixels, int pixelWidth, int pixelHeight) throws IOException {
        BufferedImage image = new BufferedImage(pixelWidth, pixelHeight, BufferedImage.TYPE_INT_ARGB);
        for (int row = 0; row < pixelHeight; row++) {
            int targetY = pixelHeight - row - 1;
            for (int column = 0; column < pixelWidth; column++) {
                int offset = (row * pixelWidth + column) * 4;
                int red = pixels[offset] & 255, green = pixels[offset + 1] & 255;
                int blue = pixels[offset + 2] & 255, alpha = pixels[offset + 3] & 255;
                // The card target holds premultiplied alpha. PNGs and GUI blits use straight alpha.
                if (alpha == 0) continue;
                if (alpha < 255) {
                    red = Math.min(255, (red * 255 + alpha / 2) / alpha);
                    green = Math.min(255, (green * 255 + alpha / 2) / alpha);
                    blue = Math.min(255, (blue * 255 + alpha / 2) / alpha);
                }
                int gray = (54 * red + 183 * green + 19 * blue) >> 8;
                image.setRGB(column, targetY, alpha << 24 | ((red + 3 * gray) / 4) << 16
                        | ((green + 3 * gray) / 4) << 8 | (blue + 3 * gray) / 4);
            }
        }
        int maxEdge = Math.max(pixelWidth, pixelHeight);
        if (maxEdge > MAX_CAPTURE_SIZE) {
            double scale = (double) MAX_CAPTURE_SIZE / maxEdge;
            int resizedWidth = Math.max(1, (int) Math.round(pixelWidth * scale));
            int resizedHeight = Math.max(1, (int) Math.round(pixelHeight * scale));
            BufferedImage resized = new BufferedImage(resizedWidth, resizedHeight, BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = resized.createGraphics();
            try {
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                graphics.drawImage(image, 0, 0, resizedWidth, resizedHeight, null);
            } finally { graphics.dispose(); }
            image = resized;
        }
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "PNG", output);
        return output.toByteArray();
    }

    IResourceLocatable get(String id, boolean disabled) {
        if (closed || !disabled || missing.contains(id)) return null;
        IResourceLocatable cached = textures.get(id);
        if (cached != null) return cached;
        byte[] image = captures.get(id);
        if (image == null) {
            if (!reading.containsKey(id)) {
                PreviewKey key = new PreviewKey(namespace, id);
                if (!IN_FLIGHT.containsKey(key)) requestRead(key);
            }
            return null;
        }
        ResourceLocation location = ResourceLocation.fromNamespaceAndPath(YesSteveModel.MOD_ID, "disabled_previews/" + ++nextTexture);
        UploadManager.enqueueNamedTexture(location, new OuterFileTexture(image));
        ThumbnailTexture texture = new ThumbnailTexture(location);
        textures.put(id, texture);
        return texture;
    }

    private void requestRead(PreviewKey key) {
        if (!READ_SLOTS.tryAcquire()) return;
        String id = key.id;
        Object token = new Object();
        reading.put(id, token);
        WORKER.execute(() -> {
            byte[] image = readPersisted(key);
            Minecraft.getInstance().execute(() -> {
                READ_SLOTS.release();
                if (!reading.remove(id, token)) return;
                if (image == null) missing.add(id);
                else captures.put(id, image);
            });
        });
    }

    void forget(String id) {
        PreviewKey key = new PreviewKey(namespace, id);
        IN_FLIGHT.remove(key);
        discard(id);
        queueChange(key, DELETE);
    }

    private void discard(String id) {
        requested.remove(id);
        captures.remove(id);
        release(id);
    }

    public static void deletePersisted(Collection<String> ids) {
        String namespace = currentNamespace();
        for (String id : ids) {
            PreviewKey key = new PreviewKey(namespace, id);
            IN_FLIGHT.remove(key);
            for (GalleryThumbnails thumbnails : INSTANCES) {
                if (namespace.equals(thumbnails.namespace)) thumbnails.discard(id);
            }
            queueChange(key, DELETE);
        }
    }

    public static void persistCaptured(Collection<String> ids) {
        String namespace = currentNamespace();
        for (GalleryThumbnails thumbnails : INSTANCES) {
            if (!namespace.equals(thumbnails.namespace)) continue;
            ids.forEach(id -> {
                byte[] image = thumbnails.captures.get(id);
                if (image != null) queueChange(new PreviewKey(thumbnails.namespace, id), image);
            });
        }
    }

    private static void queueChange(PreviewKey key, byte[] image) {
        DISK_CHANGES.put(key, image);
        scheduleFlush();
    }

    // A single writer applies changes in order. Multiple re-enables or captures of the same ID
    // only need the latest outcome while a batch is waiting behind PNG conversions.
    private static void scheduleFlush() {
        if (!FLUSH_QUEUED.compareAndSet(false, true)) return;
        WORKER.execute(() -> {
            try {
                DISK_CHANGES.forEach((key, image) -> {
                    if (!DISK_CHANGES.remove(key, image)) return;
                    if (image == DELETE) deletePersisted(key);
                    else persist(key, image);
                });
            } finally {
                FLUSH_QUEUED.set(false);
                if (!DISK_CHANGES.isEmpty()) scheduleFlush();
            }
        });
    }

    private static Path previewPath(PreviewKey key) {
        String identity = key.namespace + '\0' + key.id;
        return ModelFolders.CACHE.resolve("disabled_previews")
                .resolve(ModelCacheStore.digest(identity.getBytes(StandardCharsets.UTF_8)) + ".png");
    }

    private static byte[] readPersisted(PreviewKey key) {
        try {
            byte[] queued = DISK_CHANGES.get(key);
            if (queued != null) return queued == DELETE ? null : queued;
            Path path = previewPath(key);
            return Files.isRegularFile(path) ? Files.readAllBytes(path) : null;
        } catch (IOException | RuntimeException error) {
            YesSteveModel.LOGGER.warn("[YSM] Failed to read the saved model preview for {}", key.id, error);
            return null;
        }
    }

    private static void persist(PreviewKey key, byte[] image) {
        try {
            ModelCacheStore.writeAtomic(previewPath(key), image);
        } catch (IOException | RuntimeException error) {
            YesSteveModel.LOGGER.warn("[YSM] Failed to save the model preview for {}", key.id, error);
        }
    }

    private static void deletePersisted(PreviewKey key) {
        try { Files.deleteIfExists(previewPath(key)); }
        catch (IOException | RuntimeException error) {
            YesSteveModel.LOGGER.warn("[YSM] Failed to delete the saved model preview for {}", key.id, error);
        }
    }

    void retain(Set<String> visible, Set<String> selected) {
        missing.retainAll(visible);
        reading.keySet().retainAll(visible);
        requested.removeIf(id -> !visible.contains(id) && !selected.contains(id));
        captures.keySet().removeIf(id -> !visible.contains(id) && !selected.contains(id));
        // Keep selected captures across pages, but only own textures for visible cards.
        for (String id : Set.copyOf(textures.keySet())) {
            if (!visible.contains(id)) release(id);
        }
    }

    private void release(String id) {
        reading.remove(id);
        missing.remove(id);
        ThumbnailTexture texture = textures.remove(id);
        if (texture != null) UploadManager.releaseNamedTexture(texture.location);
    }

    @Override public void close() {
        closed = true;
        INSTANCES.remove(this);
        textures.values().forEach(texture -> UploadManager.releaseNamedTexture(texture.location));
        spareTargets.addAll(targets.values());
        targets.clear();
        finishFrame();
        missing.clear(); textures.clear(); captures.clear();
        reading.clear(); requested.clear();
    }

    private record PreviewKey(String namespace, String id) {}
    private record CaptureRequest(PreviewKey key) {}

    private record ThumbnailTexture(ResourceLocation location) implements IResourceLocatable {
        @Override public Optional<ResourceLocation> getResourceLocation() {
            return UploadManager.isNamedTextureReady(location) ? Optional.of(location) : Optional.empty();
        }
    }
}
