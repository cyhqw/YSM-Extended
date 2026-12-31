package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.client.upload.UploadManager;
import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.resource.models.ModelPackData;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.Animation;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.AnimationController;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.elfmcys.yesstevemodel.resource.ModelAnimationConverter;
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
    private volatile Map<String, ModelAssembly> models = Object2ReferenceMaps.emptyMap();
    private volatile Map<String, ModelPackData> packs = new Object2ReferenceOpenHashMap<>();
    private final LinkedHashMap<String, String> access = new LinkedHashMap<>(64, 0.75f, true);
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

        void install(String id, ModelAssembly assembly, @Nullable String revision) {
            ModelAssembly replaced = next.put(id, assembly);
            if (replaced != null && replaced != assembly) release.accept(replaced);
            synchronized (access) {
                if (revision != null) access.put(id, revision);
                else access.remove(id);
            }
        }

        void finish(Set<String> inUse, Set<String> requested) {
            trim(next, inUse, requested);
        }
    }

    void touch(String id) {
        synchronized (access) { access.get(id); }
    }

    ModelAssembly takeRetained(String id, String revision) { return retained.take(id, revision); }
    void clearRetained() { retained.clear(); }
    void retainIds(Set<String> ids) { retained.retainIds(ids); }
    void release(ModelAssembly assembly) { release.accept(assembly); }
    void releaseOnClient(ModelAssembly assembly) { clientExecutor.execute(() -> release.accept(assembly)); }

    void remove(String id) {
        Map<String, ModelAssembly> next = new Object2ReferenceOpenHashMap<>(models);
        ModelAssembly removed = next.remove(id);
        synchronized (access) { access.remove(id); }
        models = next;
        if (removed != null) release.accept(removed);
    }

    void removeDisabled(Set<String> ids) {
        ids.forEach(retained::discard);
        Map<String, ModelAssembly> previous = models;
        if (previous.keySet().stream().noneMatch(ids::contains)) return;
        Map<String, ModelAssembly> next = new Object2ReferenceOpenHashMap<>(previous);
        next.keySet().removeIf(ids::contains);
        synchronized (access) { access.keySet().removeIf(ids::contains); }
        models = next;
        previous.forEach((id, assembly) -> {
            if (ids.contains(id)) release.accept(assembly);
        });
    }

    private void trim(Map<String, ModelAssembly> next, Set<String> inUse, Set<String> requested) {
        List<ModelAssembly> removed = new ArrayList<>();
        synchronized (access) {
            Iterator<String> iterator = access.keySet().iterator();
            while (access.size() > maxLoaded && iterator.hasNext()) {
                String id = iterator.next();
                ModelAssembly assembly = next.get(id);
                if (assembly == null) {
                    iterator.remove();
                    continue;
                }
                if (inUse.contains(id) || requested.contains(id)) continue;
                next.remove(id);
                iterator.remove();
                removed.add(assembly);
            }
        }
        models = next;
        removed.forEach(release);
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
                    if (ClientModelBlacklist.isDisabled(id)) continue;
                    ModelAssembly assembly = oldModels.get(id);
                    String revision = access.get(id);
                    if (assembly != null) {
                        transferred.add(assembly);
                        var admission = retained.put(id, revision, assembly, assembly.getEstimatedRetainedBytes());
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

    /** Use the assembled resources and authored clips, before the default model supplies fallback animations. */
    static long estimateRetainedBytes(ModelAssembly assembly, ClientModelInfo parsed) {
        var player = assembly.getAnimationBundle();
        long bytes = 8L * 1024 * 1024 + geometryBytes(player.getMainModel());
        if (player.getArmModel() != player.getMainModel()) bytes += geometryBytes(player.getArmModel());
        for (var file : parsed.getMainModelData().getAnimations().values()) {
            bytes += animationBytes(file.getAnimations().values());
        }
        bytes += controllerBytes(player.getAnimationEntries().values());
        // Several entity type IDs can refer to the same bundle.
        for (var projectile : new HashSet<>(assembly.getProjectileModels().values())) {
            bytes += geometryBytes(projectile.getModel()) + animationBytes(projectile.getAnimations().values())
                    + controllerBytes(projectile.getAnimationControllers().values());
        }
        for (var vehicle : new HashSet<>(assembly.getVehicleModels().values())) {
            bytes += geometryBytes(vehicle.getModel()) + animationBytes(vehicle.getAnimations().values())
                    + controllerBytes(vehicle.getAnimationControllers().values());
        }
        for (var track : assembly.getExpressionCache().getSoundEffects().values()) bytes += track.encodedBytes();
        // The factory already deduplicates skins, attachments, PBR maps, avatars and GUI images by identity.
        for (var texture : assembly.getTextures()) {
            if (texture instanceof OuterFileTexture outer) bytes += outer.estimatedRetainedBytes();
        }
        return bytes;
    }

    private static long geometryBytes(GeoModel model) {
        return model.bones.size() * 256L + model.bakedGeometryBytes();
    }

    private static long animationBytes(Collection<Animation> animations) {
        long bytes = 0;
        for (var clip : animations) {
            bytes += 128L * (1L + clip.boneAnimations.size()) + 256L * ModelAnimationConverter.keyframeCount(clip);
            bytes += 64L * ((long) clip.soundKeyFrames.size() + clip.customInstructionKeyframes.size());
        }
        return bytes;
    }

    private static long controllerBytes(Collection<AnimationController> controllers) {
        long bytes = 0;
        for (var controller : controllers) {
            for (var state : controller.getStates().values()) {
                bytes += 256L + 64L * ((long) state.getAnimations().size() + state.getTransitions().size()
                        + state.getPreExpressions().size() + state.getPostExpressions().size() + state.getSoundEffects().size());
            }
        }
        return bytes;
    }
}
