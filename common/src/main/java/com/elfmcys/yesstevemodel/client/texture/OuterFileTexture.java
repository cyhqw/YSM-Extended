package com.elfmcys.yesstevemodel.client.texture;

import com.elfmcys.yesstevemodel.compat.iris.IrisPbrBridge;
import com.elfmcys.yesstevemodel.YesSteveModel;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceMaps;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.client.renderer.texture.TextureResources;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Map;

public class OuterFileTexture implements TextureHandle, ITextureMap, AutoCloseable {
    private final TextureSource source;
    private final TexturePredecoder.State preparation;
    private volatile TextureResources resources;

    private volatile Map<ShadersTextureType, OuterFileTexture> suffixTextures = Reference2ReferenceMaps.emptyMap();

    public OuterFileTexture(byte[] data) {
        this(new TextureSource(data, 0, 0, 0));
    }

    public OuterFileTexture(byte[] data, int imageFormat, int width, int height) {
        this(new TextureSource(data, imageFormat, width, height));
    }

    private OuterFileTexture(TextureSource source) {
        this.source = source;
        this.preparation = TexturePredecoder.state(this, source);
    }

    /** Compressed bytes kept for reloads plus a possible RGBA upload. */
    public long estimatedRetainedBytes() {
        return source.data.length + Math.clamp(source.estimatedBytes(), 0L, Integer.MAX_VALUE);
    }

    /** Classified data stores pixel flags first, followed by one flag per 8x8 tile. */
    public record AlphaData(int width, int height, byte[] alpha, boolean classified, int uniformFlags,
                            long decodeNanos, long acquireNanos, long extractionNanos) {
        public AlphaData(int width, int height, byte[] alpha) {
            this(width, height, alpha, false, 0, 0, 0, 0);
        }
    }

    /** Reads alpha from the upload pixels and retains those same pixels when the preparation budget permits. */
    public AlphaData analyzeAlpha() throws IOException {
        return analyzeAlpha(true);
    }

    /** Analysis-only skins release their reservation so the next decode can enter the bounded queue. */
    public AlphaData analyzeAlpha(boolean retainPixels) throws IOException {
        return readAlpha(retainPixels, false);
    }

    /** Extracts pixel and tile visibility flags together from the existing upload image. */
    public AlphaData analyzeAlphaClassified(boolean retainPixels) throws IOException {
        return readAlpha(retainPixels, true);
    }

    private AlphaData readAlpha(boolean retainPixels, boolean classify) throws IOException {
        long started = System.nanoTime();
        TexturePredecoder.Image decoded = preparation.takeOrRead();
        long acquired = System.nanoTime();
        try {
            NativeImage image = decoded.image;
            int width = image.getWidth(), height = image.getHeight();
            AlphaData alpha;
            if (classify) alpha = TextureAlpha.classify(image.getPixelBytes(), width, height);
            else {
                byte[] values = new byte[Math.multiplyExact(width, height)];
                ByteBuffer pixels = image.getPixelBytes();
                for (int i = 0; i < values.length; i++) values[i] = pixels.get(i * 4 + 3);
                alpha = new AlphaData(width, height, values);
            }
            AlphaData result = new AlphaData(width, height, alpha.alpha(), alpha.classified(), alpha.uniformFlags(),
                    decoded.decodeNanos, acquired - started, System.nanoTime() - acquired);
            if (retainPixels && preparation.retain(decoded)) decoded = null;
            return result;
        } finally {
            if (decoded != null) decoded.close();
        }
    }

    /** May run during background model preparation. Never allocates a GPU texture. */
    public void prepareAsync() {
        this.preparation.prepare();
    }

    /** Promote an existing preload, or queue the pixels for a pending render-thread upload. */
    public void prepareForUpload(int priority) {
        this.preparation.prepare(priority);
    }

    public boolean isPreparationPending() {
        return preparation.pending();
    }

    /** Cancels this generation; a decoder already running closes its result when it finishes. */
    public void discardPreparedImage() {
        preparation.run();
        for (OuterFileTexture suffix : suffixTextures.values()) suffix.discardPreparedImage();
    }

