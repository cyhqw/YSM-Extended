package com.elfmcys.yesstevemodel.api.config;

import dev.architectury.injectables.annotations.ExpectPlatform;
import net.neoforged.neoforge.common.ModConfigSpec;

public final class ConfigRegistration {

    private ConfigRegistration() {
    }

    @ExpectPlatform
    public static void registerClient(String modId, ModConfigSpec spec) {
        throw new AssertionError();
    }

    @ExpectPlatform
    public static boolean isLoadedFromDisk(String fileName) {
        throw new AssertionError();
    }

    @ExpectPlatform
    public static void registerServer(String modId, ModConfigSpec spec) {
        throw new AssertionError();
    }
}
