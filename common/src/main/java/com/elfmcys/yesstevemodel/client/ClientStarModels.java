package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.capability.StarModelsCapability;
import com.elfmcys.yesstevemodel.network.NetworkHandler;

public final class ClientStarModels {
    private final StarModelsCapability synced = new StarModelsCapability(false);
    private StarModelsCapability local;

    public static boolean usesServer() {
        return NetworkHandler.isClientConnected() && !ClientOnlyMode.isActive();
    }

    public StarModelsCapability current() {
        if (usesServer()) return synced;
        if (local == null) local = new StarModelsCapability();
        return local;
    }
}
