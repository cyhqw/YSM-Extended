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

final class ModelListQuery {
    static final int PAGE_SIZE = 10;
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

    record PlayerAccess(boolean present, boolean localOnly, Set<String> authorizedModels, Set<String> starredModels) {
        PlayerAccess {
            authorizedModels = Set.copyOf(authorizedModels);
            starredModels = Set.copyOf(starredModels);
        }

        static PlayerAccess unavailable() {
            return new PlayerAccess(false, false, Set.of(), Set.of());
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

    record Result(Map<String, ModelPackData> packCatalog, List<Entry> entries) {
        Result {
            packCatalog = Collections.unmodifiableMap(new LinkedHashMap<>(packCatalog));
            entries = List.copyOf(entries);
        }

        Page page(int requestedPage) {
            return page(requestedPage, PAGE_SIZE);
        }

        Page page(int requestedPage, int pageSize) {
            if (pageSize < 1) throw new IllegalArgumentException("Page size must be positive");
            int maxPage = Math.max(0, (entries.size() - 1) / pageSize);
            int index = requestedPage > maxPage || requestedPage < 0 ? 0 : requestedPage;
            int start = index * pageSize;
            return new Page(index, maxPage, entries.subList(start, Math.min(start + pageSize, entries.size())));
        }
    }

    static Result query(Map<String, ModelAssembly> models, Map<String, ModelPackData> packs,
                        Filters filters, PlayerAccess access) {
        return query(models, packs, filters, access, Set.of());
    }

    static Result query(Map<String, ModelAssembly> models, Map<String, ModelPackData> packs,
                        Filters filters, PlayerAccess access, Set<String> disabledModels) {
        if (!access.present()) return new Result(packs, List.of());

        Map<String, ModelPackData> packCatalog = new LinkedHashMap<>(packs);
        List<Entry> packEntries = new ArrayList<>();
        if (filters.category() == Category.ALL) {
            for (String id : models.keySet()) {
                ensurePackHierarchy(FileTypeUtil.splitFileNameAndParentDir(id).right(), packCatalog);
            }
            packCatalog.forEach((path, pack) -> {
                if (disabledModels.stream().anyMatch(id -> id.startsWith(path))
                        && models.keySet().stream().noneMatch(id -> id.startsWith(path))) return;
                if (withinPath(path, filters.path()) && matchesPack(path, pack, filters)) {
                    packEntries.add(new PackEntry(path, pack));
                }
            });
        }

        List<Entry> modelEntries = new ArrayList<>();
        models.forEach((id, model) -> {
            if (filters.category() == Category.ALL && !withinPath(id, filters.path())) return;
            if (filters.category() == Category.AUTH && access.isLocked(id, model)) return;
            if (filters.category() == Category.STAR && !access.starredModels().contains(id)) return;
            if (matchesModel(id, model, filters)) {
                modelEntries.add(new ModelEntry(id, model, access.isLocked(id, model)));
            }
        });
        packEntries.sort(Comparator.comparing(Entry::id));
        modelEntries.sort(Comparator.comparing(Entry::id));
        packEntries.addAll(modelEntries);
        return new Result(packCatalog, packEntries);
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
                packs.putIfAbsent(key, new ModelPackData(key, FileTypeUtil.getFinalPathSegment(key), "", null, null));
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
        if (StringUtils.isBlank(search)) {
            var location = FileTypeUtil.splitFileNameAndParentDir(id);
            // Browsing uses hidden basenames; search retains the existing full-ID matching rule.
            return !filters.hiddenModels().contains(location.left()) && location.right().equals(filters.path());
        }
        if (filters.hiddenModels().contains(id) || search.startsWith(TAG_SEARCH_PREFIX)) return false;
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
