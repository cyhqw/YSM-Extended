package com.elfmcys.yesstevemodel.model.cache;

import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.elfmcys.yesstevemodel.resource.YSMFolderDeserializer;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;

/** One requested model may bypass the cold serialize/read/deserialize round trip. */
public final class ParsedModelHandoff {
    private final long maxEstimatedBytes;
    private String requestedId;
    private Path cacheFile;
    private RawYsmModel model;

    public ParsedModelHandoff(long maxEstimatedBytes) { this.maxEstimatedBytes = maxEstimatedBytes; }

    public synchronized void request(@Nullable String modelId) {
        if (java.util.Objects.equals(requestedId, modelId)) return;
        requestedId = modelId;
        cacheFile = null;
        model = null;
    }

    public synchronized void offer(String modelId, ModelCacheStore.Reference source, RawYsmModel raw, int serializedBytes) {
        if (!modelId.equals(requestedId)) return;
        cacheFile = source.file().toAbsolutePath().normalize();
        if (raw.preprocessed != null) {
            // Native outputs and their budget stay in the originating worker's handoff.
            model = null;
            return;
        }
        model = (long) serializedBytes * 4 <= maxEstimatedBytes && cacheEquivalent(raw) ? normalizedView(raw) : null;
    }

    @Nullable
    public synchronized RawYsmModel take(String modelId, ModelCacheStore.Reference source) {
        if (!modelId.equals(requestedId)) return null;
        RawYsmModel result = !source.legacy() && source.file().toAbsolutePath().normalize().equals(cacheFile) ? model : null;
        clear();
        return result;
    }

    public synchronized void clear() {
        requestedId = null;
        cacheFile = null;
        model = null;
    }

    private static boolean cacheEquivalent(RawYsmModel raw) {
        if (raw.mainEntity.mainModel != null && (raw.mainEntity.mainModel.modelType != 1
                || raw.mainEntity.mainModel.visibleBoundsOffset == null)) return false;
        if (raw.mainEntity.armModel != null && (raw.mainEntity.armModel.modelType != 2
                || raw.mainEntity.armModel.visibleBoundsOffset == null)) return false;
        for (var entry : raw.mainEntity.animationFiles.entrySet()) {
            if (!entry.getKey().equals(YSMFolderDeserializer.getAnimKeyFromType(entry.getValue().animType))
                    || !stableAnimationTimes(entry.getValue())) return false;
        }
        for (var entry : raw.mainEntity.textures.entrySet()) {
            if (!entry.getKey().equals(entry.getValue().name)) return false;
        }
        if (!equivalentSubEntities(raw.projectiles) || !equivalentSubEntities(raw.vehicles)) return false;
        // The wire format packs present avatars, then assigns them to authors in sequence.
        boolean missingAvatar = false;
        for (var author : raw.metadata.authors) {
            if (author.avatarImage == null) missingAvatar = true;
            else if (missingAvatar) return false;
        }
        if (missingAvatar && !raw.metadata.extraAvatars.isEmpty()) return false;
        return true;
    }

    private static boolean equivalentSubEntities(java.util.List<RawYsmModel.RawSubEntity> entities) {
        for (var sub : entities) {
            // Serialization keeps the first texture and the reader keeps the last animation file.
            if (sub.textures.size() != 1 || sub.animationFiles.size() > 1) return false;
            for (var animation : sub.animationFiles.values()) if (!stableAnimationTimes(animation)) return false;
        }
        return true;
    }

    private static boolean stableAnimationTimes(RawYsmModel.RawAnimationFile file) {
        for (var animation : file.animations.values()) {
            if (!stableTime(animation.length)) return false;
            for (var bone : animation.boneAnimations) {
                if (!stableFrames(bone.rotation) || !stableFrames(bone.position) || !stableFrames(bone.scale)) return false;
            }
            for (var event : animation.timelineEvents) if (!stableTime(event.timestamp)) return false;
            for (var event : animation.soundEffects) if (!stableTime(event.timestamp)) return false;
        }
        return true;
    }

    private static boolean stableFrames(java.util.List<RawYsmModel.RawKeyframe> frames) {
        for (var frame : frames) if (!stableTime(frame.timestamp)) return false;
        return true;
    }

    private static boolean stableTime(float seconds) {
        return Float.floatToIntBits(seconds) == Float.floatToIntBits(seconds * 20.0f / 20.0f);
    }

    private static RawYsmModel normalizedView(RawYsmModel raw) {
        RawYsmModel view = new RawYsmModel();
        view.modelId = raw.modelId;
        view.javaCpuOnly = raw.javaCpuOnly;
        view.formatVersion = 32;
        view.metadata = raw.metadata;
        view.properties = normalizedProperties(raw.properties);
        view.mainEntity = raw.mainEntity;
        view.vehicles = raw.vehicles;
        view.projectiles = raw.projectiles;
        view.soundFiles = raw.soundFiles;
        view.functionFiles = raw.functionFiles;
        view.languageFiles = raw.languageFiles;
        var footer = raw.footer;
        view.footer.unkInt1 = 0;
        if (footer != null && footer.version != 65535) {
            view.footer.version = footer.version == 0 ? 65535 : footer.version;
            view.footer.unkInt1 = footer.unkInt1;
            view.footer.time = footer.time;
            if (footer.unkInt1 != 0) {
                view.footer.rand = footer.rand == null ? "" : footer.rand;
                view.footer.extra = footer.extra == null ? "" : footer.extra;
                view.footer.unkInt2 = footer.unkInt2;
            }
        }
        return view;
    }

    private static RawYsmModel.RawProperties normalizedProperties(RawYsmModel.RawProperties source) {
        if (source.extraAnimationButtons.stream().noneMatch(button -> button.description != null)) return source;
        var copy = new RawYsmModel.RawProperties();
        copy.sha256 = source.sha256;
        copy.widthScale = source.widthScale;
        copy.heightScale = source.heightScale;
        copy.defaultTexture = source.defaultTexture;
        copy.previewAnimation = source.previewAnimation;
        copy.isFree = source.isFree;
        copy.renderLayersFirst = source.renderLayersFirst;
        copy.allCutout = source.allCutout;
        copy.disablePreviewRotation = source.disablePreviewRotation;
        copy.guiNoLighting = source.guiNoLighting;
        copy.mergeMultilineExpr = source.mergeMultilineExpr;
        copy.guiForeground = source.guiForeground;
        copy.guiBackground = source.guiBackground;
        copy.backgroundImages = source.backgroundImages;
        copy.extraAnimations = source.extraAnimations;
        copy.extraAnimationClassifies = source.extraAnimationClassifies;
        for (var button : source.extraAnimationButtons) {
            var normalized = new RawYsmModel.ExtraAnimationButton();
            normalized.id = button.id;
            normalized.name = button.name;
            normalized.forms = button.forms;
            copy.extraAnimationButtons.add(normalized);
        }
        return copy;
    }
}
