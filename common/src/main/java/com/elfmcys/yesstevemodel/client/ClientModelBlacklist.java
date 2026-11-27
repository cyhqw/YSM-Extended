package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.config.GeneralConfig;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Model IDs disabled on the client and its integrated server, independent of source and content hash. */
public final class ClientModelBlacklist {
    private ClientModelBlacklist() {}

    public static List<? extends String> disabledModels() {
        return GeneralConfig.disabledModels();
    }

    public static boolean isDisabled(String id) {
        return GeneralConfig.isModelDisabled(id);
    }

    public static int disableModels(Collection<String> ids) {
        var config = GeneralConfig.DISABLED_MODELS;
        if (config == null) throw new IllegalStateException("Client model configuration is not loaded");
        List<? extends String> previous = config.get();
        Set<String> updated = new LinkedHashSet<>(disabledModels());
        int previousCount = updated.size();
        for (String id : ids) if (GeneralConfig.canDisableModel(id)) updated.add(id);
        int count = updated.size() - previousCount;
        if (List.copyOf(updated).equals(previous)) return 0;
        config.set(List.copyOf(updated));
        try {
            config.save();
        } catch (RuntimeException error) {
            config.set(previous);
            throw error;
        }
        return count;
    }

    public static int enableModels(Collection<String> ids) {
        var config = GeneralConfig.DISABLED_MODELS;
        if (config == null) throw new IllegalStateException("Client model configuration is not loaded");
        List<? extends String> previous = config.get();
        Set<String> updated = new LinkedHashSet<>(disabledModels());
        int previousCount = updated.size();
        updated.removeAll(ids);
        int count = previousCount - updated.size();
        if (List.copyOf(updated).equals(previous)) return 0;
        config.set(List.copyOf(updated));
        try {
            config.save();
        } catch (RuntimeException error) {
            config.set(previous);
            throw error;
        }
        return count;
    }
}
