package com.elfmcys.yesstevemodel.compat.iris;

import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.mojang.blaze3d.systems.DeviceInfo;
import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.server.packs.resources.ResourceManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.MockMakers;
import com.elfmcys.yesstevemodel.compat.oculus.ShadersTextureType;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class IrisPbrBridgeTest {
    @BeforeEach
    @AfterEach
    void resetRegistration() throws Exception {
        for (String name : new String[]{"attempted", "registered", "reportedBackend", "reportedInvalidationFailure"}) {
            var field = IrisPbrBridge.class.getDeclaredField(name);
            field.setAccessible(true);
            field.setBoolean(null, false);
        }
    }

    @Test
    void absentIrisDoesNotInspectOrAllocateAGpuTexture() {
        try (var render = mockStatic(RenderSystem.class); var iris = mockStatic(IrisCompat.class)) {
            assertFalse(IrisPbrBridge.ensureRegistered());
            render.verify(RenderSystem::tryGetDevice, never());
        }
    }

    @Test
    void vulkanNeverEntersTheIrisOpenGlIdAdapterEvenAfterRegistration() throws Exception {
        GpuDevice device = mock(GpuDevice.class);
        DeviceInfo info = mock(DeviceInfo.class);
        GpuTexture texture = mock(GpuTexture.class);
        when(device.getDeviceInfo()).thenReturn(info);
        when(info.backendName()).thenReturn("Vulkan");
        try (var render = mockStatic(RenderSystem.class); var iris = mockStatic(IrisCompat.class)) {
            render.when(RenderSystem::tryGetDevice).thenReturn(device);
            iris.when(IrisCompat::isLoaded).thenReturn(true);
            assertFalse(IrisPbrBridge.ensureRegistered());
            var registered = IrisPbrBridge.class.getDeclaredField("registered");
            registered.setAccessible(true);
            registered.setBoolean(null, true);

            assertDoesNotThrow(() -> IrisPbrBridge.invalidate(texture));

            verifyNoInteractions(texture);
        }
    }

    @Test
    void backendCapabilityOnlyAcceptsThePublishedIrisBackend() {
        GpuDevice device = mock(GpuDevice.class);
        DeviceInfo info = mock(DeviceInfo.class);
        when(device.getDeviceInfo()).thenReturn(info);
        try (var render = mockStatic(RenderSystem.class)) {
            assertFalse(IrisPbrBridge.supportsBackend());
            render.when(RenderSystem::tryGetDevice).thenReturn(device);
            when(info.backendName()).thenReturn("OpenGL");
            assertTrue(IrisPbrBridge.supportsBackend());
            when(info.backendName()).thenReturn("Vulkan");
            assertFalse(IrisPbrBridge.supportsBackend());
        }
    }

    @Test
    void publishedNativeTexturesReachIrisTrackerOnlyOnItsSupportedBackend() throws Exception {
        GpuDevice device = mock(GpuDevice.class);
        DeviceInfo info = mock(DeviceInfo.class);
        AbstractTexture texture = mock(AbstractTexture.class);
        when(device.getDeviceInfo()).thenReturn(info);
        var registered = IrisPbrBridge.class.getDeclaredField("registered");
        registered.setAccessible(true);
        registered.setBoolean(null, true);
        try (var render = mockStatic(RenderSystem.class)) {
            render.when(RenderSystem::tryGetDevice).thenReturn(device);
            when(info.backendName()).thenReturn("Vulkan");
            IrisPbrBridge.onTextureUploaded(texture);
            verifyNoInteractions(texture);

            when(info.backendName()).thenReturn("OpenGL");
            IrisPbrBridge.onTextureUploaded(texture);
            verify(texture).getTexture();
        }
    }

    @Test
    void irisReloadReceivesFreshCopiesAndNeverOwnsTheEmbeddedSources() throws Exception {
        OuterFileTexture base = mock(OuterFileTexture.class);
        OuterFileTexture normal = mock(OuterFileTexture.class);
        OuterFileTexture specular = mock(OuterFileTexture.class);
        OuterFileTexture n1 = mock(OuterFileTexture.class), n2 = mock(OuterFileTexture.class);
        OuterFileTexture s1 = mock(OuterFileTexture.class), s2 = mock(OuterFileTexture.class);
        doReturn(Map.of(ShadersTextureType.NORMAL, normal, ShadersTextureType.SPECULAR, specular))
                .when(base).getSuffixTextures();
        when(normal.loadPbrCopy()).thenReturn(n1, n2);
        when(specular.loadPbrCopy()).thenReturn(s1, s2);
        FakeLoader loader = (FakeLoader) IrisPbrBridge.createLoader(FakeLoader.class, FakeConsumer.class);
        FakeConsumer first = consumer(), reload = consumer();

        loader.load(base, null, first);
        loader.load(base, null, reload);

        verify(first).acceptNormalTexture(n1);
        verify(first).acceptSpecularTexture(s1);
        verify(reload).acceptNormalTexture(n2);
        verify(reload).acceptSpecularTexture(s2);
        verify(normal, never()).close();
        verify(specular, never()).close();
    }

    @Test
    void missingOrUnreadableNormalKeepsIrisDefaultAndStillSuppliesSpecular() throws Exception {
        OuterFileTexture base = mock(OuterFileTexture.class);
        OuterFileTexture normal = mock(OuterFileTexture.class), specular = mock(OuterFileTexture.class);
        OuterFileTexture specularCopy = mock(OuterFileTexture.class);
        doReturn(Map.of(ShadersTextureType.NORMAL, normal, ShadersTextureType.SPECULAR, specular))
                .when(base).getSuffixTextures();
        when(normal.loadPbrCopy()).thenReturn(null);
        when(specular.loadPbrCopy()).thenReturn(specularCopy);
        FakeConsumer consumer = consumer();
        FakeLoader loader = (FakeLoader) IrisPbrBridge.createLoader(FakeLoader.class, FakeConsumer.class);

        loader.load(base, null, consumer);

        verify(consumer, never()).acceptNormalTexture(any());
        verify(consumer).acceptSpecularTexture(specularCopy);
        assertEquals("YSM Iris PBR texture loader", loader.toString());
        assertEquals(loader, loader);
    }

    @Test
    void rejectedHolderReleasesTheUnownedCopy() throws Exception {
        OuterFileTexture base = mock(OuterFileTexture.class), source = mock(OuterFileTexture.class);
        OuterFileTexture copy = mock(OuterFileTexture.class);
        doReturn(Map.of(ShadersTextureType.NORMAL, source)).when(base).getSuffixTextures();
        when(source.loadPbrCopy()).thenReturn(copy);
        FakeConsumer consumer = consumer();
        doThrow(new IllegalStateException("rejected")).when(consumer).acceptNormalTexture(copy);
        FakeLoader loader = (FakeLoader) IrisPbrBridge.createLoader(FakeLoader.class, FakeConsumer.class);

        assertThrows(RuntimeException.class, () -> loader.load(base, null, consumer));
        verify(copy).close();
        verify(source, never()).close();
    }

    @Test
    void failureInSecondChannelAlsoReleasesTheAlreadyAcceptedFirstChannel() throws Exception {
        OuterFileTexture base = mock(OuterFileTexture.class);
        OuterFileTexture normal = mock(OuterFileTexture.class), specular = mock(OuterFileTexture.class);
        OuterFileTexture n = mock(OuterFileTexture.class), s = mock(OuterFileTexture.class);
        doReturn(Map.of(ShadersTextureType.NORMAL, normal, ShadersTextureType.SPECULAR, specular))
                .when(base).getSuffixTextures();
        when(normal.loadPbrCopy()).thenReturn(n);
        when(specular.loadPbrCopy()).thenReturn(s);
        FakeConsumer consumer = consumer();
        doThrow(new IllegalStateException("rejected specular")).when(consumer).acceptSpecularTexture(s);
        FakeLoader loader = (FakeLoader) IrisPbrBridge.createLoader(FakeLoader.class, FakeConsumer.class);

        assertThrows(RuntimeException.class, () -> loader.load(base, null, consumer));
        verify(consumer).acceptNormalTexture(n);
        verify(n).close();
        verify(s).close();
    }

    public interface FakeLoader {
        void load(AbstractTexture texture, ResourceManager resources, FakeConsumer consumer);
    }

    private static FakeConsumer consumer() {
        return mock(FakeConsumer.class, withSettings().mockMaker(MockMakers.PROXY));
    }

    public interface FakeConsumer {
        void acceptNormalTexture(AbstractTexture texture);
        void acceptSpecularTexture(AbstractTexture texture);
    }
}
