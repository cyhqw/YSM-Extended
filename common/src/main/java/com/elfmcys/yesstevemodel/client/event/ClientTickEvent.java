package com.elfmcys.yesstevemodel.client.event;

import com.elfmcys.yesstevemodel.audio.ObjectPool;
import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.client.upload.UploadManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

public final class ClientTickEvent {

    // Audio workers read this clock when returning decoders to ObjectPool.
    private static volatile int tickCount;

    private static int refreshRate = 60;

    private ClientTickEvent() {
    }

    public static void register() {
        dev.architectury.event.events.client.ClientTickEvent.CLIENT_PRE.register(ClientTickEvent::onClientPreTick);
    }

    private static void onClientPreTick(Minecraft client) {
        tickCount++;
        LocalPlayer localPlayer = client.player;
        if (localPlayer != null) {
            // Request/promote the local model even when no world or first-person renderer draws it.
            PlayerCapability.get(localPlayer).ifPresent(PlayerCapability::tickModel);
            ClientModelManager.requestLocalPlayerModel();
        }
        UploadManager.processPendingUploads();
        ClientModelManager.publishLocalCatalogBatch();
        ClientModelManager.expireUnusedRequests();
        ClientModelManager.flushPendingModels();
        ObjectPool.cleanup();
        int windowRefreshRate = client.getWindow().getRefreshRate();
        refreshRate = windowRefreshRate > 0 ? windowRefreshRate : 60;
        if (localPlayer != null) {
            PlayerCapability.get(localPlayer).ifPresent(cap -> cap.tickAnimations());
        }
        if (GeneralConfig.DISABLE_MODEL_SWITCH_EFFECT != null && GeneralConfig.DISABLE_MODEL_SWITCH_EFFECT.get()
                && client.level != null) {
            for (var player : client.level.players()) {
                PlayerCapability.get(player).ifPresent(PlayerCapability::clearSwitchEffect);
            }
        }
    }

    public static int getTickCount() {
        return tickCount;
    }

    public static int getRefreshRate() {
        return refreshRate;
    }
}
