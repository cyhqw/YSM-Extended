package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import net.minecraft.client.Minecraft;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class OptionalServerSessionTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void fallbackLoadsOnceAndLateHandshakeRestoresRemoteMode() {
        ModConfigSpec.BooleanValue original = GeneralConfig.FORCE_CLIENT_MODE;
        GeneralConfig.FORCE_CLIENT_MODE = mock(ModConfigSpec.BooleanValue.class);
        when(GeneralConfig.FORCE_CLIENT_MODE.get()).thenReturn(false);
        try (MockedStatic<ClientModelManager> manager = mockStatic(ClientModelManager.class)) {
            ClientOnlyMode.reset();
            assertFalse(ClientOnlyMode.isActive());
            ClientOnlyMode.activateStandalone();
            ClientOnlyMode.activateStandalone();
            assertTrue(ClientOnlyMode.isActive());
            manager.verify(ClientModelManager::enterClientOnlyMode, times(1));
            ClientOnlyMode.leaveStandalone();
            assertFalse(ClientOnlyMode.isActive());
            when(GeneralConfig.FORCE_CLIENT_MODE.get()).thenReturn(true);
            ClientOnlyMode.activateStandalone();
            ClientOnlyMode.leaveStandalone();
            assertTrue(ClientOnlyMode.isActive(), "Explicit local mode ignores server handshakes");
        } finally {
            ClientOnlyMode.reset();
            GeneralConfig.FORCE_CLIENT_MODE = original;
        }
    }

    @Test
    void lateHandshakeInvalidatesLocalCompletionAndFallbackInvalidatesRemoteSession() {
        Minecraft client = mock(Minecraft.class);
        Queue<Runnable> callbacks = new ArrayDeque<>();
        doAnswer(invocation -> { callbacks.add(invocation.getArgument(0)); return null; }).when(client).execute(any(Runnable.class));
        try (MockedStatic<Minecraft> minecraft = mockStatic(Minecraft.class);
             MockedStatic<ClientOnlyMode> mode = mockStatic(ClientOnlyMode.class);
             MockedStatic<NetworkHandler> network = mockStatic(NetworkHandler.class)) {
            minecraft.when(Minecraft::getInstance).thenReturn(client);
            network.when(NetworkHandler::isClientConnected).thenReturn(true);
            ClientModelManager.resetSync();
            callbacks.clear();
            AtomicInteger localReplies = new AtomicInteger();
            var local = ClientModelManager.beginCatalogLoad(result -> localReplies.incrementAndGet());
            ClientModelManager.finishLocalReload(local, true, null);
            ClientModelManager.onSyncConnected();
            assertFalse(ClientModelManager.isCurrentCatalogLoad(local));
            while (!callbacks.isEmpty()) callbacks.remove().run();
            assertEquals(0, localReplies.get(), "The local scan cannot report success after the remote catalog takes over");
            long remote = ClientModelManager.beginRemoteSync();
            assertTrue(ClientModelManager.isRemoteSession(remote));
            ClientModelManager.stopRemoteSync();
            assertFalse(ClientModelManager.isRemoteSession(remote), "Queued server models cannot overwrite the local fallback catalog");
            network.verify(NetworkHandler::resetClientHandshake, times(1));
            remote = ClientModelManager.beginRemoteSync();
            assertTrue(ClientModelManager.isRemoteSession(remote));
            ClientModelManager.resetSync();
            assertFalse(ClientModelManager.isRemoteSession(remote));
        } finally {
            ClientModelManager.invalidateCatalogSession();
        }
    }
}
