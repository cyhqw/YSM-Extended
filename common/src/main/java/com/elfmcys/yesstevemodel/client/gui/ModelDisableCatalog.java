package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.ClientModelBlacklist;
import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.ClientOnlyMode;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.model.LocalModelRepository;
import com.elfmcys.yesstevemodel.model.ServerModelManager;
import com.elfmcys.yesstevemodel.model.cache.BuiltinModelSource;
import com.elfmcys.yesstevemodel.model.cache.ModelSourceTraversal;
import net.minecraft.client.Minecraft;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/** Enumeration only. Disabled entries stay visible without requesting runtime assemblies. */
final class ModelDisableCatalog {
    private Map<String, Path> bundledPaths;
    private BuiltinModelSource builtins;

    List<GallerySelection.Model> read() throws IOException {
        Minecraft client = Minecraft.getInstance();
        boolean integrated = client.getSingleplayerServer() != null && !ClientOnlyMode.isActive();
        boolean localOnly = !integrated && (ClientOnlyMode.isActive() || client.getConnection() == null);
        boolean local = localOnly || integrated;
        builtins = BuiltinModelSource.open(LocalModelRepository.FOLDER, false);
        if (bundledPaths == null) bundledPaths = bundledPaths(builtins);
        Set<String> localIds = local ? LocalModelRepository.getLocalModelIds() : Set.of();
        Set<String> serverIds = localOnly ? Set.of() : ClientModelManager.getServerCatalogIds();
        Set<String> hiddenIds = integrated ? ServerModelManager.getHiddenModelIds() : Set.of();
        Set<String> disabled = ClientModelBlacklist.disabledModelIds();
        Set<String> ids = new TreeSet<>(bundledPaths.keySet());
        ids.addAll(localIds);
        ids.addAll(serverIds);
        ids.addAll(hiddenIds);
        ids.remove("default");
        var installed = ClientModelManager.getModelAssemblyMap();
        String locale = client.getLanguageManager().getSelected();
        List<GallerySelection.Model> entries = new ArrayList<>(ids.size());
        for (String id : ids) {
            Path bundled = bundledPaths.get(id);
            // A remote model can share an ID with a bundled model excluded by blacklist.txt.
            boolean builtin = bundled != null && !localIds.contains(id) && (local || !serverIds.contains(id));
            boolean legacy = builtin && !builtins.allows(bundled);
            if (legacy && integrated && (serverIds.contains(id) || hiddenIds.contains(id))) {
                builtin = false;
                legacy = false;
            }
            var entry = ClientModelManager.getCatalogEntry(id);
            var metadata = entry == null ? null : entry.metadata();
            String name = metadata != null && metadata.getExtraInfo() != null ? metadata.getExtraInfo().getName() : basename(id);
            if (metadata != null) {
                Map<String, String> localized = metadata.getTranslations().get(locale);
                if (localized == null) localized = metadata.getTranslations().get(ModelMetadataPresenter.DEFAULT_LOCALE);
                if (localized != null) name = localized.getOrDefault("metadata.name", name);
            }
            var display = installed.get(id);
            if (display != null) name = ModelMetadataPresenter.getLocalizedModelStringForLocale(display, locale, "metadata.name", name);
            entries.add(new GallerySelection.Model(id, name == null || name.isBlank() ? basename(id) : name,
                    builtin ? "builtin" : local ? "custom" : "server", legacy || disabled.contains(id), !GeneralConfig.canDisableModel(id), legacy));
        }
        return entries;
    }
    private static Map<String, Path> bundledPaths(BuiltinModelSource builtins) throws IOException {
        Map<String, Path> paths = new HashMap<>();
        boolean complete = ModelSourceTraversal.walk(builtins.root(), builtins.scan(), path -> true, new ModelSourceTraversal.Visitor() {
            @Override public void model(ModelSourceTraversal.ModelSource model) { paths.putIfAbsent(model.id(), model.sourceFile()); }
            @Override public void pack(Path directory, String folderPath) {}
            @Override public void failed(Path source, Exception error) { YesSteveModel.LOGGER.warn("[YSM] Failed to list bundled models in {}", source, error); }
        });
        if (!complete) throw new IOException("Incomplete bundled model inventory: " + builtins.root());
        return Map.copyOf(paths);
    }
    /** Keep hand-authored regex rules intact; only remove exact rules made by the old GUI. */
    List<String> enableLegacy(List<GallerySelection.Model> models) throws IOException {
        List<Path> folders = models.stream().filter(GallerySelection.Model::legacyDisabled)
                .map(model -> bundledPaths.get(model.id())).filter(Objects::nonNull).toList();
        if (!folders.isEmpty()) {
            builtins.enableModels(folders);
            builtins = BuiltinModelSource.open(LocalModelRepository.FOLDER, false);
        }
        List<String> allowed = new ArrayList<>(models.size());
        for (var model : models) {
            Path folder = model.legacyDisabled() ? bundledPaths.get(model.id()) : null;
            if (folder == null || builtins.allows(folder)) allowed.add(model.id());
        }
        return allowed;
    }
    static String basename(String id) {
        String trimmed = id.endsWith("/") ? id.substring(0, id.length() - 1) : id;
        return trimmed.substring(trimmed.lastIndexOf('/') + 1);
    }
}
