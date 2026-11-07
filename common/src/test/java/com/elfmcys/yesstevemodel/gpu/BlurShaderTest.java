package com.elfmcys.yesstevemodel.gpu;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.TransientMemory;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.joml.Matrix3x2f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class BlurShaderTest {
    private final GpuDevice device = mock(GpuDevice.class, RETURNS_DEEP_STUBS);
    private final CommandEncoder encoder = mock(CommandEncoder.class);
    private final TransientMemory memory = mock(TransientMemory.class);
    private final RenderTarget target = mock(RenderTarget.class);
    private final GpuTexture targetTexture = mock(GpuTexture.class);
    private final GpuTextureView targetView = mock(GpuTextureView.class);
    private final GpuBufferSlice transforms = mock(GpuBufferSlice.class);
    private final List<GpuTexture> textures = new ArrayList<>();
    private final List<GpuTextureView> views = new ArrayList<>();
    private final List<GpuSampler> samplers = new ArrayList<>();
    private final List<RenderPass> passes = new ArrayList<>();
    private final List<String> commands = new ArrayList<>();
    private boolean inPass;
    private boolean failScratchAllocation;
    private MockedStatic<RenderSystem> renderSystem;
    private BlurShader shader;

    @BeforeEach
    void setUp() {
        renderSystem = mockStatic(RenderSystem.class);
        renderSystem.when(RenderSystem::getDevice).thenReturn(device);
        when(device.getDeviceInfo().limits().minUniformOffsetAlignment()).thenReturn(256);
        when(device.createCommandEncoder()).thenReturn(encoder);
        when(encoder.transientMemory()).thenReturn(memory);
        target.width = 16;
        target.height = 8;
        when(target.getColorTexture()).thenReturn(targetTexture);
        when(target.getColorTextureView()).thenReturn(targetView);
        when(targetView.texture()).thenReturn(targetTexture);

        when(device.createTexture(anyString(), anyInt(), eq(GpuFormat.RGBA8_UNORM), anyInt(), anyInt(), eq(1), anyInt()))
                .thenAnswer(call -> {
                    if (failScratchAllocation && call.getArgument(0).equals("YSM blur downsample")) {
                        throw new IllegalStateException("allocation failed");
                    }
                    GpuTexture texture = mock(GpuTexture.class);
                    textures.add(texture);
                    return texture;
                });
        when(device.createTextureView(any())).thenAnswer(call -> view(call.getArgument(0)));
        when(device.createTextureView(any(), anyInt(), eq(1))).thenAnswer(call -> view(call.getArgument(0)));
        when(device.createSampler(any(), any(), any(), any(), eq(1), any())).thenAnswer(call -> {
            GpuSampler sampler = mock(GpuSampler.class);
            samplers.add(sampler);
            return sampler;
        });
        doAnswer(call -> {
            assertFalse(inPass, "Framebuffer copies must not run inside a render pass");
            commands.add(call.getArgument(0) == targetTexture ? "capture" : "copy mip");
            return null;
        }).when(encoder).copyTextureToTexture(any(), any(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt());
        when(memory.allocateCpu(eq(112L), eq(16L))).thenAnswer(call -> ByteBuffer.allocateDirect(112));
        when(memory.uploadGpu(any(ByteBuffer.class), eq(256L), eq(GpuBuffer.USAGE_UNIFORM))).thenAnswer(call -> {
            assertFalse(inPass, "Upload all region uniforms before opening the composite pass");
            assertEquals(112, ((ByteBuffer) call.getArgument(0)).remaining());
            commands.add("uniform");
            return mock(GpuBufferSlice.class);
        });
        when(encoder.createRenderPass(any(), any(), any())).thenAnswer(call -> {
            assertFalse(inPass);
            inPass = true;
            GpuTextureView attachment = call.getArgument(1);
            String kind = attachment == targetView ? "composite" : "downsample";
            commands.add(kind);
            RenderPass pass = mock(RenderPass.class);
            passes.add(pass);
            doAnswer(binding -> {
                GpuTextureView sampled = binding.getArgument(1);
                assertNotSame(attachment.texture(), sampled.texture(), "No framebuffer feedback");
                return null;
            }).when(pass).bindTexture(anyString(), any(), any());
            doAnswer(closing -> {
                assertTrue(inPass);
                inPass = false;
                commands.add("end " + kind);
                return null;
            }).when(pass).close();
            return pass;
        });
        shader = new BlurShader();
    }

    @AfterEach
    void tearDown() {
        shader.close();
        renderSystem.close();
    }

    @Test
    void eachFlushRecapturesAfterPriorCompositeWithoutCopiesInsidePasses() {
        shader.render(target, transforms, batch(), 2);
        shader.render(target, transforms, batch(), 2);

        var flush = List.of("capture", "downsample", "end downsample", "copy mip",
                "downsample", "end downsample", "copy mip", "downsample", "end downsample", "copy mip",
                "uniform", "uniform", "composite", "end composite");
        var expected = new ArrayList<>(flush);
        expected.addAll(flush);
        assertEquals(expected, commands);
        assertEquals(2, textures.size(), "Unchanged dimensions reuse capture resources, not their pixels");
        assertFalse(inPass);
        verify(passes.get(3)).enableScissor(2, 0, 6, 6);
        verify(passes.get(3), times(2)).draw(6, 1, 0, 0);
        verify(encoder, never()).submit();

        shader.close();
        shader.close();
        textures.forEach(texture -> verify(texture).close());
        views.forEach(view -> verify(view).close());
        samplers.forEach(sampler -> verify(sampler).close());
    }

    @Test
    void failedResizeDisposesPartialReplacementAndRetainsPreviousResources() {
        shader.render(target, transforms, batch(), 1);
        target.width = 32;
        target.height = 16;
        failScratchAllocation = true;

        assertThrows(IllegalStateException.class, () -> shader.render(target, transforms, batch(), 1));

        assertEquals(3, textures.size());
        verify(textures.get(2)).close();
        verify(textures.get(0), never()).close();
        verify(textures.get(1), never()).close();
        target.width = 16;
        target.height = 8;
        shader.render(target, transforms, batch(), 1);
        assertEquals(3, textures.size());
        assertEquals(2, commands.stream().filter("capture"::equals).count());
    }

    @Test
    void rectangularAndTinyMipChainsNeverUseZeroSizedNativeViews() {
        assertEquals(11, BlurShader.mipLevels(1920, 1080));
        assertEquals(1, BlurShader.mipLevels(4096, 1));
        assertEquals(3, BlurShader.mipLevels(5, 100));
        assertEquals(1, BlurShader.mipLevels(1, 1));
        for (int width : new int[]{1, 3, 16, 1080, 3840}) {
            for (int height : new int[]{1, 7, 16, 1080, 2160}) {
                int lastMip = BlurShader.mipLevels(width, height) - 1;
                assertTrue((width >> lastMip) > 0);
                assertTrue((height >> lastMip) > 0);
            }
        }
    }

    private GpuTextureView view(GpuTexture texture) {
        GpuTextureView view = mock(GpuTextureView.class);
        when(view.texture()).thenReturn(texture);
        views.add(view);
        return view;
    }

    private static BlurRenderState batch() {
        var region = new BlurStack.Region(false, 0, 0, 8, 8, 2, 0, 0, 0, 0, 0, 0, 4, 0xFFFFFFFF);
        return new BlurRenderState(List.of(region, region), new Matrix3x2f(),
                new ScreenRectangle(1, 1, 3, 4), 1, 16, 8);
    }
}
