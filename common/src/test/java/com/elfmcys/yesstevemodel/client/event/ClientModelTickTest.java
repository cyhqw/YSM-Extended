package com.elfmcys.yesstevemodel.client.event;

import com.elfmcys.yesstevemodel.audio.ObjectPool;
import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.upload.UploadManager;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ClientModelTickTest {
    @BeforeAll
    static void bootstrap() { MinecraftTestBootstrap.initialize(); }

    @Test
    void localModelAdvancesBeforeBackgroundLoadingWithoutAnyRenderCall() throws Exception {
        Minecraft client = mock(Minecraft.class, RETURNS_DEEP_STUBS);
        client.player = mock(LocalPlayer.class);
        PlayerCapability cap = mock(PlayerCapability.class);
        AtomicBoolean requested = new AtomicBoolean();
        doAnswer(call -> { requested.set(true); return null; }).when(cap).tickModel();
        try (var capabilities = mockStatic(PlayerCapability.class);
             var models = mockStatic(ClientModelManager.class);
             var uploads = mockStatic(UploadManager.class);
             var pool = mockStatic(ObjectPool.class)) {
            capabilities.when(() -> PlayerCapability.get(client.player)).thenReturn(Optional.of(cap));
            models.when(ClientModelManager::updateModelLoadingMode).thenAnswer(call -> {
                assertTrue(requested.get(), "Current model priority must be known before background admission");
                return null;
            });
            var tick = ClientTickEvent.class.getDeclaredMethod("onClientPreTick", Minecraft.class);
            tick.setAccessible(true);
            tick.invoke(null, client);
            verify(cap).tickModel();
            verify(cap).tickAnimations();
            models.verify(ClientModelManager::updateModelLoadingMode);
        }
    }
}
