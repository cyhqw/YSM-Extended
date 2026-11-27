package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.client.upload.UploadManager;
import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.resource.models.ModelPackData;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.elfmcys.yesstevemodel.util.FileTypeUtil;
import it.unimi.dsi.fastutil.objects.Object2ReferenceMaps;
import it.unimi.dsi.fastutil.objects.Object2ReferenceOpenHashMap;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AbstractTexture;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** Owns installed and retained resources; the manager decides which session may install them. */
@Environment(EnvType.CLIENT)
final class ClientModelResidency {
    record Revision(String value, boolean alwaysLazy) {}

    private volatile Map<String, ModelAssembly> models = Object2ReferenceMaps.emptyMap();
    private volatile Map<String, ModelPackData> packs = new Object2ReferenceOpenHashMap<>();
    private final LinkedHashMap<String, Revision> access = new LinkedHashMap<>(64, 0.75f, true);
    private final RetainedModelCache retained;
    private final int maxLoaded;
    private final Consumer<ModelAssembly> release;
    private final Executor clientExecutor;

    ClientModelResidency() {
        this(64, ClientModelResidency::retainedBudgetBytes, ClientModelResidency::minimumRebuildNanos,
                ClientModelResidency::releaseTextures, task -> Minecraft.getInstance().execute(task));
    }

    ClientModelResidency(int maxLoaded, long retainedBytes, long minimumRebuildNanos,
                         Consumer<ModelAssembly> release, Executor clientExecutor) {
        this(maxLoaded, () -> retainedBytes, () -> minimumRebuildNanos, release, clientExecutor);
    }

    private ClientModelResidency(int maxLoaded, LongSupplier retainedBytes, LongSupplier minimumRebuildNanos,
                         Consumer<ModelAssembly> release, Executor clientExecutor) {
        this.maxLoaded = maxLoaded;
        this.release = release;
        this.clientExecutor = clientExecutor;
        this.retained = new RetainedModelCache(retainedBytes, minimumRebuildNanos, release);
    }

    static long retainedBudgetBytes() {
        long requested = (GeneralConfig.RETAINED_MODEL_BUDGET_MIB == null ? 512L : GeneralConfig.RETAINED_MODEL_BUDGET_MIB.get()) * 1024 * 1024;
        return Math.min(requested, Runtime.getRuntime().maxMemory() / 4);
    }

    private static long minimumRebuildNanos() {
        return (GeneralConfig.RETAINED_MODEL_MIN_LOAD_MILLIS == null ? 100L : GeneralConfig.RETAINED_MODEL_MIN_LOAD_MILLIS.get()) * 1_000_000;
    }

    Map<String, ModelAssembly> models() { return models; }
    Map<String, ModelPackData> packs() { return packs; }
    ModelAssembly get(String id) { return models.get(id); }

    Installation beginInstallation() { return new Installation(); }

    final class Installation {
        private final Map<String, ModelAssembly> next = new Object2ReferenceOpenHashMap<>(models);

        void install(String id, ModelAssembly assembly, @Nullable Revision revision) {
            ModelAssembly replaced = next.put(id, assembly);
            if (replaced != null && replaced != assembly) release.accept(replaced);
            synchronized (access) {
                if (revision != null) access.put(id, revision);
                else access.remove(id);
            }
        }

        Set<String> finish(boolean localLazyLoading, Set<String> inUse, Set<String> requested) {
            return trim(next, localLazyLoading, inUse, requested);
        }
    }

    void touch(String id) {
        synchronized (access) { access.get(id); }
    }

    ModelAssembly takeRetained(String id, String revision) { return retained.take(id, revision); }
    void clearRetained() { retained.clear(); }
    void retainIds(Set<String> ids) { retained.retainIds(ids); }
    void release(ModelAssembly assembly) { release.accept(assembly); }

    void remove(String id) {
        Map<String, ModelAssembly> next = new Object2ReferenceOpenHashMap<>(models);
        ModelAssembly removed = next.remove(id);
        synchronized (access) { access.remove(id); }
        models = next;
        if (removed != null) release.accept(removed);
    }

    Set<String> trim(boolean localLazyLoading, Set<String> inUse, Set<String> requested) {
        return trim(new Object2ReferenceOpenHashMap<>(models), localLazyLoading, inUse, requested);
    }

