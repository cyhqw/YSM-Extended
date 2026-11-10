package com.elfmcys.yesstevemodel.api.config.fabric;

import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.fml.config.ModConfig;
import fuzs.forgeconfigapiport.fabric.api.neoforge.v4.NeoForgeConfigRegistry;

public final class ConfigRegistrationImpl {
    private ConfigRegistrationImpl() {}
    public static void register(String modId, ModConfig.Type type, ModConfigSpec spec) {
        NeoForgeConfigRegistry.INSTANCE.register(modId, type, spec);
    }
}
