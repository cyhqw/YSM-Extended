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

    public static Set<String> disabledModelIds() {
        return GeneralConfig.disabledModelIds();
    }

    public static boolean isDisabled(String id) {
        return GeneralConfig.isModelDisabled(id);
    }

    public static int disableModels(Collection<String> ids) {
        return update(ids, true);
    }

    public static int enableModels(Collection<String> ids) {
        return update(ids, false);
    }

    private static synchronized int update(Collection<String> ids, boolean disable) {
        var config = GeneralConfig.DISABLED_MODELS;
        if (config == null) throw new IllegalStateException("Client model configuration is not loaded");
        List<? extends String> previous = config.get();
        // A reload may have replaced the spec before its snapshot callback runs.
        Set<String> updated = new LinkedHashSet<>();
        for (String id : previous) if (GeneralConfig.canDisableModel(id)) updated.add(id);
        int previousCount = updated.size();
        if (disable) {
            for (String id : ids) if (GeneralConfig.canDisableModel(id)) updated.add(id);
        } else {
            ids.forEach(updated::remove);
        }
        List<String> next = List.copyOf(updated);
        if (next.equals(previous)) {
            GeneralConfig.refreshDisabledModels();
            return 0;
        }
        config.set(next);
        try {
            config.save();
        } catch (RuntimeException error) {
            config.set(previous);
            throw error;
        } finally {
            GeneralConfig.refreshDisabledModels();
        }
        return Math.abs(previousCount - updated.size());
    }
}
