package com.elfmcys.yesstevemodel.gpu;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.mixin.client.RenderPipelinesAccessor;
import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.PrimitiveTopology;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;

/** Native framebuffer blur, run only between complete GUI draw ranges. */
public final class BlurShader implements AutoCloseable {
    private static boolean pipelinesRegistered;
    private Resources resources;

    /** Register before shader reload; construction itself never touches the GPU. */
    public static void registerPipelines() {
        if (pipelinesRegistered) return;
        RenderPipelinesAccessor.ysm$register(Pipelines.COMPOSITE);
        pipelinesRegistered = true;
    }

    public void render(RenderTarget target, GpuBufferSlice transforms, BlurRenderState batch, int guiScale) {
        RenderSystem.assertOnRenderThread();
        if (target.width <= 0 || target.height <= 0 || batch.regions().isEmpty()) return;
        GpuDevice device = RenderSystem.getDevice();
        if (resources == null || resources.width != target.width || resources.height != target.height) {
            Resources replacement = new Resources(device, target.width, target.height);
            if (resources != null) resources.close();
            resources = replacement;
        }

        CommandEncoder encoder = device.createCommandEncoder();
        // Every flush captures the framebuffer at its own ordering boundary, not once per frame.
        encoder.copyTextureToTexture(target.getColorTexture(), resources.capture, 0,
                0, 0, 0, 0, target.width, target.height);
        buildMipChain(encoder);

        long alignment = device.getDeviceInfo().limits().minUniformOffsetAlignment();
        List<GpuBufferSlice> uniforms = new ArrayList<>(batch.regions().size());
        for (BlurStack.Region region : batch.regions()) {
            ByteBuffer data = encoder.transientMemory().allocateCpu(BlurRenderState.UNIFORM_BYTES, 16)
                    .order(ByteOrder.nativeOrder());
            batch.writeUniform(data, region);
            data.flip();
            uniforms.add(encoder.transientMemory().uploadGpu(data, alignment, GpuBuffer.USAGE_UNIFORM));
        }

        ScreenRectangle clip = batch.clip();
        int left = clip == null ? 0 : Math.clamp(clip.left() * guiScale, 0, target.width);
        int right = clip == null ? target.width : Math.clamp(clip.right() * guiScale, 0, target.width);
        int top = clip == null ? 0 : Math.clamp(clip.top() * guiScale, 0, target.height);
        int bottom = clip == null ? target.height : Math.clamp(clip.bottom() * guiScale, 0, target.height);
        if (left >= right || top >= bottom) return;

        try (RenderPass pass = encoder.createRenderPass(() -> "YSM GUI blur composite",
                target.getColorTextureView(), Optional.empty())) {
            pass.setPipeline(Pipelines.COMPOSITE);
            RenderSystem.bindDefaultUniforms(pass);
            pass.setUniform("DynamicTransforms", transforms);
            pass.bindTexture("ScreenSampler", resources.captureView, resources.mipSampler);
            pass.enableScissor(left, target.height - bottom, right - left, bottom - top);
            for (GpuBufferSlice uniform : uniforms) {
                pass.setUniform("BlurInfo", uniform);
                pass.draw(6, 1, 0, 0);
            }
        }
    }

    private void buildMipChain(CommandEncoder encoder) {
        for (int mip = 1; mip < resources.mipLevels; mip++) {
            // Separate textures avoid sampling an image while it is a render attachment.
            try (RenderPass pass = encoder.createRenderPass(() -> "YSM GUI blur downsample",
                    resources.scratchLevels[mip], Optional.empty())) {
                pass.setPipeline(RenderPipelines.TRACY_BLIT);
                RenderSystem.bindDefaultUniforms(pass);
                pass.bindTexture("InSampler", resources.captureLevels[mip - 1], resources.linearSampler);
                pass.draw(3, 1, 0, 0);
            }
            encoder.copyTextureToTexture(resources.scratch, resources.capture, mip, 0, 0, 0, 0,
                    resources.width >> mip, resources.height >> mip);
        }
    }

    static int mipLevels(int width, int height) {
        // 26.2 views report width >> mip / height >> mip without clamping either dimension to 1.
        return Math.min(11, Integer.SIZE - Integer.numberOfLeadingZeros(Math.min(width, height)));
    }

    @Override
    public void close() {
        if (resources != null) {
            resources.close();
            resources = null;
        }
    }

    private static final class Pipelines {
        private static final RenderPipeline COMPOSITE = RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "pipeline/blur"))
                .withVertexShader(Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "core/blur"))
                .withFragmentShader(Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "core/blur"))
                .withBindGroupLayout(BindGroupLayouts.MATRICES_PROJECTION)
                .withBindGroupLayout(BindGroupLayout.builder()
                        .withUniform("BlurInfo", UniformType.UNIFORM_BUFFER)
                        .withSampler("ScreenSampler").build())
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
                .withCull(false)
                .build();
    }

    private static final class Resources implements AutoCloseable {
        private final int width;
        private final int height;
        private final int mipLevels;
        private final GpuTextureView[] captureLevels;
        private final GpuTextureView[] scratchLevels;
        private GpuTexture capture;
        private GpuTexture scratch;
        private GpuTextureView captureView;
        private GpuSampler linearSampler;
        private GpuSampler mipSampler;

        private Resources(GpuDevice device, int width, int height) {
            this.width = width;
            this.height = height;
            this.mipLevels = mipLevels(width, height);
            this.captureLevels = new GpuTextureView[mipLevels];
            this.scratchLevels = new GpuTextureView[mipLevels];
            try {
                capture = device.createTexture("YSM blur capture",
                        GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                        GpuFormat.RGBA8_UNORM, width, height, 1, mipLevels);
                scratch = device.createTexture("YSM blur downsample",
                        GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_SRC,
                        GpuFormat.RGBA8_UNORM, width, height, 1, mipLevels);
                captureView = device.createTextureView(capture);
                for (int mip = 0; mip < mipLevels - 1; mip++) {
                    captureLevels[mip] = device.createTextureView(capture, mip, 1);
                    scratchLevels[mip + 1] = device.createTextureView(scratch, mip + 1, 1);
                }
                linearSampler = device.createSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE,
                        FilterMode.LINEAR, FilterMode.LINEAR, 1, OptionalDouble.of(0));
                mipSampler = device.createSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE,
                        FilterMode.LINEAR, FilterMode.LINEAR, 1, OptionalDouble.of(mipLevels - 1));
            } catch (RuntimeException | Error exception) {
                close();
                throw exception;
            }
        }

        @Override
        public void close() {
            for (GpuTextureView view : captureLevels) if (view != null) view.close();
            for (GpuTextureView view : scratchLevels) if (view != null) view.close();
            if (captureView != null) captureView.close();
            if (capture != null) capture.close();
            if (scratch != null) scratch.close();
            if (linearSampler != null) linearSampler.close();
            if (mipSampler != null) mipSampler.close();
        }
    }
}
