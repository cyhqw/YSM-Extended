package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.ClientModelBlacklist;
import com.elfmcys.yesstevemodel.config.ModelFolders;
import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.client.upload.IResourceLocatable;
import com.elfmcys.yesstevemodel.client.upload.UploadManager;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Collection;
import java.util.Map;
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
    private static final Map<String, byte[]> DISK_CHANGES = new ConcurrentHashMap<>();
    private static final AtomicBoolean FLUSH_QUEUED = new AtomicBoolean();
    private static final Set<GalleryThumbnails> INSTANCES = ConcurrentHashMap.newKeySet();
    // Only the client thread touches these requests, including work surviving a screen close.
    private static final Map<String, CaptureRequest> IN_FLIGHT = new HashMap<>();
    private final Map<String, byte[]> captures = new HashMap<>();
    private final Map<String, IResourceLocatable> textures = new HashMap<>();
    private final Map<String, OuterFileTexture> owned = new HashMap<>();
    private final Set<String> missing = new HashSet<>();
    private final Map<String, Object> reading = new HashMap<>();
    private final Map<String, Long> requestedFrames = new HashMap<>();
    private final Map<String, CaptureRequest> pending = new HashMap<>();
    private boolean closed;

    public GalleryThumbnails() { INSTANCES.add(this); }

    boolean hasCapture(String id) {
        return captures.containsKey(id) || pending.containsKey(id) || IN_FLIGHT.containsKey(id);
    }

    void requestCapture(String id, long frame, int x, int y, int width, int height) {
        if (closed || requestedFrames.getOrDefault(id, -1L) == frame) return;
        requestedFrames.put(id, frame);
        pending.put(id, new CaptureRequest(x, y, width, height));
    }

    void capturePending() {
        if (pending.isEmpty()) return;
        pending.forEach(this::capture);
        pending.clear();
    }

    public static void capturePendingAfterGuiRender() {
        for (GalleryThumbnails thumbnails : INSTANCES) thumbnails.capturePending();
    }

    void capturePendingImmediately() { capturePending(); }

    private void capture(String id, CaptureRequest request) {
        RenderSystem.assertOnRenderThread();
        if (!CAPTURE_SLOTS.tryAcquire()) return;
        boolean queued = false;
        try {
            Minecraft minecraft = Minecraft.getInstance();
            var window = minecraft.getWindow();
            RenderTarget target = minecraft.gameRenderer.mainRenderTarget();
            int guiWidth = window.getGuiScaledWidth();
            int guiHeight = window.getGuiScaledHeight();
            int left = (int) Math.floor((double) request.x * target.width / guiWidth);
            int right = (int) Math.ceil((double) (request.x + request.width) * target.width / guiWidth);
            int top = (int) Math.floor((double) request.y * target.height / guiHeight);
            int bottom = (int) Math.ceil((double) (request.y + request.height) * target.height / guiHeight);
            left = Math.clamp(left, 0, target.width); right = Math.clamp(right, 0, target.width);
            top = Math.clamp(top, 0, target.height); bottom = Math.clamp(bottom, 0, target.height);
            int pixelWidth = right - left, pixelHeight = bottom - top;
            if (pixelWidth <= 0 || pixelHeight <= 0) return;

            int bufferSize = Math.multiplyExact(Math.multiplyExact(pixelWidth, pixelHeight), 4);
            GpuBuffer buffer = RenderSystem.getDevice().createBuffer(
                    () -> "YSM GUI thumbnail readback",
                    GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST,
                    bufferSize);
            try {
                RenderSystem.getDevice().createCommandEncoder().copyTextureToBuffer(target.getColorTexture(), buffer, 0L,
                        0, left, target.height - bottom, pixelWidth, pixelHeight);
                IN_FLIGHT.put(id, request);
                RenderSystem.queueFencedTask(() -> finishCapture(id, request, buffer, pixelWidth, pixelHeight));
                queued = true;
            } catch (RuntimeException | Error error) {
                if (IN_FLIGHT.get(id) == request) IN_FLIGHT.remove(id);
                buffer.close();
                throw error;
            }
        } catch (Exception error) {
            YesSteveModel.LOGGER.warn("[YSM] Failed to capture the last model preview frame for {}", id, error);
        } finally {
            if (!queued) CAPTURE_SLOTS.release();
        }
    }

    private void finishCapture(String id, CaptureRequest request, GpuBuffer buffer, int pixelWidth, int pixelHeight) {
        RenderSystem.assertOnRenderThread();
        boolean queued = false;
        try (buffer) {
            if (IN_FLIGHT.get(id) != request || (closed && !ClientModelBlacklist.isDisabled(id))) return;
            byte[] pixels = new byte[pixelWidth * pixelHeight * 4];
            try (var mapped = buffer.map(true, false)) {
                mapped.data().get(0, pixels);
            }
            WORKER.execute(() -> encodeCapture(id, request, pixels, pixelWidth, pixelHeight));
            queued = true;
        } catch (Exception error) {
            YesSteveModel.LOGGER.warn("[YSM] Failed to read model preview pixels for {}", id, error);
        } finally {
            if (!queued) {
                if (IN_FLIGHT.get(id) == request) IN_FLIGHT.remove(id);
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
                if (IN_FLIGHT.get(id) != request) return;
                IN_FLIGHT.remove(id);
                if (result == null) return;
                if (ClientModelBlacklist.isDisabled(id)) queueChange(id, result);
                if (requestedFrames.containsKey(id)) {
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
            if (!IN_FLIGHT.containsKey(id) && !reading.containsKey(id)) requestRead(id);
            return null;
        }
        OuterFileTexture texture = new OuterFileTexture(image);
        IResourceLocatable location = UploadManager.getOrCreateLocatableWithSize(texture, false, MAX_CAPTURE_SIZE);
        owned.put(id, texture);
        textures.put(id, location);
        return location;
    }

    private void requestRead(String id) {
        if (!READ_SLOTS.tryAcquire()) return;
        Object token = new Object();
        reading.put(id, token);
        WORKER.execute(() -> {
            byte[] image = readPersisted(id);
            Minecraft.getInstance().execute(() -> {
                READ_SLOTS.release();
                if (!reading.remove(id, token)) return;
                if (image == null) missing.add(id);
                else captures.put(id, image);
            });
        });
    }

    void forget(String id) {
        IN_FLIGHT.remove(id);
        discard(id);
        queueChange(id, DELETE);
    }

    private void discard(String id) {
        requestedFrames.remove(id);
        pending.remove(id);
        captures.remove(id);
        release(id);
    }

    public static void deletePersisted(Collection<String> ids) {
        for (String id : ids) {
            IN_FLIGHT.remove(id);
            for (GalleryThumbnails thumbnails : INSTANCES) thumbnails.discard(id);
            queueChange(id, DELETE);
        }
    }

    public static void persistCaptured(Collection<String> ids) {
        for (GalleryThumbnails thumbnails : INSTANCES) {
            ids.forEach(id -> {
                byte[] image = thumbnails.captures.get(id);
                if (image != null) queueChange(id, image);
            });
        }
    }

    private static void queueChange(String id, byte[] image) {
        DISK_CHANGES.put(id, image);
        scheduleFlush();
    }

    // A single writer applies changes in order. Multiple re-enables or captures of the same ID
    // only need the latest outcome while a batch is waiting behind PNG conversions.
    private static void scheduleFlush() {
        if (!FLUSH_QUEUED.compareAndSet(false, true)) return;
        WORKER.execute(() -> {
            try {
                DISK_CHANGES.forEach((id, image) -> {
                    if (!DISK_CHANGES.remove(id, image)) return;
                    if (image == DELETE) deletePersisted(id);
                    else persist(id, image);
                });
            } finally {
                FLUSH_QUEUED.set(false);
                if (!DISK_CHANGES.isEmpty()) scheduleFlush();
            }
        });
    }

    private static Path previewPath(String id) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(id.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return ModelFolders.CACHE.resolve("disabled_previews")
                    .resolve(HexFormat.of().formatHex(hash) + ".png");
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 is unavailable", error);
        }
    }

    private static byte[] readPersisted(String id) {
        try {
            byte[] queued = DISK_CHANGES.get(id);
            if (queued != null) return queued == DELETE ? null : queued;
            Path path = previewPath(id);
            return Files.isRegularFile(path) ? Files.readAllBytes(path) : null;
        } catch (IOException | RuntimeException error) {
            YesSteveModel.LOGGER.warn("[YSM] Failed to read the saved model preview for {}", id, error);
            return null;
        }
    }

    private static void persist(String id, byte[] image) {
        Path temporary = null;
        try {
            Path path = previewPath(id);
            Files.createDirectories(path.getParent());
            temporary = Files.createTempFile(path.getParent(), path.getFileName().toString(), ".tmp");
            Files.write(temporary, image);
            try {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException ignored) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException error) {
            YesSteveModel.LOGGER.warn("[YSM] Failed to save the model preview for {}", id, error);
        } finally {
            if (temporary != null) {
                try { Files.deleteIfExists(temporary); }
                catch (IOException error) { YesSteveModel.LOGGER.debug("[YSM] Failed to remove a temporary model preview", error); }
            }
        }
    }

    private static void deletePersisted(String id) {
        try { Files.deleteIfExists(previewPath(id)); }
        catch (IOException | RuntimeException error) {
            YesSteveModel.LOGGER.warn("[YSM] Failed to delete the saved model preview for {}", id, error);
        }
    }

    void retain(Set<String> visible, Set<String> selected) {
        missing.retainAll(visible);
        reading.keySet().retainAll(visible);
        requestedFrames.keySet().removeIf(id -> !visible.contains(id) && !selected.contains(id));
        captures.keySet().removeIf(id -> !visible.contains(id) && !selected.contains(id));
        // Keep selected captures across pages, but only own textures for visible cards.
        for (String id : Set.copyOf(owned.keySet())) {
            if (!visible.contains(id)) release(id);
        }
    }

    private void release(String id) {
        reading.remove(id);
        missing.remove(id);
        textures.remove(id);
        OuterFileTexture texture = owned.remove(id);
        if (texture != null) UploadManager.removeTexture(texture);
    }

    @Override public void close() {
        closed = true;
        INSTANCES.remove(this);
        owned.values().forEach(UploadManager::removeTexture);
        missing.clear(); owned.clear(); textures.clear(); captures.clear(); pending.clear();
        reading.clear(); requestedFrames.clear();
    }

    private record CaptureRequest(int x, int y, int width, int height) {}
}