    @Override
    public void close() {
        discardPreparedImage();
        TextureResources previous;
        synchronized (this) {
            previous = resources;
            resources = null;
        }
        if (previous != null) {
            if (RenderSystem.isOnRenderThread()) IrisPbrBridge.invalidate(previous.texture());
            previous.close();
        }
    }

    /** UploadManager calls this on the render thread before registering a usable texture. */
    public boolean doLoad() {
        RenderSystem.assertOnRenderThread();
        boolean pbr = IrisPbrBridge.ensureRegistered();
        if (pbr) for (OuterFileTexture suffix : suffixTextures.values()) suffix.prepareAsync();
        boolean uploaded = uploadImage(preparation);
        boolean ready = uploaded || resources != null;
        if (ready) IrisPbrBridge.onTextureUploaded(this);
        return ready;
    }

    /** Recreates the GPU texture from the retained source after a resource reload. */
    public boolean ensureLoaded() {
        if (resources != null) return true;
        RenderSystem.assertOnRenderThread();
        boolean pbr = IrisPbrBridge.ensureRegistered();
        if (pbr) for (OuterFileTexture suffix : suffixTextures.values()) suffix.prepareAsync();
        if (!uploadImage(preparation)) return false;
        IrisPbrBridge.onTextureUploaded(this);
        return true;
    }

    /** An independently owned upload; closing it never disposes the embedded source. */
    public OuterFileTexture loadPbrCopy() {
        RenderSystem.assertOnRenderThread();
        OuterFileTexture copy = new OuterFileTexture(this.source);
        try {
            if (copy.uploadImage(this.preparation)) return copy;
        } catch (RuntimeException exception) {
            YesSteveModel.LOGGER.warn("[YSM] Failed to upload PBR texture copy", exception);
        }
        copy.close();
        return null;
    }

    private boolean uploadImage(TexturePredecoder.State source) {
        long started = System.nanoTime();
        try (TexturePredecoder.Image prepared = source.takeOrRead()) {
            NativeImage imageIn = prepared.image;
            long decoded = System.nanoTime();
            int width = imageIn.getWidth();
            int height = imageIn.getHeight();
            uploadImage(imageIn);
            YesSteveModel.LOGGER.debug("[YSM Load] Texture {}x{}: decode={}ms, upload={}ms", width, height,
                    (decoded - started) / 1_000_000, (System.nanoTime() - decoded) / 1_000_000);
            return true;
        } catch (IOException e) {
            YesSteveModel.LOGGER.warn("[YSM] Failed to decode model texture", e);
            return false;
        }
    }

    private void uploadImage(NativeImage image) {
        GpuSampler nextSampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        TextureResources next = TextureResources.from2dImage(() -> "YSM model texture", image, nextSampler);
        // Retire the previous upload only after its replacement is ready.
        TextureResources previous;
        synchronized (this) {
            previous = resources;
            resources = next;
        }
        if (previous != null) {
            IrisPbrBridge.invalidate(previous.texture());
            previous.close();
        }
    }

    public void setSuffixTextures(Map<ShadersTextureType, OuterFileTexture> map) {
        this.suffixTextures = Reference2ReferenceMaps.unmodifiable(new Reference2ReferenceOpenHashMap<>(map));
        TextureResources current = resources;
        if (current != null) {
            if (RenderSystem.isOnRenderThread()) IrisPbrBridge.invalidate(current.texture());
            else Minecraft.getInstance().execute(() -> IrisPbrBridge.invalidate(current.texture()));
        }
    }

    @Override
    public GpuTextureView textureView() {
        TextureResources current = resources;
        return current == null ? null : current.textureView();
    }

    @Override
    public GpuSampler sampler() {
        TextureResources current = resources;
        return current == null ? null : current.sampler();
    }

    public GpuTexture texture() {
        TextureResources current = resources;
        return current == null ? null : current.texture();
    }

    public Map<ShadersTextureType, OuterFileTexture> getSuffixTextures() {
        return this.suffixTextures;
    }
}
