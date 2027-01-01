package com.elfmcys.yesstevemodel.event;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.model.ServerModelManager;
import dev.architectury.event.events.common.LifecycleEvent;

public final class ServerStartupEvent {
    private ServerStartupEvent() {}

    public static boolean isSyncAvailable() { return ServerModelManager.hasPublishedCatalog(); }

    public static void register() {
        LifecycleEvent.SERVER_BEFORE_START.register(server -> {
            try {
                ServerModelManager.initializeModels(server);
            } catch (Exception e) {
                YesSteveModel.LOGGER.error("[YSM] Could not initialize server models; continuing without model synchronization", e);
            }
        });
        LifecycleEvent.SERVER_STOPPED.register(ServerModelManager::stop);
    }
}
