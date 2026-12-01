package com.elfmcys.yesstevemodel.model.cache;

import com.elfmcys.yesstevemodel.model.format.ServerModelInfo;
import com.elfmcys.yesstevemodel.resource.YSMServerMapper;
import com.elfmcys.yesstevemodel.resource.models.MainModelInfo;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Selector metadata only: no geometry, animation tracks, texture pixels or GPU resources. */
public class ModelMetadataSnapshot {
    public RawYsmModel.RawMetadata metadata;
    public RawYsmModel.RawProperties properties;
    public RawYsmModel.RawFooter footer;
    public int bones;
    public int cubes;
    public int faces;
    public Map<String, Map<String, String>> translations;

    public static ModelMetadataSnapshot capture(RawYsmModel raw) {
        return captureInto(raw, new ModelMetadataSnapshot());
    }

    /** Copies persisted fields, including legacy image data, without sharing mutable metadata. */
    public static <T extends ModelMetadataSnapshot> T copyInto(ModelMetadataSnapshot source, T result) {
        if (source.metadata != null) {
            result.metadata = textMetadata(source.metadata);
            result.metadata.extraAvatars = copyList(source.metadata.extraAvatars, ModelMetadataSnapshot::copyImage);
            if (source.metadata.authors != null) {
                for (int index = 0; index < source.metadata.authors.size(); index++) {
                    var author = source.metadata.authors.get(index);
                    if (author != null) result.metadata.authors.get(index).avatarImage = copyImage(author.avatarImage);
                }
            }
        }
        if (source.properties != null) {
            result.properties = textProperties(source.properties);
            result.properties.backgroundImages = copyList(source.properties.backgroundImages, ModelMetadataSnapshot::copyImage);
        }
        if (source.footer != null) {
            result.footer = new RawYsmModel.RawFooter();
            result.footer.version = source.footer.version;
            result.footer.unkInt1 = source.footer.unkInt1;
            result.footer.rand = source.footer.rand;
            result.footer.time = source.footer.time;
            result.footer.extra = source.footer.extra;
            result.footer.unkInt2 = source.footer.unkInt2;
        }
        result.bones = source.bones;
        result.cubes = source.cubes;
        result.faces = source.faces;
        result.translations = source.translations == null ? null : new LinkedHashMap<>();
        if (source.translations != null) source.translations.forEach((locale, entries) ->
                result.translations.put(locale, copyMap(entries)));
        return result;
    }

    public static <T extends ModelMetadataSnapshot> T captureInto(RawYsmModel raw, T result) {
        result.metadata = textMetadata(raw.metadata);
        result.properties = textProperties(raw.properties);
        result.footer = raw.footer;
        result.translations = new LinkedHashMap<>();
        raw.languageFiles.forEach((locale, language) -> result.translations.put(locale, new LinkedHashMap<>(language.data)));
        if (raw.mainEntity.mainModel != null) {
            result.bones = raw.mainEntity.mainModel.bones.size();
            for (var bone : raw.mainEntity.mainModel.bones) {
                result.cubes += bone.cubes.size();
                for (var cube : bone.cubes) result.faces += cube.faces.size();
            }
        }
        return result;
    }

    private static RawYsmModel.RawMetadata textMetadata(RawYsmModel.RawMetadata source) {
        RawYsmModel.RawMetadata result = new RawYsmModel.RawMetadata();
        result.name = source.name;
        result.tips = source.tips;
        result.licenseType = source.licenseType;
        result.licenseDescription = source.licenseDescription;
        result.links = copyMap(source.links);
        result.authors = copyList(source.authors, author -> {
            var copy = new RawYsmModel.RawMetadata.Author();
            copy.name = author.name;
            copy.role = author.role;
            copy.comment = author.comment;
            copy.avatar = author.avatar;
            copy.contacts = copyMap(author.contacts);
            return copy;
        });
        return result;
    }

    private static RawYsmModel.RawProperties textProperties(RawYsmModel.RawProperties source) {
        RawYsmModel.RawProperties result = new RawYsmModel.RawProperties();
        result.sha256 = source.sha256;
        result.widthScale = source.widthScale;
        result.heightScale = source.heightScale;
        result.defaultTexture = source.defaultTexture;
        result.previewAnimation = source.previewAnimation;
        result.isFree = source.isFree;
        result.renderLayersFirst = source.renderLayersFirst;
        result.allCutout = source.allCutout;
        result.disablePreviewRotation = source.disablePreviewRotation;
        result.guiNoLighting = source.guiNoLighting;
        result.mergeMultilineExpr = source.mergeMultilineExpr;
        result.guiForeground = source.guiForeground;
        result.guiBackground = source.guiBackground;
        result.extraAnimations = copyMap(source.extraAnimations);
        result.extraAnimationClassifies = copyList(source.extraAnimationClassifies, classify -> {
            var copy = new RawYsmModel.ExtraAnimationClassify();
            copy.id = classify.id;
            copy.extras = copyMap(classify.extras);
            return copy;
        });
        result.extraAnimationButtons = copyList(source.extraAnimationButtons, button -> {
            var copy = new RawYsmModel.ExtraAnimationButton();
            copy.id = button.id;
            copy.name = button.name;
            copy.description = button.description;
            copy.forms = copyList(button.forms, form -> {
                var formCopy = new RawYsmModel.ConfigForm();
                formCopy.type = form.type;
                formCopy.title = form.title;
                formCopy.description = form.description;
                formCopy.defaultValue = form.defaultValue;
                formCopy.step = form.step;
                formCopy.min = form.min;
                formCopy.max = form.max;
                formCopy.labels = copyMap(form.labels);
                return formCopy;
            });
            return copy;
        });
        return result;
    }

    private static RawYsmModel.RawImage copyImage(RawYsmModel.RawImage source) {
        if (source == null) return null;
        var result = new RawYsmModel.RawImage();
        result.name = source.name;
        result.data = source.data == null ? null : source.data.clone();
        result.width = source.width;
        result.height = source.height;
        result.format = source.format;
        result.unknownFlag = source.unknownFlag;
        return result;
    }

    private static <K, V> Map<K, V> copyMap(Map<K, V> source) {
        return source == null ? null : new LinkedHashMap<>(source);
    }

    private static <T> List<T> copyList(List<T> source, Function<T, T> copy) {
        if (source == null) return null;
        List<T> result = new ArrayList<>(source.size());
        for (T entry : source) result.add(entry == null ? null : copy.apply(entry));
        return result;
    }

    public ServerModelInfo restore() {
        if (metadata == null || properties == null || footer == null || properties.sha256 == null) {
            throw new IllegalArgumentException("Incomplete cached model metadata");
        }
        // Old local catalogs may still contain avatar/background pixels. Drop those on reuse.
        RawYsmModel raw = new RawYsmModel();
        raw.metadata = textMetadata(metadata);
        raw.properties = textProperties(properties);
        raw.footer = footer;
        if (translations != null) translations.forEach((locale, entries) ->
                raw.languageFiles.put(locale, new RawYsmModel.RawLanguageFile("", entries)));
        return YSMServerMapper.buildModelInfo(raw, new MainModelInfo(bones, cubes, faces));
    }
}
