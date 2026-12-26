package com.elfmcys.yesstevemodel.api.config.fabric;

import com.elfmcys.yesstevemodel.config.ConfigCorrector;
import net.neoforged.neoforge.common.ModConfigSpec;
import fuzs.forgeconfigapiport.fabric.fml.config.ModConfig;
import fuzs.forgeconfigapiport.fabric.fml.config.ModConfigs;
import fuzs.forgeconfigapiport.fabric.api.v6.ConfigRegistry;
import fuzs.forgeconfigapiport.fabric.api.v6.ModConfigEvents;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class ConfigRegistrationImpl {
    private static final Set<String> REGISTERED_EVENTS = ConcurrentHashMap.newKeySet();

    private ConfigRegistrationImpl() {}

    public static void registerClient(String modId, ModConfigSpec spec) {
        registerCorrectionEvents(modId);
        ConfigRegistry.INSTANCE.register(modId, ModConfig.Type.CLIENT, spec);
    }

    public static boolean isLoadedFromDisk(String fileName) {
        ModConfig config = ModConfigs.getFileMap().get(fileName);
        return config != null && config.getFullPath() != null;
    }

    public static void registerServer(String modId, ModConfigSpec spec) {
        registerCorrectionEvents(modId);
        ConfigRegistry.INSTANCE.register(modId, ModConfig.Type.SYNCED, spec, modId + "-server.toml");
    }

    private static void registerCorrectionEvents(String modId) {
        if (!REGISTERED_EVENTS.add(modId)) return;
        ModConfigEvents.loading(modId).register(ConfigRegistrationImpl::correct);
        ModConfigEvents.reloading(modId).register(ConfigRegistrationImpl::correct);
    }

    private static void correct(ModConfig config) {
        if (config.getSpec() instanceof ModConfigSpec spec && config.getLoadedConfig() != null) {
            ConfigCorrector.correct(spec, config.getLoadedConfig());
        }
    }
}
