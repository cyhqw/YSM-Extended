package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.pinyin.PinyinMatcher;
import com.google.common.collect.Iterables;

import java.util.*;

/** Selection is independent of paging, search, folder expansion and model reloads. */
final class GallerySelection {
    record Model(String id, String name, String source, boolean disabled, boolean protectedModel, boolean legacyDisabled) {}
    record Branch(String source, String path) {
        static final Branch ALL = new Branch("", "");
        Branch parent() { return path.isEmpty() ? ALL : new Branch(source, ModelListQuery.parentPath(path)); }
        boolean contains(String otherSource, String otherPath) {
            return (source.isEmpty() || source.equals(otherSource)) && otherPath.startsWith(path);
        }
    }
    record TreeRow(Branch branch, List<Boolean> followingSiblings, int disabled, int total, boolean expandable, boolean expanded) {}
    record TreeActions(List<Model> toEnable, List<String> toDisable) {}
    private static final List<String> SOURCES = List.of("builtin", "custom", "server");
    private static final class Directory {
        final List<Branch> children = new ArrayList<>();
        int disabled, total;
        void count(Model model) { total++; if (model.disabled) disabled++; }
    }
    private final Map<String, Model> models = new TreeMap<>();
    private final Map<Branch, Directory> directories = new HashMap<>();
    private final Set<Branch> expanded = new HashSet<>();
    final Set<String> selected = new LinkedHashSet<>();
    private Branch current = Branch.ALL;
    private Branch filteredBranch;
    private String filteredSearch;
    private boolean filteredDisabledOnly;
    private List<Model> filteredModels;
    String search = "";
    boolean showDisabledOnly;
    int page, treeScroll;

    boolean replace(Collection<Model> entries) {
        if (Iterables.elementsEqual(entries, models.values())) return false;
        models.clear();
        entries.forEach(model -> models.put(model.id, model));
        selected.removeIf(id -> !models.containsKey(id) || models.get(id).disabled || models.get(id).protectedModel);
        rebuildTree();
        return true;
    }
    int size() { return models.size(); }
    Branch current() { return current; }
    TreeActions treeActions(Branch branch) {
        List<Model> toEnable = new ArrayList<>();
        List<String> toDisable = new ArrayList<>();
        String query = search.toLowerCase(Locale.ROOT);
        for (Model model : models.values()) {
            if (!branch.contains(model.source, model.id) || !matches(model, query)) continue;
            if (model.disabled) toEnable.add(model);
            else if (!model.protectedModel) toDisable.add(model.id);
        }
        return new TreeActions(toEnable, toDisable);
    }
    private boolean matches(Model model, String query) {
        return (!showDisabledOnly || model.disabled) && (query.isEmpty()
                || PinyinMatcher.contains(model.id, query) || PinyinMatcher.contains(model.name, query));
    }
    List<Model> filtered() {
        if (filteredModels != null && current.equals(filteredBranch) && search.equals(filteredSearch)
                && showDisabledOnly == filteredDisabledOnly) return filteredModels;
        String query = search.toLowerCase(Locale.ROOT);
        boolean recursive = current.path().isEmpty() || !query.isEmpty();
        filteredModels = models.values().stream().filter(model ->
                current.contains(model.source, model.id)
                        && (recursive || model.id.indexOf('/', current.path.length()) < 0)
                        && matches(model, query)).toList();
        filteredBranch = current;
        filteredSearch = search;
        filteredDisabledOnly = showDisabledOnly;
        return filteredModels;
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
            selected.remove(id);
            Model model = models.get(id);
            if (model == null || model.disabled == disabled) continue;
            models.put(id, new Model(id, model.name, model.source, disabled, model.protectedModel, false));
            int change = disabled ? 1 : -1;
            directories.get(new Branch(model.source, "")).disabled += change;
            for (int slash = id.indexOf('/'); slash >= 0; slash = id.indexOf('/', slash + 1)) {
                directories.get(new Branch(model.source, id.substring(0, slash + 1))).disabled += change;
            }
        }
        filteredModels = null;
    }
    private void rebuildTree() {
        filteredModels = null;
        directories.clear();
        for (Model model : models.values()) {
            Directory parent = directories.computeIfAbsent(new Branch(model.source, ""), ignored -> new Directory());
            parent.count(model);
            for (int slash = model.id.indexOf('/'); slash >= 0; slash = model.id.indexOf('/', slash + 1)) {
                var branch = new Branch(model.source, model.id.substring(0, slash + 1));
                Directory child = directories.get(branch);
                if (child == null) {
                    child = new Directory();
                    directories.put(branch, child);
                    parent.children.add(branch);
                }
                child.count(model);
                parent = child;
            }
        }
        expanded.retainAll(directories.keySet());
        while (!current.equals(Branch.ALL) && !directories.containsKey(current)) {
            current = current.parent();
            page = 0;
        }
    }
    void navigate(Branch branch) {
        current = branch;
        page = 0;
        if (branch.equals(Branch.ALL)) treeScroll = 0;
        else for (Branch ancestor = branch; !ancestor.equals(Branch.ALL); ancestor = ancestor.parent()) setExpanded(ancestor, true);
    }
    void setExpanded(Branch branch, boolean open) {
        if (open) {
            Directory directory = directories.get(branch);
            if (directory != null && !directory.children.isEmpty()) expanded.add(branch);
        } else {
            expanded.remove(branch);
            if (!current.equals(branch) && branch.contains(current.source, current.path)) {
                current = branch;
                page = 0;
            }
        }
    }
    List<TreeRow> treeRows() {
        List<TreeRow> rows = new ArrayList<>();
        for (String source : SOURCES) {
            var branch = new Branch(source, "");
            if (directories.containsKey(branch)) appendRows(rows, branch, new ArrayList<>());
        }
        return rows;
    }
    private void appendRows(List<TreeRow> rows, Branch branch, List<Boolean> followingSiblings) {
        Directory directory = directories.get(branch);
        boolean open = !directory.children.isEmpty() && expanded.contains(branch);
        rows.add(new TreeRow(branch, List.copyOf(followingSiblings), directory.disabled, directory.total, !directory.children.isEmpty(), open));
        if (!open) return;
        for (int index = 0; index < directory.children.size(); index++) {
            followingSiblings.add(index + 1 < directory.children.size());
            appendRows(rows, directory.children.get(index), followingSiblings);
            followingSiblings.removeLast();
        }
    }
}
