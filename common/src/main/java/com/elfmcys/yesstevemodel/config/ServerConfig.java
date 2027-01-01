package com.elfmcys.yesstevemodel.config;

import com.electronwill.nightconfig.core.file.FileNotFoundAction;
import com.electronwill.nightconfig.toml.TomlParser;
import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.api.config.ConfigRegistration;
import com.google.common.collect.Lists;
import dev.architectury.platform.Platform;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.nio.file.Path;
import java.util.List;

public class ServerConfig {
    static final String FILE_NAME = YesSteveModel.MOD_ID + "-server.toml";
    static final String FOLDERS_KEY = "AdditionalModelFolders";
    private static ModConfigSpec.ConfigValue<List<? extends String>> additionalFolders;

    public static ModConfigSpec.IntValue THREAD_COUNT;

    public static ModConfigSpec.IntValue MODEL_DECOMPRESSION_LIMIT_MIB;

    public static ModConfigSpec.IntValue BANDWIDTH_LIMIT;

    public static ModConfigSpec.IntValue PLAYER_SYNC_TIMEOUT;

    public static ModConfigSpec.BooleanValue LOW_BANDWIDTH_USAGE;

    public static ModConfigSpec.BooleanValue CAN_SWITCH_MODEL;

    public static ModConfigSpec.ConfigValue<String> DEFAULT_MODEL_ID;

    public static ModConfigSpec.ConfigValue<String> DEFAULT_MODEL_TEXTURE;

    public static ModConfigSpec.IntValue ACCEPT_SOUND_FX;

    public static ModConfigSpec.ConfigValue<List<String>> CLIENT_NOT_DISPLAY_MODELS;

    public static ModConfigSpec buildSpec() {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        defineOptions(builder);
        return builder.build();
    }

    static List<? extends String> additionalModelFolders() {
        if (additionalFolders == null) return List.of();
        if (ConfigRegistration.isLoadedFromDisk(FILE_NAME)) return additionalFolders.get();

        // The synced spec may be unloaded or supplied by a remote server. Only scan local paths.
        Path file = Platform.getConfigFolder().resolve(FILE_NAME);
        try {
            Object value = new TomlParser().parse(file, FileNotFoundAction.READ_NOTHING).get(FOLDERS_KEY);
            if (value instanceof List<?> folders) {
                return folders.stream().filter(ServerConfig::validFolder).map(String.class::cast).toList();
            }
        } catch (RuntimeException error) {
            YesSteveModel.LOGGER.warn("[YSM] Cannot read model folders from {}", file, error);
        }
        return List.of();
    }

    static boolean validFolder(Object value) {
        return value instanceof String path && !path.isBlank();
    }

    private static void defineOptions(ModConfigSpec.Builder builder) {
        builder.comment("The default model ID when a player first enters the game");
        DEFAULT_MODEL_ID = builder.define("DefaultModelId", "default");
        builder.comment("The default model texture when a player first enters the game");
        DEFAULT_MODEL_TEXTURE = builder.define("DefaultModelTexture", "default");
        builder.comment("Whether or not players are allowed to switch models");
        CAN_SWITCH_MODEL = builder.define("CanSwitchModel", true);
        builder.comment("Models that are not displayed on the client model selection screen");
        builder.comment("Example: [\"default\", \"misc_3_default_boy\", \"misc_1_alex\", \"misc_2_steve\", \"wine_fox_1_taisho_maid\", \"wine_fox_7_jk\"]");
        CLIENT_NOT_DISPLAY_MODELS = builder.define("ClientNotDisplayModels", Lists.newArrayList());
        builder.comment("Additional model folders, absolute or relative to the game directory.",
                "Example: AdditionalModelFolders = ['D:/Models', 'shared/models']",
                "For identical model IDs, the first match wins: instance ysm/model, config/yes_steve_model/custom,",
                "listed folders in order, .minecraft/ysm/model, upstream, builtin.");
        additionalFolders = builder.defineListAllowEmpty(FOLDERS_KEY, List.of(), () -> "", ServerConfig::validFolder);
        builder.push("server_scheduler");
        builder.comment("Maximum decoded bytes per model in MiB, also limited to one third of the JVM maximum heap.");
        MODEL_DECOMPRESSION_LIMIT_MIB = builder.defineInRange("ModelDecompressionLimitMiB", 768, 1, 2047);
        builder.comment("Concurrent level for processing models. Value 0 means AUTO.");
        THREAD_COUNT = builder.defineInRange("ThreadCount", 0, 0, Math.max(2, Runtime.getRuntime().availableProcessors() - 1));
        builder.comment("Bandwidth limitation during distributing models to players.(In Mbps)");
        BANDWIDTH_LIMIT = builder.defineInRange("BandwidthLimit", 5, 1, 999);
        builder.comment("Timeout for players to respond to synchronization. Value not greater than 10 means AUTO.(In seconds)");
        PLAYER_SYNC_TIMEOUT = builder.defineInRange("PlayerSyncTimeout", 0, 0, 120);
        builder.comment("Suppress network synchronization of partial features to reduce bandwidth usage");
        builder.comment("Only effective when there are tons of players");
        LOW_BANDWIDTH_USAGE = builder.define("LowBandwidthUsage", false);
        builder.comment("Skip sound effect processing to reduce server bandwidth and client memory usage");
        builder.comment("0: Accept all sounds (Default)");
        builder.comment("1: Accept short sounds only (Shorter than 4s and smaller than 40KB)");
        builder.comment("2: Reject all sounds (Not recommended)");
        builder.comment("Note: Takes effect after model reloading. Increasing this option does not cause model resynchronization, whereas decreasing it does.");
        ACCEPT_SOUND_FX = builder.defineInRange("AcceptSoundFX", 0, 0, 2);
        builder.pop();
    }
}
