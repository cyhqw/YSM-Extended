package com.elfmcys.yesstevemodel.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import net.neoforged.fml.config.IConfigSpec;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Validates every loaded config value against its {@link ModConfigSpec} definition and resets
 * unknown or invalid values to their defaults instead of clamping them to a range boundary.
 */
public final class ConfigCorrector {
    private static final Logger LOGGER = LogManager.getLogger("yes_steve_model");

    private ConfigCorrector() {
    }

    public static void onConfigLoaded(ModConfig config) {
        if (config.getSpec() instanceof ModConfigSpec spec) {
            correct(spec, config.getLoadedConfig());
        }
    }

    /** Corrects the loaded config in place and saves it when anything changed. */
    public static int correct(ModConfigSpec spec, IConfigSpec.ILoadedConfig loadedConfig) {
        if (spec == null || loadedConfig == null) return 0;
        int corrected = correct(spec, loadedConfig.config());
        GeneralConfig.onConfigLoaded(spec);
        if (corrected > 0) loadedConfig.save();
        return corrected;
    }

    /** Resets every value that does not satisfy its spec definition to the default value. */
    public static int correct(ModConfigSpec spec, CommentedConfig config) {
        if (spec == null || config == null) return 0;
        int corrected = correctValues(spec.getSpec(), config, List.of());
        // Let the spec handle missing keys, unknown keys and comment updates after invalid values were reset.
        corrected += spec.correct(config, (action, path, oldValue, newValue) -> {});
        return corrected;
    }

    private static int correctValues(UnmodifiableConfig specSection, CommentedConfig configSection, List<String> prefix) {
        int corrected = 0;
        for (Map.Entry<String, Object> entry : specSection.valueMap().entrySet()) {
            String key = entry.getKey();
            Object specValue = entry.getValue();
            if (specValue instanceof UnmodifiableConfig subSpec) {
                Object current = configSection.get(key);
                if (current instanceof CommentedConfig subConfig) {
                    List<String> path = append(prefix, key);
                    corrected += correctValues(subSpec, subConfig, path);
                }
            } else if (specValue instanceof ModConfigSpec.ValueSpec valueSpec) {
                if (!configSection.contains(key)) continue;
                Object raw = configSection.get(key);
                if (!isValid(valueSpec, raw)) {
                    Object defaultValue = toConfigValue(valueSpec.getDefault());
                    configSection.set(key, defaultValue);
                    corrected++;
                    LOGGER.warn("[YSM] Config value {} was {}, which is not supported; resetting to default {}",
                            String.join(".", append(prefix, key)), raw, defaultValue);
                }
            }
        }
        return corrected;
    }

    private static boolean isValid(ModConfigSpec.ValueSpec valueSpec, Object raw) {
        if (raw == null) return false;
        try {
            return valueSpec.test(raw);
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static Object toConfigValue(Object defaultValue) {
        if (defaultValue instanceof Enum<?> enumValue) return enumValue.name();
        if (defaultValue instanceof List<?> list) return new ArrayList<>(list);
        return defaultValue;
    }

    private static List<String> append(List<String> prefix, String key) {
        List<String> path = new ArrayList<>(prefix.size() + 1);
        path.addAll(prefix);
        path.add(key);
        return path;
    }
}
