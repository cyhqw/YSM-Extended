package com.elfmcys.yesstevemodel.model.cache;

import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.elfmcys.yesstevemodel.resource.YSMFolderDeserializer;
import org.jetbrains.annotations.Nullable;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Objects;

/** Single-use transfer from the source reader to its owning model request. */
public final class ParsedModelHandoff {
    private final long maxEstimatedBytes;
    private String requestedId;
    private Path cacheFile;
    private RawYsmModel model;

    public ParsedModelHandoff(long maxEstimatedBytes) { this.maxEstimatedBytes = maxEstimatedBytes; }

    public static ParsedModelHandoff forRequest(String id) {
        // The same worker already owns this raw model. Only the cross-request slot needs a retention cap.
        ParsedModelHandoff handoff = new ParsedModelHandoff(Long.MAX_VALUE);
        handoff.request(id);
        return handoff;
    }

    public synchronized void request(@Nullable String modelId) {
        if (Objects.equals(requestedId, modelId)) return;
        requestedId = modelId;
        cacheFile = null;
        model = null;
    }

    public synchronized void offer(String modelId, ModelCacheStore.Reference source, RawYsmModel raw, int serializedBytes) {
        if (!modelId.equals(requestedId)) return;
        cacheFile = source.file().toAbsolutePath().normalize();
        model = (long) serializedBytes * 4 <= maxEstimatedBytes && cacheEquivalent(raw) ? normalizedView(raw) : null;
    }

    public synchronized void offerSerialized(String id, ModelCacheStore.Reference source, RawYsmModel raw,
                                              byte[] bytes, int offset, int length) throws Exception {
        offer(id, source, raw, length);
        if (model != null || !id.equals(requestedId) || (long) length * 4 > maxEstimatedBytes) return;
        // A non-equivalent source must pass through the exact cache reader. Never wait for a second
        // allocation while retaining the serialized model. A cache read can resume after this scope.
        try (var lease = DecompressionBudget.shared().tryReserve(length)) {
            if (lease != null) model = CachedModelReader.read(bytes, offset, length, 32);
        }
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
            if (!entry.getKey().equals(YSMFolderDeserializer.getAnimKeyFromType(entry.getValue().animType))) return false;
        }
        for (var entry : raw.mainEntity.textures.entrySet()) {
            if (!entry.getKey().equals(entry.getValue().name)) return false;
        }
        if (!equivalentSubEntities(raw.projectiles) || !equivalentSubEntities(raw.vehicles)) return false;
        // The cache binds the first image for each name, with positional fallback for legacy avatars.
        if (!raw.metadata.extraAvatars.isEmpty()) return false;
        if (raw.metadata.authors.stream().noneMatch(author -> author.avatarImage != null)) return true;
        var names = new HashSet<String>();
        for (var author : raw.metadata.authors) {
            if (!names.add(author.name)) return false;
            if (author.avatarImage != null && !Objects.equals(author.name, author.avatarImage.name)) return false;
        }
        return true;
    }

    private static boolean equivalentSubEntities(java.util.List<RawYsmModel.RawSubEntity> entities) {
        for (var sub : entities) {
            // Serialization keeps the first texture and the reader keeps the last animation file.
            if (sub.textures.size() != 1 || sub.animationFiles.size() > 1) return false;
        }
        return true;
    }

    private static void normalizeTimes(RawYsmModel.RawAnimationFile file) {
        for (var animation : file.animations.values()) {
            animation.length = cachedTime(animation.length);
            for (var bone : animation.boneAnimations) {
                normalizeFrames(bone.rotation);
                normalizeFrames(bone.position);
                normalizeFrames(bone.scale);
            }
            for (var event : animation.timelineEvents) event.timestamp = cachedTime(event.timestamp);
            for (var event : animation.soundEffects) event.timestamp = cachedTime(event.timestamp);
        }
    }

    private static void normalizeFrames(java.util.List<RawYsmModel.RawKeyframe> frames) {
        for (var frame : frames) frame.timestamp = cachedTime(frame.timestamp);
    }

    private static float cachedTime(float seconds) {
        return seconds * 20.0f / 20.0f;
    }

    private static RawYsmModel normalizedView(RawYsmModel raw) {
        RawYsmModel view = new RawYsmModel();
        view.modelId = raw.modelId;
        view.formatVersion = 32;
        view.metadata = raw.metadata;
        view.properties = normalizedProperties(raw.properties);
        view.mainEntity = raw.mainEntity;
        view.vehicles = raw.vehicles;
        view.projectiles = raw.projectiles;
        // Serialization is complete. The handoff owns the tracks and may normalize them in place.
        view.mainEntity.animationFiles.values().forEach(ParsedModelHandoff::normalizeTimes);
        for (var sub : view.vehicles) sub.animationFiles.values().forEach(ParsedModelHandoff::normalizeTimes);
        for (var sub : view.projectiles) sub.animationFiles.values().forEach(ParsedModelHandoff::normalizeTimes);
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
