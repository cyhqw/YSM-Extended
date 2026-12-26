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
import java.util.concurrent.ConcurrentHashMap;

/** Keeps the last rendered card preview for models selected across gallery pages. */
public final class GalleryThumbnails implements AutoCloseable {
    private static final int MAX_CAPTURE_SIZE = 256;
    private static final Set<GalleryThumbnails> INSTANCES = ConcurrentHashMap.newKeySet();
    private final Map<String, byte[]> captures = new HashMap<>();
    private final Map<String, IResourceLocatable> textures = new HashMap<>();
    private final Map<String, OuterFileTexture> owned = new HashMap<>();
    private final Set<String> missing = new HashSet<>();
    private final Map<String, CaptureRequest> pending = new HashMap<>();

    public GalleryThumbnails() { INSTANCES.add(this); }

    void requestCapture(String id, int x, int y, int width, int height) {
        pending.put(id, new CaptureRequest(x, y, width, height));
    }

    void capturePending() {
        if (pending.isEmpty()) return;
        for (var entry : Map.copyOf(pending).entrySet()) {
            if (pending.remove(entry.getKey(), entry.getValue())) {
                CaptureRequest request = entry.getValue();
                capture(entry.getKey(), request);
            }
        }
    }

    public static void capturePendingAfterGuiRender() {
        for (GalleryThumbnails thumbnails : INSTANCES) thumbnails.capturePending();
    }

    void capturePendingImmediately() { capturePending(); }

    private void capture(String id, CaptureRequest request) {
        RenderSystem.assertOnRenderThread();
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
                RenderSystem.queueFencedTask(() -> finishCapture(id, buffer, pixelWidth, pixelHeight));
            } catch (RuntimeException | Error error) {
                buffer.close();
                throw error;
            }
        } catch (Exception error) {
            YesSteveModel.LOGGER.warn("[YSM] Failed to capture the last model preview frame for {}", id, error);
        }
    }

    private void finishCapture(String id, GpuBuffer buffer, int pixelWidth, int pixelHeight) {
        RenderSystem.assertOnRenderThread();
        try (buffer; var mapped = buffer.map(true, false)) {
            var pixels = mapped.data();
            BufferedImage image = new BufferedImage(pixelWidth, pixelHeight, BufferedImage.TYPE_INT_ARGB);
            for (int row = 0; row < pixelHeight; row++) {
                int targetY = pixelHeight - row - 1;
                for (int column = 0; column < pixelWidth; column++) {
                    int offset = (row * pixelWidth + column) * 4;
                    int red = pixels.get(offset) & 255, green = pixels.get(offset + 1) & 255;
                    int blue = pixels.get(offset + 2) & 255, alpha = pixels.get(offset + 3) & 255;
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
            byte[] data = output.toByteArray();
            captures.put(id, data);
            if (ClientModelBlacklist.isDisabled(id)) persist(id, data);
            release(id);
        } catch (Exception error) {
            YesSteveModel.LOGGER.warn("[YSM] Failed to capture the last model preview frame for {}", id, error);
        }
    }

    IResourceLocatable get(String id, boolean disabled) {
        if (!disabled || missing.contains(id)) return null;
        IResourceLocatable cached = textures.get(id);
        if (cached != null) return cached;
        byte[] image = captures.get(id);
        if (image == null) image = readPersisted(id);
        if (image == null) {
            // Retry when this card returns to the page, not on every frame.
            missing.add(id);
            return null;
        }
        OuterFileTexture texture = new OuterFileTexture(image);
        IResourceLocatable location = UploadManager.getOrCreateLocatableWithSize(texture, false, MAX_CAPTURE_SIZE);
        owned.put(id, texture);
        textures.put(id, location);
        return location;
    }

    void forget(String id) {
        pending.remove(id);
        captures.remove(id);
        deletePersisted(id);
        release(id);
    }

    public static void deletePersisted(Collection<String> ids) {
        ids.forEach(GalleryThumbnails::deletePersisted);
        for (GalleryThumbnails thumbnails : INSTANCES) {
            ids.forEach(id -> {
                thumbnails.captures.remove(id);
                thumbnails.release(id);
            });
        }
    }

    public static void persistCaptured(Collection<String> ids) {
        for (GalleryThumbnails thumbnails : INSTANCES) {
            ids.forEach(id -> {
                byte[] image = thumbnails.captures.get(id);
                if (image != null) persist(id, image);
            });
        }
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

    void retain(Set<String> visible) {
        missing.retainAll(visible);
        // Keep selected captures across pages, but only own textures for visible cards.
        for (String id : Set.copyOf(owned.keySet())) {
            if (!visible.contains(id)) release(id);
        }
    }

    private void release(String id) {
        missing.remove(id);
        textures.remove(id);
        OuterFileTexture texture = owned.remove(id);
        if (texture != null) UploadManager.removeTexture(texture);
    }

    @Override public void close() {
        INSTANCES.remove(this);
        owned.values().forEach(UploadManager::removeTexture);
        missing.clear(); owned.clear(); textures.clear(); captures.clear(); pending.clear();
    }

    private record CaptureRequest(int x, int y, int width, int height) {}
}