    private Set<String> trim(Map<String, ModelAssembly> next, boolean localLazyLoading,
                             Set<String> inUse, Set<String> requested) {
        Set<String> removedIds = new LinkedHashSet<>();
        List<ModelAssembly> removed = new ArrayList<>();
        synchronized (access) {
            Iterator<Map.Entry<String, Revision>> iterator = access.entrySet().iterator();
            while (access.size() > maxLoaded && iterator.hasNext()) {
                Map.Entry<String, Revision> entry = iterator.next();
                String id = entry.getKey();
                ModelAssembly assembly = next.get(id);
                if (assembly == null || requested.contains(id)) {
                    iterator.remove();
                    continue;
                }
                if (!entry.getValue().alwaysLazy() && !localLazyLoading) continue;
                if (inUse.contains(id)) continue;
                next.remove(id);
                removedIds.add(id);
                iterator.remove();
                removed.add(assembly);
            }
        }
        models = next;
        removed.forEach(release);
        return removedIds;
    }

    void reset(boolean retainResources, @Nullable String preferred, @Nullable ModelAssembly fallback) {
        if (!retainResources) retained.clear();
        retained.prefer(preferred);
        Map<String, ModelAssembly> oldModels = models;
        Set<ModelAssembly> transferred = Collections.newSetFromMap(new IdentityHashMap<>());
        synchronized (access) {
            if (retainResources) {
                List<String> order = new ArrayList<>(access.keySet());
                // Offer the equipped model last, after preview admission has completed.
                if (order.remove(preferred)) order.add(preferred);
                for (String id : order) {
                    ModelAssembly assembly = oldModels.get(id);
                    Revision revision = access.get(id);
                    if (assembly != null) {
                        transferred.add(assembly);
                        var admission = retained.put(id, revision.value(), assembly, assembly.getEstimatedRetainedBytes());
                        YesSteveModel.LOGGER.info("[YSM Retention] {}: decision={}, rebuild={}ms, estimated={}MiB, budget={}MiB",
                                id, admission, assembly.getRebuildNanos() / 1_000_000,
                                assembly.getEstimatedRetainedBytes() / (1024 * 1024), retained.budgetBytes() / (1024 * 1024));
                    }
                }
            }
            access.clear();
        }

        Map<String, ModelAssembly> defaults = new Object2ReferenceOpenHashMap<>();
        ModelAssembly defaultModel = oldModels.get("default");
        if (defaultModel == null) defaultModel = fallback;
        if (defaultModel != null) defaults.put("default", defaultModel);
        models = defaults;
        List<ModelAssembly> discarded = new ArrayList<>();
        oldModels.forEach((id, assembly) -> {
            if (!"default".equals(id) && !transferred.contains(assembly)) discarded.add(assembly);
        });
        if (!discarded.isEmpty()) clientExecutor.execute(() -> discarded.forEach(release));

        for (ModelPackData pack : packs.values()) {
            if (pack.getTexture() != null) {
                var location = FileTypeUtil.getPackIconLocation(pack.getPath());
                clientExecutor.execute(() -> UploadManager.releaseNamedTexture(location));
            }
        }
        packs = new Object2ReferenceOpenHashMap<>();
    }

    static Map<String, ModelPackData> preparePacks(ModelPackData[] incoming) {
        Map<String, ModelPackData> prepared = new Object2ReferenceOpenHashMap<>();
        for (ModelPackData pack : incoming) {
            if (StringUtils.isBlank(pack.getName())) {
                pack = new ModelPackData(pack.getPath(), FileTypeUtil.getFinalPathSegment(pack.getPath()),
                        pack.getDescription(), pack.getTexture(), pack.getTranslations());
            }
            prepared.put(pack.getPath(), pack);
            if (pack.getTexture() != null) pack.getTexture().prepareAsync();
        }
        return prepared;
    }

    static void discardPreparedPacks(Map<String, ModelPackData> prepared) {
        prepared.values().forEach(pack -> {
            if (pack.getTexture() != null) pack.getTexture().discardPreparedImage();
        });
    }

