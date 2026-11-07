package com.elfmcys.yesstevemodel.event;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.model.ServerModelManager;
import dev.architectury.event.events.common.LifecycleEvent;

import java.io.IOException;

public final class ServerStartupEvent {
    private static volatile boolean syncAvailable;
    private ServerStartupEvent() {}

    public static boolean isSyncAvailable() { return syncAvailable; }

    public static void register() {
        LifecycleEvent.SERVER_BEFORE_START.register(server -> {
            syncAvailable = false;
            try {
                ServerModelManager.reloadPacks();
                syncAvailable = ServerModelManager.loadModels(null, null);
                if (!syncAvailable) YesSteveModel.LOGGER.warn("[YSM] Server model loading failed; continuing without model synchronization");
            } catch (IOException | RuntimeException e) {
                ServerModelManager.clearSyncState();
                YesSteveModel.LOGGER.error("[YSM] Could not initialize server models; continuing without model synchronization", e);
            }
        });
        LifecycleEvent.SERVER_STOPPED.register(server -> {
            syncAvailable = false;
            ServerModelManager.clearSyncState();
        });
    }
}
