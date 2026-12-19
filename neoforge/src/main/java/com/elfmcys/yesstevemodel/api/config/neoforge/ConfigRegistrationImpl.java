package com.elfmcys.yesstevemodel.api.config.neoforge;

import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.fml.config.ModConfig;
import com.elfmcys.yesstevemodel.neoforge.YesSteveModelNeoForge;

public final class ConfigRegistrationImpl {
    private ConfigRegistrationImpl() {}
    public static void registerClient(String modId, ModConfigSpec spec) {
        YesSteveModelNeoForge.container().registerConfig(ModConfig.Type.CLIENT, spec);
    }

    public static void registerServer(String modId, ModConfigSpec spec) {
        YesSteveModelNeoForge.container().registerConfig(ModConfig.Type.SYNCED, spec, modId + "-server.toml");
    }
}
