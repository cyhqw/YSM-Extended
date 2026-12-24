package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.pinyin.PinyinMatcher;
import com.elfmcys.yesstevemodel.resource.models.Metadata;
import com.elfmcys.yesstevemodel.resource.models.ModelPackData;
import com.elfmcys.yesstevemodel.util.FileTypeUtil;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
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

    record Catalog(Map<String, ModelAssembly> models, Map<String, ModelPackData> packs, Set<String> disabledModels) {
        Catalog {
            models = Collections.unmodifiableMap(new LinkedHashMap<>(models));
            Map<String, ModelPackData> folders = new LinkedHashMap<>(packs);
            for (String id : models.keySet()) {
                ensurePackHierarchy(FileTypeUtil.splitFileNameAndParentDir(id).right(), folders);
            }
            packs = Collections.unmodifiableMap(folders);
            disabledModels = Set.copyOf(disabledModels);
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
        if (filters.category() == Category.ALL) {
            // The first ID at or after a prefix proves whether the folder has any descendants.
            var disabled = new TreeSet<>(catalog.disabledModels());
            var enabled = disabled.isEmpty() ? null : new TreeSet<>(catalog.models().keySet());
            catalog.packs().forEach((path, pack) -> {
                if (!withinPath(path, filters.path())) return;
                if (enabled != null && hasPrefix(disabled, path) && !hasPrefix(enabled, path)) return;
                if (matchesPack(path, pack, filters)) {
                    entries.add(new PackEntry(path, pack));
                }
            });
        }

        catalog.models().forEach((id, model) -> {
            if (filters.category() == Category.ALL && !withinPath(id, filters.path())) return;
            if (filters.category() == Category.AUTH && access.isLocked(id, model)) return;
            if (filters.category() == Category.STAR && !access.starredModels().contains(id)) return;
            if (matchesModel(id, model, filters)) {
                entries.add(new ModelEntry(id, model, access.isLocked(id, model)));
            }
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

    private static boolean matchesPack(String path, ModelPackData pack, Filters filters) {
        String search = filters.search();
        if (StringUtils.isBlank(search)) return isDirectChild(filters.path(), path);
        if (search.startsWith(TAG_SEARCH_PREFIX)) search = search.substring(TAG_SEARCH_PREFIX.length());
        if (PinyinMatcher.contains(FileTypeUtil.getFinalPathSegment(path), search)) return true;
        if (pack.getTranslations() != null) {
            if (PinyinMatcher.contains(ModelMetadataPresenter.getLocalizedStringForLocale(
                    pack, filters.locale(), "name", pack.getName()), search)) return true;
            String description = pack.getDescription();
            return description != null && PinyinMatcher.contains(ModelMetadataPresenter.getLocalizedStringForLocale(
                    pack, filters.locale(), "description", description), search);
        }
        return false;
    }

    private static boolean matchesModel(String id, ModelAssembly model, Filters filters) {
        String search = filters.search();
        var location = FileTypeUtil.splitFileNameAndParentDir(id);
        if (filters.hiddenModels().contains(id) || filters.hiddenModels().contains(location.left())) return false;
        if (StringUtils.isBlank(search)) {
            return filters.category() != Category.ALL || location.right().equals(filters.path());
        }
        if (search.startsWith(TAG_SEARCH_PREFIX)) return false;
        Metadata metadata = model.getModelData().getExtraInfo();
        if (search.startsWith(AUTHOR_SEARCH_PREFIX)) {
            return metadata != null && matchesAuthor(model, metadata, filters.locale(), search.substring(AUTHOR_SEARCH_PREFIX.length()));
        }
        if (PinyinMatcher.contains(id, search)) return true;
        if (metadata == null) return false;
        return PinyinMatcher.contains(ModelMetadataPresenter.getLocalizedModelStringForLocale(
                model, filters.locale(), "metadata.name", metadata.getName()), search)
                || PinyinMatcher.contains(ModelMetadataPresenter.getLocalizedModelStringForLocale(
                model, filters.locale(), "metadata.tips", metadata.getTips()), search)
                || matchesAuthor(model, metadata, filters.locale(), search);
    }

    private static boolean matchesAuthor(ModelAssembly model, Metadata metadata, String locale, String search) {
        for (int i = 0; i < metadata.getAuthors().size(); i++) {
            String name = ModelMetadataPresenter.getLocalizedModelStringForLocale(model, locale,
                    "metadata.authors.%d.name".formatted(i), metadata.getAuthors().get(i).getName());
            if (PinyinMatcher.contains(name, search)) return true;
        }
        return false;
    }
}
