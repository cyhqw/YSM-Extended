package com.elfmcys.yesstevemodel.model.cache;

import com.elfmcys.yesstevemodel.model.format.ServerModelInfo;
import com.elfmcys.yesstevemodel.resource.YSMServerMapper;
import com.elfmcys.yesstevemodel.resource.models.MainModelInfo;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;

import java.util.LinkedHashMap;
import java.util.Map;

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
        result.links.putAll(source.links);
        for (var author : source.authors) {
            var copy = new RawYsmModel.RawMetadata.Author();
            copy.name = author.name;
            copy.role = author.role;
            copy.comment = author.comment;
            copy.avatar = author.avatar;
            copy.contacts.putAll(author.contacts);
            result.authors.add(copy);
        }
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
        result.extraAnimations.putAll(source.extraAnimations);
        result.extraAnimationClassifies.addAll(source.extraAnimationClassifies);
        result.extraAnimationButtons.addAll(source.extraAnimationButtons);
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
