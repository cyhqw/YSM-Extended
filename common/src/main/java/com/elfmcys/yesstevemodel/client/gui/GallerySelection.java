package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.pinyin.PinyinMatcher;

import java.util.*;

/** Selection is independent of paging, search, folder expansion and model reloads. */
final class GallerySelection {
    record Model(String id, String name, String source, boolean disabled, boolean protectedModel, boolean legacyDisabled) {}
    record Folder(String path, int depth, int disabled, int total, boolean expandable) {}
    private final Map<String, Model> models = new TreeMap<>();
    final Set<String> selected = new LinkedHashSet<>();
    final Set<String> collapsed = new HashSet<>();
    String path = "", source = "", search = "";
    int page, treeScroll;

    void replace(Collection<Model> entries) {
        models.clear();
        entries.forEach(model -> models.put(model.id, model));
        selected.removeIf(id -> !models.containsKey(id) || models.get(id).disabled || models.get(id).protectedModel);
    }
    List<Model> all() { return List.copyOf(models.values()); }
    List<Model> filtered() {
        String query = search.toLowerCase(Locale.ROOT);
        return models.values().stream().filter(model ->
                (source.isEmpty() || source.equals(model.source)) && within(model.id, path)
                        && (query.isEmpty() || PinyinMatcher.contains(model.id, query) || PinyinMatcher.contains(model.name, query))).toList();
    }
    List<Model> page(int size) {
        List<Model> visible = filtered();
        page = Math.clamp(page, 0, Math.max(0, (visible.size() - 1) / size));
        return visible.subList(page * size, Math.min(visible.size(), (page + 1) * size));
    }
    int pages(int size) { return Math.max(1, (filtered().size() + size - 1) / size); }
    void toggle(String id) {
        Model model = models.get(id);
        if (model == null || model.disabled || model.protectedModel) return;
        if (!selected.remove(id)) selected.add(id);
    }
    void selectVisible() { filtered().stream().filter(model -> !model.disabled && !model.protectedModel).forEach(model -> selected.add(model.id)); }
    void setDisabled(Collection<String> ids, boolean disabled) {
        for (String id : ids) {
            Model model = models.get(id);
            if (model != null) models.put(id, new Model(id, model.name, model.source, disabled, model.protectedModel, model.legacyDisabled));
        }
        selected.removeAll(ids);
    }
    List<Folder> folders() {
        Map<String, List<Model>> directories = new TreeMap<>();
        models.values().stream().filter(model -> source.isEmpty() || source.equals(model.source)).forEach(model -> {
            int slash = model.id.indexOf('/');
            while (slash >= 0) {
                directories.computeIfAbsent(model.id.substring(0, slash + 1), key -> new ArrayList<>()).add(model);
                slash = model.id.indexOf('/', slash + 1);
            }
        });
        return directories.entrySet().stream().filter(entry -> collapsed.stream().noneMatch(parent ->
                        !parent.equals(entry.getKey()) && entry.getKey().startsWith(parent)))
                .map(entry -> new Folder(entry.getKey(), (int) entry.getKey().chars().filter(c -> c == '/').count() - 1,
                        (int) entry.getValue().stream().filter(Model::disabled).count(), entry.getValue().size(),
                        directories.keySet().stream().anyMatch(child -> !child.equals(entry.getKey()) && child.startsWith(entry.getKey())))).toList();
    }
    private static boolean within(String id, String path) { return path.isEmpty() || id.startsWith(path.endsWith("/") ? path : path + '/'); }
}
