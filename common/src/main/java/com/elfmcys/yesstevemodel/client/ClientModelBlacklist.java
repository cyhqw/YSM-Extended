package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.config.GeneralConfig;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Client-wide model IDs, independent of source, content hash and server authorization. */
public final class ClientModelBlacklist {
    private ClientModelBlacklist() {}

    public static List<? extends String> disabledModels() {
        return GeneralConfig.DISABLED_MODELS == null ? List.of() : GeneralConfig.DISABLED_MODELS.get();
    }

    public static boolean isDisabled(String id) {
        return id != null && disabledModels().contains(id);
    }

    public static int disableModels(Collection<String> ids) {
        var config = GeneralConfig.DISABLED_MODELS;
        if (config == null) throw new IllegalStateException("Client model configuration is not loaded");
        List<? extends String> previous = config.get();
        Set<String> updated = new LinkedHashSet<>(previous);
        for (String id : ids) if (id != null && !id.isBlank()) updated.add(id);
        int count = updated.size() - new LinkedHashSet<>(previous).size();
        if (count == 0) return 0;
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
