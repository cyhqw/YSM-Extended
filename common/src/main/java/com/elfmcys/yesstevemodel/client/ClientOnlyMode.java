package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.config.GeneralConfig;

/** Falls back to the local catalog when the current server does not answer the handshake. */
public final class ClientOnlyMode {
    private static boolean standalone;
    private static boolean catalogLoaded;
    private ClientOnlyMode() {}
    public static boolean isForced() {
        return GeneralConfig.FORCE_CLIENT_MODE != null && GeneralConfig.FORCE_CLIENT_MODE.get();
    }
    public static boolean isActive() { return standalone || isForced(); }
    public static void activateStandalone() {
        if (standalone) return;
        standalone = true;
        YesSteveModel.LOGGER.info("[YSM] Using the local model catalog for this connection.");
        ClientModelManager.enterClientOnlyMode();
    }
    /** Leaves a failed optional server session without resetting the network failure guard. */
    public static void fallbackToLocal() {
        if (standalone) return;
        ClientModelManager.stopRemoteSync();
        activateStandalone();
    }
    public static void leaveStandalone() {
        if (isForced()) return;
        standalone = false;
        catalogLoaded = false;
    }
    public static synchronized void reset() {
        standalone = false;
        catalogLoaded = false;
    }
    public static synchronized boolean markCatalogLoaded() {
        if (catalogLoaded) return false;
        catalogLoaded = true;
        return true;
    }
}
