package com.elfmcys.yesstevemodel.client.texture;

import com.elfmcys.yesstevemodel.compat.oculus.ShadersTextureType;
import com.elfmcys.yesstevemodel.compat.iris.IrisPbrBridge;
import com.elfmcys.yesstevemodel.YesSteveModel;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceMaps;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Map;

public class OuterFileTexture extends AbstractTexture implements ITextureMap {
    private final TextureSource source;
    private final TexturePredecoder.State preparation;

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

    public record AlphaData(int width, int height, byte[] alpha) {}

    /** Reads alpha from the upload pixels and retains those same pixels when the preparation budget permits. */
    public AlphaData analyzeAlpha() throws IOException {
        return analyzeAlpha(true);
    }

    /** Analysis-only skins release their reservation so the next decode can enter the bounded queue. */
    public AlphaData analyzeAlpha(boolean retainPixels) throws IOException {
        TexturePredecoder.Image decoded = preparation.takeOrRead();
        try {
            NativeImage image = decoded.image;
            int width = image.getWidth(), height = image.getHeight();
            byte[] alpha = new byte[Math.multiplyExact(width, height)];
            ByteBuffer pixels = image.getPixelBytes();
            for (int i = 0; i < alpha.length; i++) alpha[i] = pixels.get(i * 4 + 3);
            if (retainPixels && preparation.retain(decoded)) decoded = null;
            return new AlphaData(width, height, alpha);
        } finally {
            if (decoded != null) decoded.close();
        }
    }

    /** May run during background model preparation. Never allocates a GPU texture. */
    public void prepareAsync() {
        this.preparation.prepare();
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
        IrisPbrBridge.invalidate(texture);
        super.close();
    }

    /** UploadManager calls this on the render thread before registering a usable texture. */
    public boolean doLoad() {
        RenderSystem.assertOnRenderThread();
        boolean pbr = IrisPbrBridge.ensureRegistered();
        if (pbr) for (OuterFileTexture suffix : suffixTextures.values()) suffix.prepareAsync();
        boolean uploaded = uploadImage(preparation);
        boolean ready = uploaded || texture != null;
        if (ready) IrisPbrBridge.onTextureUploaded(this);
        return ready;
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
        GpuDevice device = RenderSystem.getDevice();
        GpuSampler nextSampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        GpuTexture nextTexture = device.createTexture("YSM model texture",
                GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                GpuFormat.RGBA8_UNORM, image.getWidth(), image.getHeight(), 1, 1);
        GpuTextureView nextView = null;
        try {
            nextView = device.createTextureView(nextTexture);
            // The backend copies pixels into staging memory before this call returns.
            device.createCommandEncoder().writeToTexture(nextTexture, image);
        } catch (RuntimeException | Error exception) {
            if (nextView != null) nextView.close();
            nextTexture.close();
            throw exception;
        }
        // Retire the previous upload only after its replacement is ready.
        IrisPbrBridge.invalidate(texture);
        super.releaseTextures();
        texture = nextTexture;
        textureView = nextView;
        sampler = nextSampler;
    }

    public void setSuffixTextures(Map<ShadersTextureType, OuterFileTexture> map) {
        this.suffixTextures = Reference2ReferenceMaps.unmodifiable(new Reference2ReferenceOpenHashMap<>(map));
        if (texture != null) {
            if (RenderSystem.isOnRenderThread()) IrisPbrBridge.invalidate(texture);
            else Minecraft.getInstance().execute(() -> IrisPbrBridge.invalidate(texture));
        }
    }

    public Map<ShadersTextureType, ? extends AbstractTexture> getSuffixTextures() {
        return this.suffixTextures;
    }
}
