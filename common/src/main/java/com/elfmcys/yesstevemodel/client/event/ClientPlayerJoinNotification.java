package com.elfmcys.yesstevemodel.client.event;

import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.ClientOnlyMode;
import com.elfmcys.yesstevemodel.client.ClientOnlySelection;
import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.client.upload.ModelUploadSession;
import dev.architectury.event.events.client.ClientPlayerEvent;
import dev.architectury.event.events.client.ClientLifecycleEvent;
import net.minecraft.client.Minecraft;

public final class ClientPlayerJoinNotification {
    private static final int HANDSHAKE_PROBE_COUNT = 3;
    private static int handshakeTicks = -1;
    private static int probesSent;

    private ClientPlayerJoinNotification() {}
    public static void register() {
        ClientPlayerEvent.CLIENT_PLAYER_JOIN.register(player -> {
            ClientOnlySelection.beginSession(Minecraft.getInstance());
            AnimationLockEvent.restoreLock();
            PlayerCapability.get(player).ifPresent(PlayerCapability::loadClientProfile);
            ClientModelManager.runPendingModelCallback();
            probesSent = 0;
            handshakeTicks = 0;
            if (ClientOnlyMode.isForced()) {
                handshakeTicks = -1;
                ClientOnlyMode.activateStandalone();
            } else if (NetworkHandler.isClientConnected()) {
                handshakeTicks = -1;
            }
        });
        ClientPlayerEvent.CLIENT_PLAYER_QUIT.register(player -> {
            handshakeTicks = -1;
            probesSent = 0;
            AnimationLockEvent.restoreLock();
            ClientModelManager.resetSync();
            ClientOnlySelection.endSession();
            ModelUploadSession.resetConnection();
        });
        ClientLifecycleEvent.CLIENT_STOPPING.register(client -> {
            ClientOnlySelection.flush();
            ClientModelManager.flushLocalCatalogMetadata();
        });
        dev.architectury.event.events.client.ClientTickEvent.CLIENT_PRE.register(client -> {
            if (client.player != null && NetworkHandler.isClientSyncDisabled()) {
                handshakeTicks = -1;
                ClientOnlyMode.fallbackToLocal();
            }
            ClientModelManager.tickRemoteSync();
            ClientModelManager.applyClientOnlySelection();
            ClientOnlySelection.tick();
            ModelUploadSession.tickCurrent();
            if (handshakeTicks < 0 || client.player == null || !client.player.connection.isAcceptingMessages()) return;
            if (NetworkHandler.isConnectionValid(client.player.connection.getConnection())) {
                handshakeTicks = -1;
                return;
            }
            int timeout = GeneralConfig.HANDSHAKE_TIMEOUT == null ? 100
                    : Math.max(HANDSHAKE_PROBE_COUNT, (int) Math.round(GeneralConfig.HANDSHAKE_TIMEOUT.get() * 20.0d));
            if (handshakeTicks >= timeout) {
                handshakeTicks = -1;
                ClientOnlyMode.activateStandalone();
                return;
            }
            int interval = Math.max(1, timeout / (HANDSHAKE_PROBE_COUNT + 1));
            if (probesSent < HANDSHAKE_PROBE_COUNT && handshakeTicks >= probesSent * interval) {
                NetworkHandler.sendVersionCheck(client.player.connection.getConnection());
                probesSent++;
            }
            handshakeTicks++;
        });
    }
}
