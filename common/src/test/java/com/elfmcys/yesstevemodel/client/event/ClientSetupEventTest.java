package com.elfmcys.yesstevemodel.client.event;

import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ClientSetupEventTest {
    @Test
    void acceptsADeviceWithoutProbingAnOpenGlContext() {
        GpuDevice device = mock(GpuDevice.class, RETURNS_DEEP_STUBS);
        when(device.getDeviceInfo().limits().maxTextureSize()).thenReturn(16384);
        try (var renderSystem = mockStatic(RenderSystem.class)) {
            renderSystem.when(RenderSystem::getDevice).thenReturn(device);
            assertNull(ClientSetupEvent.checkRenderSupport());
            renderSystem.verify(RenderSystem::assertOnRenderThread);
        }
    }

    @Test
    void rejectsADeviceWithoutUsableTextureLimits() {
        GpuDevice device = mock(GpuDevice.class, RETURNS_DEEP_STUBS);
        when(device.getDeviceInfo().limits().maxTextureSize()).thenReturn(0);
        try (var renderSystem = mockStatic(RenderSystem.class)) {
            renderSystem.when(RenderSystem::getDevice).thenReturn(device);
            assertTrue(ClientSetupEvent.checkRenderSupport().getString().contains("texture support"));
        }
    }

    @Test
    void reportsAnUninitializedDevice() {
        try (var renderSystem = mockStatic(RenderSystem.class)) {
            renderSystem.when(RenderSystem::getDevice).thenThrow(new IllegalStateException("not initialized"));
            assertTrue(ClientSetupEvent.checkRenderSupport().getString().contains("not initialized"));
        }
    }
}
