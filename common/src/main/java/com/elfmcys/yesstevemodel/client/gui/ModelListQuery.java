package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.resource.models.ModelPackData;
import com.elfmcys.yesstevemodel.util.FileTypeUtil;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

final class ModelListQuery {
    private static final String AUTHOR_SEARCH_PREFIX = "@";
    private static final String TAG_SEARCH_PREFIX = "#";

    private ModelListQuery() {}

    enum Category { ALL, AUTH, STAR }

    record Filters(String path, Category category, String search, String locale, Set<String> hiddenModels) {
        Filters {
            search = search.toLowerCase(Locale.ENGLISH);
            hiddenModels = Set.copyOf(hiddenModels);
        }
    }

    record PlayerAccess(boolean localOnly, Set<String> authorizedModels, Set<String> starredModels) {
        PlayerAccess {
            authorizedModels = Set.copyOf(authorizedModels);
            starredModels = Set.copyOf(starredModels);
        }

        private boolean isLocked(String id, ModelAssembly model) {
            return !localOnly && model.getTextureRegistry().isAuthModel() && !authorizedModels.contains(id);
        }
    }

    sealed interface Entry permits ModelEntry, PackEntry {
        String id();
    }

    record ModelEntry(String id, ModelAssembly model, boolean authLocked) implements Entry {}
    record PackEntry(String id, ModelPackData pack) implements Entry {}
    record Page(int index, int maxPage, List<Entry> entries) {}

    static final class Catalog {
        private final Map<String, ModelAssembly> models;
        private final Map<String, ModelPackData> packs;
        private final Set<String> disabledPacks = new HashSet<>();
        private ModelSearchIndex search;

        Catalog(Map<String, ModelAssembly> models, Map<String, ModelPackData> packs, Set<String> disabledModels) {
            this.models = Collections.unmodifiableMap(new LinkedHashMap<>(models));
            Map<String, ModelPackData> folders = new LinkedHashMap<>(packs);
            for (String id : models.keySet()) {
                ensurePackHierarchy(FileTypeUtil.splitFileNameAndParentDir(id).right(), folders);
            }
            this.packs = Collections.unmodifiableMap(folders);
            if (!disabledModels.isEmpty()) {
                // The first ID at or after a prefix proves whether a folder has descendants.
                var disabled = new TreeSet<>(disabledModels);
                var enabled = new TreeSet<>(models.keySet());
                for (String path : folders.keySet()) {
                    if (hasPrefix(disabled, path) && !hasPrefix(enabled, path)) disabledPacks.add(path);
                }
            }
        }

        ModelSearchIndex index(String locale) {
            if (search == null || !search.locale.equals(locale)) search = new ModelSearchIndex(locale, models, packs);
            return search;
        }
    }

    static Page page(List<Entry> entries, int requestedPage, int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("Page size must be positive");
        int maxPage = Math.max(0, (entries.size() - 1) / capacity);
        int index = requestedPage > maxPage || requestedPage < 0 ? 0 : requestedPage;
        int start = index * capacity;
        return new Page(index, maxPage, entries.subList(start, Math.min(start + capacity, entries.size())));
    }

    static List<Entry> query(Catalog catalog, Filters filters, PlayerAccess access) {
        List<Entry> entries = new ArrayList<>();
        ModelSearchIndex index = catalog.index(filters.locale());
        String search = filters.search();
        boolean browsing = StringUtils.isBlank(search);
        boolean tagSearch = search.startsWith(TAG_SEARCH_PREFIX);
        boolean authorSearch = search.startsWith(AUTHOR_SEARCH_PREFIX);
        if (filters.category() == Category.ALL) {
            String packQuery = tagSearch ? search.substring(TAG_SEARCH_PREFIX.length()) : search;
            catalog.packs.forEach((path, pack) -> {
                if (!withinPath(path, filters.path())) return;
                if (catalog.disabledPacks.contains(path)) return;
                if (browsing ? isDirectChild(filters.path(), path) : index.folders().get(path).matches(packQuery)) {
                    entries.add(new PackEntry(path, pack));
                }
            });
        }

        String modelQuery = authorSearch ? search.substring(AUTHOR_SEARCH_PREFIX.length()) : search;
        if (!tagSearch) catalog.models.forEach((id, model) -> {
            if (filters.category() == Category.ALL && !withinPath(id, filters.path())) return;
            if (filters.category() == Category.STAR && !access.starredModels().contains(id)) return;
            if (filters.hiddenModels().contains(id)) return;
            boolean locked = access.isLocked(id, model);
            if (filters.category() == Category.AUTH && locked) return;
            if (browsing) {
                var location = FileTypeUtil.splitFileNameAndParentDir(id);
                if (filters.hiddenModels().contains(location.left())) return;
                if (filters.category() == Category.ALL && !location.right().equals(filters.path())) return;
            } else {
                var fields = index.model(id);
                if (filters.hiddenModels().contains(fields.fileName().value())) return;
                if (!matchesModel(fields, modelQuery, authorSearch)) return;
            }
            entries.add(new ModelEntry(id, model, locked));
        });
        boolean browsingRoot = filters.category() == Category.ALL && filters.path().isEmpty() && filters.search().isBlank();
        entries.sort(Comparator.<Entry>comparingInt(entry -> {
            if (browsingRoot && "default".equals(entry.id())) return 0;
            return entry instanceof PackEntry ? 1 : 2;
        }).thenComparing(Entry::id));
        return List.copyOf(entries);
    }

    private static boolean hasPrefix(TreeSet<String> ids, String prefix) {
        String candidate = ids.ceiling(prefix);
        return candidate != null && candidate.startsWith(prefix);
    }

    private static boolean withinPath(String id, String path) {
        return StringUtils.isBlank(path) || id.startsWith(path);
    }

    private static void ensurePackHierarchy(String parent, Map<String, ModelPackData> packs) {
        if (StringUtils.isBlank(parent) || !parent.contains("/")) return;
        StringBuilder path = new StringBuilder();
        for (String part : parent.split("/")) {
            if (!part.isEmpty()) {
                path.append(part).append('/');
                String key = path.toString();
                packs.computeIfAbsent(key, id -> new ModelPackData(id, FileTypeUtil.getFinalPathSegment(id), "", null, null));
            }
        }
    }

    static boolean isDirectChild(String path, String candidate) {
        if (path.equals(candidate)) return false;
        if (!StringUtils.isBlank(path) && !candidate.startsWith(path)) return false;
        String relative = StringUtils.isBlank(path) ? candidate : candidate.substring(path.length());
        int slash = relative.indexOf('/');
        return slash == relative.length() - 1 && relative.lastIndexOf('/') == slash;
    }

    static String parentPath(String path) {
        if (path == null || path.isEmpty()) return "";
        String trimmed = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        int slash = trimmed.lastIndexOf('/');
        return slash < 0 ? "" : trimmed.substring(0, slash + 1);
    }

    private static boolean matchesModel(ModelSearchIndex.Model model, String query, boolean authorsOnly) {
        if (authorsOnly) return model.matchesAuthor(query);
        return model.id().indexOfLowerCase(query) >= 0 || model.name().indexOfLowerCase(query) >= 0
                || model.tips().indexOfLowerCase(query) >= 0 || model.matchesAuthor(query);
    }
}
