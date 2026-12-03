package com.elfmcys.yesstevemodel.api.config.fabric;

import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.fml.config.ModConfig;
import fuzs.forgeconfigapiport.fabric.api.v5.ConfigRegistry;

public final class ConfigRegistrationImpl {
    private ConfigRegistrationImpl() {}
    public static void register(String modId, ModConfig.Type type, ModConfigSpec spec) {
        ConfigRegistry.INSTANCE.register(modId, type, spec);
    }

    public static void registerServer(String modId, ModConfigSpec spec) {
        register(modId, ModConfig.Type.SERVER, spec);
    }
}
