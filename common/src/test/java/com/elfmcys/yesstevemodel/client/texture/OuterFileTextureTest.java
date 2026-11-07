package com.elfmcys.yesstevemodel.client.texture;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.CommandEncoder;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.SamplerCache;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuSampler;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import com.elfmcys.yesstevemodel.compat.iris.IrisPbrBridge;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OuterFileTextureTest {
    private final GpuDevice device = mock(GpuDevice.class);
    private final CommandEncoder encoder = mock(CommandEncoder.class);
    private final SamplerCache samplers = mock(SamplerCache.class);
    private final GpuSampler sampler = mock(GpuSampler.class);
    private final GpuTexture first = mock(GpuTexture.class);
    private final GpuTexture second = mock(GpuTexture.class);
    private final GpuTexture third = mock(GpuTexture.class);
    private final GpuTextureView firstView = mock(GpuTextureView.class);
    private final GpuTextureView secondView = mock(GpuTextureView.class);
    private final GpuTextureView thirdView = mock(GpuTextureView.class);
    private final NativeImage firstImage = image();
    private final NativeImage secondImage = image();
    private final NativeImage thirdImage = image();
    private MockedStatic<RenderSystem> renderSystem;
    private MockedStatic<NativeImage> images;
    private MockedStatic<IrisPbrBridge> iris;

    @BeforeEach
    void setUp() {
        renderSystem = mockStatic(RenderSystem.class);
        renderSystem.when(RenderSystem::getDevice).thenReturn(device);
        renderSystem.when(RenderSystem::getSamplerCache).thenReturn(samplers);
        when(samplers.getClampToEdge(FilterMode.NEAREST)).thenReturn(sampler);
        when(device.createTexture("YSM model texture", GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
                GpuFormat.RGBA8_UNORM, 2, 3, 1, 1)).thenReturn(first, second, third);
        when(device.createTextureView(first)).thenReturn(firstView);
        when(device.createTextureView(second)).thenReturn(secondView);
        when(device.createTextureView(third)).thenReturn(thirdView);
        when(device.createCommandEncoder()).thenReturn(encoder);
        images = mockStatic(NativeImage.class);
        images.when(() -> NativeImage.read(any(InputStream.class))).thenReturn(firstImage, secondImage, thirdImage);
        iris = mockStatic(IrisPbrBridge.class);
    }

    @AfterEach
    void tearDown() {
        iris.close();
        images.close();
        renderSystem.close();
    }

    @Test
    void alphaAnalysisAndUploadShareOneDecodedImage() throws Exception {
        long initial = TexturePredecoder.reservedBytes();
        ByteBuffer pixels = ByteBuffer.allocate(24);
        byte[] alpha = {0, 1, 64, 127, (byte) 254, (byte) 255};
        for (int i = 0; i < alpha.length; i++) pixels.put(i * 4 + 3, alpha[i]);
        when(firstImage.getPixelBytes()).thenReturn(pixels);
        OuterFileTexture texture = new OuterFileTexture(new byte[0], 2, 2, 3);
        images.verifyNoInteractions();

        OuterFileTexture.AlphaData analyzed = texture.analyzeAlpha();
        assertEquals(2, analyzed.width());
        assertEquals(3, analyzed.height());
        assertArrayEquals(alpha, analyzed.alpha());
        assertEquals(initial + 24, TexturePredecoder.reservedBytes());
        assertTrue(texture.doLoad());

        images.verify(() -> NativeImage.read(any(InputStream.class)), times(1));
        verify(encoder).writeToTexture(first, firstImage);
        verify(firstImage).close();
        assertEquals(initial, TexturePredecoder.reservedBytes());
        texture.close();
    }

    @Test
    void analysisOnlySkinClosesPixelsInsteadOfOccupyingUploadBudget() throws Exception {
        long initial = TexturePredecoder.reservedBytes();
        when(firstImage.getPixelBytes()).thenReturn(ByteBuffer.allocate(24));
        OuterFileTexture texture = new OuterFileTexture(new byte[0], 2, 2, 3);

        assertEquals(6, texture.analyzeAlpha(false).alpha().length);

        verify(firstImage).close();
        assertEquals(initial, TexturePredecoder.reservedBytes());
        texture.discardPreparedImage();
        verify(firstImage, times(1)).close();
    }

    @Test
    void uploadsBeforeClosingPixelsAndRetiresEachReplacedGpuResourceOnce() {
        OuterFileTexture texture = new OuterFileTexture(new byte[0]);
        assertTrue(texture.doLoad());
        assertSame(first, texture.getTexture());
        assertSame(firstView, texture.getTextureView());
        assertSame(sampler, texture.getSampler());
        assertTrue(texture.doLoad());
        assertSame(second, texture.getTexture());

        var order = inOrder(encoder, firstImage, secondImage, first, firstView);
        order.verify(encoder).writeToTexture(first, firstImage);
        order.verify(firstImage).close();
        order.verify(encoder).writeToTexture(second, secondImage);
        order.verify(first).close();
        order.verify(firstView).close();
        order.verify(secondImage).close();

        texture.close();
        texture.close();
        verify(first).close();
        verify(firstView).close();
        verify(second).close();
        verify(secondView).close();
        verify(sampler, never()).close(); // The render system, not an individual texture, owns cached samplers.
        verify(encoder, never()).submit();
    }

    @Test
    void failedGpuReplacementClosesThePartialUploadAndRetainsThePreviousTexture() {
        OuterFileTexture texture = new OuterFileTexture(new byte[0]);
        assertTrue(texture.doLoad());
        doThrow(new IllegalStateException("upload failed")).when(encoder).writeToTexture(second, secondImage);

        assertThrows(IllegalStateException.class, texture::doLoad);

        assertSame(first, texture.getTexture());
        assertSame(firstView, texture.getTextureView());
        verify(second).close();
        verify(secondView).close();
        verify(secondImage).close();
        verify(first, never()).close();
        verify(firstView, never()).close();
        texture.close();
    }

    @Test
    void failedViewAllocationClosesItsTextureAndPixels() {
        when(device.createTextureView(first)).thenThrow(new IllegalStateException("view failed"));
        OuterFileTexture texture = new OuterFileTexture(new byte[0]);

        assertThrows(IllegalStateException.class, texture::doLoad);

        verify(first).close();
        verify(firstImage).close();
        verifyNoInteractions(encoder);
        texture.close();
        verify(first).close();
    }

    @Test
    void decodeFailureDoesNotAdvertiseAnUninitializedTexture() {
        images.when(() -> NativeImage.read(any(InputStream.class))).thenThrow(new IOException("invalid PNG"));
        OuterFileTexture texture = new OuterFileTexture(new byte[0]);

        assertFalse(texture.doLoad());

        verifyNoInteractions(device);
        texture.close();
    }

    @Test
    void decodeFailureDuringReloadRetainsThePreviousTexture() {
        OuterFileTexture texture = new OuterFileTexture(new byte[0]);
        assertTrue(texture.doLoad());
        images.when(() -> NativeImage.read(any(InputStream.class))).thenThrow(new IOException("invalid PNG"));

        assertTrue(texture.doLoad());

        assertSame(first, texture.getTexture());
        verify(first, never()).close();
        texture.close();
    }

    @Test
    void materialCopiesOwnSeparateGpuResourcesAndNeverCloseTheSource() {
        OuterFileTexture source = new OuterFileTexture(new byte[0]);
        assertTrue(source.doLoad());
        OuterFileTexture firstCopy = source.loadPbrCopy();
        OuterFileTexture secondCopy = source.loadPbrCopy();
        assertNotNull(firstCopy);
        assertNotNull(secondCopy);
        assertSame(second, firstCopy.getTexture());
        assertSame(third, secondCopy.getTexture());

        firstCopy.close();

        verify(second).close();
        verify(secondView).close();
        verify(first, never()).close();
        verify(firstView, never()).close();
        verify(third, never()).close();
        assertSame(first, source.getTexture());
        source.close();
        secondCopy.close();
    }

    private static NativeImage image() {
        NativeImage image = mock(NativeImage.class);
        when(image.getWidth()).thenReturn(2);
        when(image.getHeight()).thenReturn(3);
        return image;
    }
}