    void installPacks(Map<String, ModelPackData> prepared) {
        for (ModelPackData previous : packs.values()) {
            ModelPackData replacement = prepared.get(previous.getPath());
            if (previous.getTexture() != null && (replacement == null || replacement.getTexture() == null)) {
                UploadManager.releaseNamedTexture(FileTypeUtil.getPackIconLocation(previous.getPath()));
            }
        }
        packs = prepared;
        for (ModelPackData pack : prepared.values()) {
            if (pack.getTexture() != null) {
                UploadManager.enqueueNamedTexture(FileTypeUtil.getPackIconLocation(pack.getPath()), pack.getTexture());
            }
        }
    }

    static void prepareBaseTexture(ModelAssembly assembly, @Nullable String preferredTexture) {
        if (texture(assembly, preferredTexture) instanceof OuterFileTexture outer) outer.prepareAsync();
    }

    static void prioritize(ModelAssembly assembly, @Nullable String preferredTexture, int priority) {
        UploadManager.prioritize(texture(assembly, preferredTexture), priority);
    }

    private static AbstractTexture texture(ModelAssembly assembly, @Nullable String preferredTexture) {
        var bundle = assembly.getAnimationBundle();
        return preferredTexture != null && bundle.getTextures().containsKey(preferredTexture)
                ? bundle.getTextures().get(preferredTexture) : bundle.getDefaultTexture();
    }

    private static void releaseTextures(ModelAssembly assembly) {
        for (AbstractTexture texture : assembly.getTextures()) {
            if (texture instanceof OuterFileTexture outer) outer.discardPreparedImage();
            UploadManager.removeTexture(texture);
        }
    }

    static long estimateRetainedBytes(RawYsmModel raw, int payloadBytes) {
        long bytes = Math.max(8L * 1024 * 1024, (long) payloadBytes * 8);
        if (payloadBytes == 0) {
            bytes += estimateGeometryBytes(raw.mainEntity.mainModel) + estimateGeometryBytes(raw.mainEntity.armModel);
            bytes += estimateAnimationBytes(raw.mainEntity.animationFiles.values());
            for (var sub : raw.projectiles) bytes += estimateGeometryBytes(sub.model) + estimateAnimationBytes(sub.animationFiles.values());
            for (var sub : raw.vehicles) bytes += estimateGeometryBytes(sub.model) + estimateAnimationBytes(sub.animationFiles.values());
            for (var sound : raw.soundFiles.values()) bytes += sound.data.length * 2L;
        }
        bytes += estimateTextureBytes(raw.mainEntity.textures.values());
        for (var sub : raw.projectiles) bytes += estimateTextureBytes(sub.textures.values());
        for (var sub : raw.vehicles) bytes += estimateTextureBytes(sub.textures.values());
        return bytes;
    }

    private static long estimateGeometryBytes(@Nullable RawYsmModel.RawGeometry geometry) {
        if (geometry == null) return 0;
        long bytes = geometry.bones.size() * 256L;
        for (var bone : geometry.bones) {
            bytes += bone.cubes.size() * 64L;
            for (var cube : bone.cubes) bytes += cube.faceCount() * 356L;
        }
        return bytes;
    }

    private static long estimateAnimationBytes(Collection<RawYsmModel.RawAnimationFile> files) {
        long bytes = 0;
        for (var file : files) {
            for (var animation : file.animations.values()) {
                bytes += animation.boneAnimations.size() * 128L;
                var prepared = file.rawFramesPending && file.preprocessed != null
                        ? file.preprocessed.tracks.get(animation.name) : null;
                if (prepared != null) {
                    // The compact loading transfer has bone names and final intervals,
                    // but deliberately leaves the source keyframe lists unmaterialized.
                    for (var channels : prepared.bones()) {
                        for (var channel : channels) bytes += 256L * channel.size();
                    }
                } else {
                    for (var bone : animation.boneAnimations) {
                        bytes += 256L * ((long) bone.rotation.size() + bone.position.size() + bone.scale.size());
                    }
                }
            }
        }
        return bytes;
    }

    private static long estimateTextureBytes(Collection<RawYsmModel.RawTexture> textures) {
        long bytes = 0;
        for (var texture : textures) {
            bytes += 8L * Math.max(0, texture.width) * Math.max(0, texture.height);
            for (var sub : texture.subTextures) bytes += 8L * Math.max(0, sub.width) * Math.max(0, sub.height);
        }
        return bytes;
    }
}
