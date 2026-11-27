package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.ClientModelBlacklist;
import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.model.LocalModelRepository;
import com.elfmcys.yesstevemodel.model.ModelCatalogEntry;
import com.elfmcys.yesstevemodel.model.cache.BuiltinModelSource;
import dev.architectury.platform.Platform;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/** Enumeration only. Disabled entries stay visible without requesting runtime assemblies. */
final class ModelDisableCatalog {
    final Map<String, Path> folders = new HashMap<>();
    private BuiltinModelSource builtins;
    private final Map<String, GallerySelection.Model> entries = new TreeMap<>();

    List<GallerySelection.Model> read() throws IOException {
        entries.clear(); folders.clear();
        builtins = BuiltinModelSource.open(Platform.getConfigFolder().resolve(YesSteveModel.MOD_ID), false);
        for (Path folder : builtins.tree().modelFolders()) {
            String id = builtins.root().relativize(folder).toString().replace('\\', '/');
            folders.put(id, folder);
            put(id, basename(id), "builtin", !builtins.allows(folder));
        }
        var displays = ClientModelManager.getCatalogDisplayModels();
        ClientModelManager.getCatalogEntries().forEach((id, entry) -> {
            boolean builtin = entry.source() instanceof ModelCatalogEntry.BuiltinSource
                    || entry.source() instanceof LocalModelRepository.DiscoveredSource local && local.builtin() != null;
            String source = builtin ? "builtin" : entry.source() instanceof LocalModelRepository.DiscoveredSource ? "custom" : "server";
            if (entry.source() instanceof LocalModelRepository.DiscoveredSource local && java.nio.file.Files.isDirectory(local.file())) folders.put(id, local.file());
            var metadata = entry.metadata();
            String name = metadata != null && metadata.getExtraInfo() != null ? metadata.getExtraInfo().getName() : basename(id);
            if (metadata != null) {
                String locale = Minecraft.getInstance().getLanguageManager().getSelected();
                Map<String, String> localized = metadata.getTranslations().get(locale);
                if (localized == null) localized = metadata.getTranslations().get(ModelMetadataPresenter.DEFAULT_LOCALE);
                if (localized != null) name = localized.getOrDefault("metadata.name", name);
            }
            var display = displays.get(id);
            if (display != null) name = ModelMetadataPresenter.getLocalizedModelString(display, "metadata.name", name);
            put(id, name, source, false);
        });
        ClientModelBlacklist.disabledModels().forEach(id -> {
            if (!entries.containsKey(id)) put(id, basename(id), "unavailable", false);
        });
        return List.copyOf(entries.values());
    }
    private void put(String id, String name, String source, boolean legacy) {
        if ("default".equals(id)) return;
        GallerySelection.Model existing = entries.get(id);
        if (existing != null) {
            if ("builtin".equals(existing.source())) source = "builtin";
            legacy |= existing.legacyDisabled();
        }
        entries.put(id, new GallerySelection.Model(id, name == null || name.isBlank() ? basename(id) : name, source,
                legacy || ClientModelBlacklist.isDisabled(id), !GeneralConfig.canDisableModel(id), legacy));
    }
    /** Keep hand-authored regex rules intact; only remove exact rules made by the old GUI. */
    boolean enableLegacy(String id) throws IOException {
        Path folder = folders.get(id);
        if (folder == null) return true;
        builtins.enableModels(List.of(folder));
        builtins = BuiltinModelSource.open(Platform.getConfigFolder().resolve(YesSteveModel.MOD_ID), false);
        return builtins.allows(folder);
    }
    static String basename(String id) {
        String trimmed = id.endsWith("/") ? id.substring(0, id.length() - 1) : id;
        return trimmed.substring(trimmed.lastIndexOf('/') + 1);
    }
}
