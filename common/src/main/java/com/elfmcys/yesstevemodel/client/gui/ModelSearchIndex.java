package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.pinyin.PinyinMatcher.Text;
import com.elfmcys.yesstevemodel.resource.models.ModelPackData;
import com.elfmcys.yesstevemodel.util.FileTypeUtil;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.elfmcys.yesstevemodel.pinyin.PinyinMatcher.text;

/** Localized fields belong to a single catalog snapshot and language. Build them on first search. */
final class ModelSearchIndex {
    record Model(Text id, Text fileName, Text name, Text tips, List<Text> authors, Text display) {
        boolean matchesAuthor(String query) {
            for (Text author : authors) if (author.indexOfLowerCase(query) >= 0) return true;
            return false;
        }
    }

    record Pack(String path, Text segment, Text display, Text name, Text description) {
        boolean matches(String query) {
            return segment.indexOfLowerCase(query) >= 0
                    || name != null && name.indexOfLowerCase(query) >= 0
                    || description != null && description.indexOfLowerCase(query) >= 0;
        }
    }

    record Author(Text name, int count) {}

    final String locale;
    private final Map<String, ModelAssembly> models;
    private final Map<String, ModelPackData> packs;
    private final Map<String, Model> fields = new HashMap<>();
    private final Map<String, Pack> folders = new LinkedHashMap<>();
    private List<Model> displayModels;
    private List<Author> authors;

    ModelSearchIndex(String locale, Map<String, ModelAssembly> models, Map<String, ModelPackData> packs) {
        this.locale = locale;
        this.models = models;
        this.packs = packs;
    }

    /** Catalog items keep their display assembly until their metadata or authorization changes. */
    void reuseUnchanged(ModelSearchIndex previous) {
        if (!locale.equals(previous.locale)) return;
        previous.fields.forEach((id, terms) -> {
            if (models.get(id) == previous.models.get(id)) fields.put(id, terms);
        });
    }

    Model model(String id) {
        return fields.computeIfAbsent(id, key -> describe(key, models.get(key)));
    }

    private Model describe(String id, ModelAssembly model) {
        Text fileName = text(FileTypeUtil.splitFileNameAndParentDir(id).left());
        var metadata = model.getModelData().getExtraInfo();
        if (metadata == null) return new Model(text(id), fileName, text(""), text(""), List.of(), fileName);
        Text name = text(ModelMetadataPresenter.getLocalizedModelStringForLocale(model, locale, "metadata.name", metadata.getName()));
        Text tips = text(ModelMetadataPresenter.getLocalizedModelStringForLocale(model, locale, "metadata.tips", metadata.getTips()));
        Text display = StringUtils.isBlank(metadata.getName()) || name.value().isBlank() ? fileName : name;
        var names = new ArrayList<Text>(metadata.getAuthors().size());
        for (int i = 0; i < metadata.getAuthors().size(); i++) {
            names.add(text(ModelMetadataPresenter.getLocalizedModelStringForLocale(model, locale,
                    "metadata.authors." + i + ".name", metadata.getAuthors().get(i).getName())));
        }
        return new Model(text(id), fileName, name, tips, List.copyOf(names), display);
    }

    Map<String, Pack> folders() {
        if (folders.isEmpty()) packs.forEach((path, pack) -> {
            Text segment = text(FileTypeUtil.getFinalPathSegment(path));
            Text name = text(ModelMetadataPresenter.getLocalizedStringForLocale(pack, locale, "name", pack.getName()));
            Text display = name.value().isBlank() ? segment : name;
            boolean translated = pack.getTranslations() != null;
            Text description = translated && pack.getDescription() != null ? text(ModelMetadataPresenter.getLocalizedStringForLocale(
                    pack, locale, "description", pack.getDescription())) : null;
            folders.put(path, new Pack(path, segment, display, translated ? name : null, description));
        });
        return folders;
    }

    // Suggestions prefer live metadata, while list filtering always uses the stable catalog.
    // Store only the text for live models so closing a preview can evict its geometry and textures.
    List<Model> displayModels() {
        if (displayModels == null) {
            var display = ClientModelManager.getCatalogDisplayModels();
            var items = new ArrayList<Model>(display.size());
            display.forEach((id, runtime) -> items.add(runtime == models.get(id) ? model(id) : describe(id, runtime)));
            displayModels = items;
        }
        return displayModels;
    }

    List<Author> authors() {
        if (authors == null) {
            Map<String, Integer> counts = new LinkedHashMap<>();
            for (Model model : displayModels()) {
                for (Text author : model.authors()) {
                    if (!author.value().isBlank()) counts.merge(author.value(), 1, Integer::sum);
                }
            }
            authors = new ArrayList<>(counts.size());
            counts.forEach((name, count) -> authors.add(new Author(text(name), count)));
        }
        return authors;
    }

    void invalidateDisplay() {
        displayModels = null;
        authors = null;
    }
}
