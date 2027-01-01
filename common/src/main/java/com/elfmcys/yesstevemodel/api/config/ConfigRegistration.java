package com.elfmcys.yesstevemodel.api.config;

import dev.architectury.injectables.annotations.ExpectPlatform;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.config.ModConfigs;

public final class ConfigRegistration {

    private ConfigRegistration() {
    }

    @ExpectPlatform
    public static void register(String modId, ModConfig.Type type, ModConfigSpec spec) {
        throw new AssertionError();
    }

    public static boolean isLoadedFromDisk(String fileName) {
        ModConfig config = ModConfigs.getFileMap().get(fileName);
        if (config == null || config.getLoadedConfig() == null) return false;
        try {
            return config.getFullPath() != null;
        } catch (IllegalStateException syncedOrUnloaded) {
            // In 1.21.1 both loaders throw here for a server-supplied config without a local file.
            return false;
        }
    }

    public static void registerServer(String modId, ModConfigSpec spec) {
        register(modId, ModConfig.Type.SERVER, spec);
    }
}
