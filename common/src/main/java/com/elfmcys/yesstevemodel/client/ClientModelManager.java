package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.gui.IGuiWidget;
import com.elfmcys.yesstevemodel.client.gui.metadata.ModelDisplayAssets;
import com.elfmcys.yesstevemodel.client.model.*;
import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.client.upload.IResourceLocatable;
import com.elfmcys.yesstevemodel.client.upload.UploadManager;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.model.LocalModelRepository;
import com.elfmcys.yesstevemodel.model.*;
import com.elfmcys.yesstevemodel.model.LocalModelRepository.CachedModelSource;
import com.elfmcys.yesstevemodel.model.cache.ModelCacheStore;
import com.elfmcys.yesstevemodel.model.cache.CachedModelReader;
import com.elfmcys.yesstevemodel.model.ModelLoadResult;
import com.elfmcys.yesstevemodel.model.format.ServerModelData;
import com.elfmcys.yesstevemodel.model.format.ServerModelInfo;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.resource.YSMClientMapper;
import com.elfmcys.yesstevemodel.resource.YSMFolderDeserializer;
import com.elfmcys.yesstevemodel.resource.models.ModelPackData;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.elfmcys.yesstevemodel.util.FileTypeUtil;
import com.elfmcys.yesstevemodel.util.YSMThreadPool;
import com.elfmcys.yesstevemodel.util.data.OrderedStringMap;
import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.objects.Object2ReferenceMaps;
import it.unimi.dsi.fastutil.objects.Object2ReferenceOpenHashMap;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.tuple.Pair;
import org.apache.logging.log4j.message.StringFormattedMessage;
import org.jetbrains.annotations.Nullable;
import com.elfmcys.yesstevemodel.security.YsmCrypt;
import com.elfmcys.yesstevemodel.security.YsmCrypt.CachePayload;

import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.BiConsumer;

@Environment(EnvType.CLIENT)
public class ClientModelManager {

    private static final int MODEL_PARSE_WORKERS = modelParseParallelism();
    private static final PriorityModelLoader modelLoader = new PriorityModelLoader(MODEL_PARSE_WORKERS);
    private static volatile Map<String, ModelCatalogEntry> catalogEntries = Map.of();
    private static final Map<String, ModelRequest> requests = new ConcurrentHashMap<>();
    private static final Map<Object, Set<String>> previewOwners = new IdentityHashMap<>();
    private static final Map<String, Long> usedModels = new HashMap<>();
    private static volatile String confirmedModelId;
    private static volatile String confirmedTexture;
    private static String switchingModelId;
    private static String switchingTexture;

    private static final class ModelRequest {
        final String id;
        final LazyModelSource source;
        final int generation = modelLoadGeneration.get();
        final long session = currentSession();
        final long started = System.nanoTime();
        volatile ModelLoadPriority priority;
        volatile PriorityModelLoader.Job job;
        volatile CachedModelSource resolved;
        ModelRequest(String id, LazyModelSource source, ModelLoadPriority priority) {
            this.id = id; this.source = source; this.priority = priority;
        }
        boolean validSource() {
            return generation == modelLoadGeneration.get() && session == currentSession() && lazyModelSources.get(id) == source;
        }
        boolean current() { return validSource() && requests.get(id) == this; }
    }
    private static final AtomicInteger modelLoadGeneration = new AtomicInteger();
    private static final AtomicLong clientSession = new AtomicLong();
    private static final AtomicReference<CatalogLoad> activeCatalogLoad = new AtomicReference<>();
    private static final AtomicBoolean catalogPrewarmStarted = new AtomicBoolean();
    private static boolean parsedModelRequested;
    private static final ExecutorService catalogExecutor = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "YSM-Local-Catalog");
        thread.setDaemon(true);
        return thread;
    });


    private static volatile ModelAssembly localModelContext;
    private static final Object defaultModelLock = new Object();
    private static volatile CompletableFuture<ModelAssembly> defaultModelPreparation;
    private static IResourceLocatable defaultTexture;

    private static volatile Map<String, ModelAssembly> modelAssemblyMap = Object2ReferenceMaps.emptyMap();
    private static volatile Map<String, ModelPackData> modelPackMap = new Object2ReferenceOpenHashMap<>();
    private static final int MAX_LOADED_LOCAL_MODELS = 64;
    private static final Map<String, LazyModelSource> lazyModelSources = new ConcurrentHashMap<>();
    private static final Map<String, String> validatedRevisions = new HashMap<>();
    private static final Set<String> localOnlyModelIds = ConcurrentHashMap.newKeySet();
    private static final Map<String, String> failedLazyModels = new ConcurrentHashMap<>();
    private static final LinkedHashMap<String, Boolean> loadedLocalModelAccess = new LinkedHashMap<>(64, 0.75f, true);
    private static final Object loadedLocalModelAccessLock = new Object();
    private static Boolean lastLazyModelLoading;
    private static final RetainedModelCache retainedModels = new RetainedModelCache(3,
            Math.min(256L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 16), ClientModelManager::releaseModelAssembly);
    private static long selectedModelStarted;
    private static String selectedModelAwaitingReady;

    private static final ConcurrentLinkedQueue<PendingModel> pendingModelQueue = new ConcurrentLinkedQueue<>();
    record PendingModel(ModelAssembly assembly, String modelId, int generation, @Nullable LazyModelSource source,
                        @Nullable ModelRequest request) {
        PendingModel(ModelAssembly assembly, String modelId, int generation) { this(assembly, modelId, generation, null, null); }
        PendingModel(ModelAssembly assembly, String modelId, int generation, LazyModelSource source) { this(assembly, modelId, generation, source, null); }
    }
    record CatalogLoad(long session, long started, @Nullable Consumer<LocalReloadResult> completion) {}
    private static final WeakHashMap<IGuiWidget, Object> guiWidgets = new WeakHashMap<>();
    private static final SyncStatus syncState = new SyncStatus();
    private static boolean isOysmServer = false;
    private static boolean allowUpload = false;

    public enum SyncState {
        WAITING, LOADING, IDLE, PREPARING, SYNCING
    }

    private static int modelParseParallelism() {
        Runtime runtime = Runtime.getRuntime();
        long available = runtime.maxMemory() - runtime.totalMemory() + runtime.freeMemory();
        return Math.max(1, Math.min(Math.min(4, runtime.availableProcessors()), (int) (available / (768L * 1024 * 1024))));
    }

    /** Starts CPU preparation before the client is ready to allocate GPU resources. */
    public static void prewarmDefaultModel() {
        defaultPreparation();
    }

    public static void loadDefaultModelAsync() {
        defaultPreparation().thenRun(() -> Minecraft.getInstance().execute(ClientModelManager::runPendingModelCallback));
    }

    private static CompletableFuture<ModelAssembly> defaultPreparation() {
        synchronized (defaultModelLock) {
            if (defaultModelPreparation == null) {
                CompletableFuture<ModelAssembly> preparation = new CompletableFuture<>();
                defaultModelPreparation = preparation;
                // The shared default survives world generations and must not be discarded with queued custom models.
                YSMThreadPool.submit(() -> {
                    try {
                        preparation.complete(prepareDefaultModel());
                    } catch (Throwable error) {
                        preparation.completeExceptionally(error);
                        YesSteveModel.LOGGER.error("[YSM] Failed to prepare builtin default model", error);
                    }
                });
            }
            return defaultModelPreparation;
        }
    }

    private static ModelAssembly prepareDefaultModel() throws Exception {
        long started = System.nanoTime();
        Path defaultPath = com.elfmcys.yesstevemodel.model.cache.BuiltinModelSource.resourceRoot().resolve("default");
        try (YSMFolderDeserializer deserializer = new YSMFolderDeserializer(defaultPath)) {
            RawYsmModel raw = deserializer.deserialize();
            ClientModelInfo parsed = YSMClientMapper.buildParsedBundle(raw, "default", raw.properties.sha256);
            long assembling = System.nanoTime();
            ModelAssembly assembly;
            try {
                assembly = ModelAssemblyFactory.buildAssembly(parsed, true, false);
            } catch (Exception | Error error) {
                parsed.discardPreparedImages();
                throw error;
            }
            assembly.setEstimatedRetainedBytes(estimateRetainedBytes(raw, 0));
            prepareBaseTexture(assembly, "default");
            YesSteveModel.LOGGER.info("[YSM Load] default: prepare={}ms, assembly={}ms", elapsedMillis(started), elapsedMillis(assembling));
            return assembly;
        }
    }

    /** Only callers that cannot proceed without the fallback wait for its shared preparation. */
    public static void loadDefaultModel() {
        if (localModelContext != null) return;
        try {
            installDefaultModel(defaultPreparation().join());
        } catch (CompletionException error) {
            // The preparation task has already logged the failure; callers retain their existing fallback behavior.
        }
    }

    private static void installDefaultModel(ModelAssembly assembly) {
        if (localModelContext != null) return;
        localModelContext = assembly;
        putCatalogEntry(new ModelCatalogEntry("default", new ModelCatalogEntry.BuiltinSource("default"),
                assembly.getModelData(), false, ModelCatalogEntry.State.READY));
        pendingModelQueue.add(new PendingModel(assembly, "default", modelLoadGeneration.get()));
        Minecraft.getInstance().execute(() -> {
            defaultTexture = UploadManager.getOrCreateLocatable(assembly.getAnimationBundle().getDefaultTexture(), true);
        });
    }

    private static void installDiscoveredEntry(ModelCatalogEntry entry) {
        if ("default".equals(entry.id())) return;
        LazyModelSource old = lazyModelSources.get(entry.id());
        if (old != null && Objects.equals(old.local(), entry.source())) return;
        cancelRequest(entry.id());
        var local = (LocalModelRepository.DiscoveredSource) entry.source();
        LazyModelSource source = new LazyModelSource(null, entry.metadata(), false, false,
                local.file() + ":" + local.archiveEntry() + ":" + local.generation(), local);
        lazyModelSources.put(entry.id(), source);
        localOnlyModelIds.add(entry.id());
        putCatalogEntry(entry);
    }

    private static void putCatalogEntry(ModelCatalogEntry entry) {
        Map<String, ModelCatalogEntry> next = new LinkedHashMap<>(catalogEntries);
        next.put(entry.id(), entry);
        catalogEntries = Collections.unmodifiableMap(next);
    }

    private static void setCatalogState(String id, ModelCatalogEntry.State state) {
        ModelCatalogEntry entry = catalogEntries.get(id);
        if (entry != null) putCatalogEntry(entry.withState(state));
    }

    public record LocalReloadResult(boolean success, int modelCount, long elapsedMillis, @Nullable Component error) {}

    /** Disk work only; never installs world state or touches OpenGL from the catalog worker. */
    public static void prewarmLocalCatalog() {
        if (!catalogPrewarmStarted.compareAndSet(false, true)) return;
        executeCatalogTask(() -> {
            long started = System.nanoTime();
            try {
                LocalModelRepository.reloadPacks();
                LocalModelRepository.discoverModels(false, null, entry -> {});
            } catch (Exception e) {
                YesSteveModel.LOGGER.warn("[YSM Load] Catalog prewarm failed; will retry on world entry.", e);
            } finally {
                YesSteveModel.LOGGER.info("[YSM Load] Catalog prewarm: {}ms", elapsedMillis(started));
            }
        });
    }

    static void installLocalModelSource(String modelId, CachedModelSource cached) {
        LazyModelSource existing = lazyModelSources.get(modelId);
        if (existing != null && existing.revision().equals(cached.revision())) return;
        cancelRequest(modelId);
        LazyModelSource source = new LazyModelSource(cached.source(), cached.model().getLoadedModelData(),
                cached.model().isAuth(), false, cached.revision(), null);
        lazyModelSources.put(modelId, source);
        localOnlyModelIds.add(modelId);
        putCatalogEntry(new ModelCatalogEntry(modelId, source, source.modelInfo(), source.isAuth(), ModelCatalogEntry.State.DISCOVERED));
        ModelAssembly reused = retainedModels.take(modelId, source.revision());
        if (reused != null) pendingModelQueue.add(new PendingModel(reused, modelId, modelLoadGeneration.get(), source));
    }

    private static long elapsedMillis(long started) { return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started); }

    public static void enterClientOnlyMode() {
        if (!ClientOnlyMode.markCatalogLoaded()) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) PlayerCapability.get(player).ifPresent(PlayerCapability::loadClientProfile);
        selectedModelStarted = System.nanoTime();
        selectedModelAwaitingReady = ClientOnlySelection.getModelId();
        loadLocalCatalog(false, null);
    }

    /** Starts a real disk rescan. Completion runs on the client thread after the catalog is replaced. */
    public static boolean reloadLocalModels(Consumer<LocalReloadResult> completion) {
        if (!ClientOnlyMode.isActive()) return false;
        return loadLocalCatalog(true, completion);
    }

    static CatalogLoad beginCatalogLoad(@Nullable Consumer<LocalReloadResult> completion) {
        CatalogLoad request = new CatalogLoad(clientSession.get(), System.nanoTime(), completion);
        return activeCatalogLoad.compareAndSet(null, request) ? request : null;
    }

    static boolean isCurrentCatalogLoad(CatalogLoad request) {
        return request.session() == clientSession.get() && activeCatalogLoad.get() == request;
    }

    static long currentSession() { return clientSession.get(); }

    static void invalidateCatalogSession() {
        clientSession.incrementAndGet();
        activeCatalogLoad.set(null);
        clearParsedModelRequest();
    }

    private static void requestParsedModel(@Nullable String modelId) {
        if (modelId == null) {
            clearParsedModelRequest();
        } else {
            LocalModelRepository.requestParsedModel(modelId);
            parsedModelRequested = true;
        }
    }

    private static void clearParsedModelRequest() {
        if (!parsedModelRequested) return;
        parsedModelRequested = false;
        LocalModelRepository.clearParsedModelRequest();
    }

    static void executeCatalogTask(Runnable task) { catalogExecutor.execute(task); }

    private static boolean loadLocalCatalog(boolean forceReload, @Nullable Consumer<LocalReloadResult> completion) {
        CatalogLoad request = beginCatalogLoad(completion);
        if (request == null) return false;
        String preferredModel = ClientOnlySelection.getModelId();
        requestParsedModel(preferredModel);
        Minecraft.getInstance().execute(() -> {
            if (isCurrentCatalogLoad(request)) syncState.setState(SyncState.LOADING);
        });
        executeCatalogTask(() -> {
            if (!isCurrentCatalogLoad(request)) return;
            YesSteveModel.LOGGER.info("[YSM Load] Catalog queue={}ms, forced={}", elapsedMillis(request.started()), forceReload);
            try {
                long scanStarted = System.nanoTime();
                if (forceReload) Minecraft.getInstance().execute(() -> {
                    if (isCurrentCatalogLoad(request)) resetClientState();
                });
                Map<String, ModelCatalogEntry> discovered = LocalModelRepository.discoverModels(forceReload, preferredModel, entry ->
                        Minecraft.getInstance().execute(() -> {
                            if (!isCurrentCatalogLoad(request)) return;
                            installDiscoveredEntry(entry);
                            requestModel(entry.id(), ModelLoadPriority.CURRENT);
                        }));
                YesSteveModel.LOGGER.info("[YSM Load] Directory discovery: {}ms, entries={}", elapsedMillis(scanStarted), discovered.size());
                Minecraft.getInstance().execute(() -> {
                    if (!isCurrentCatalogLoad(request)) return;
                    discovered.values().forEach(ClientModelManager::installDiscoveredEntry);
                    removeModelsMissingFromCatalog(discovered.keySet());
                    registerLocalModelPacks();
                    runPendingModelCallback();
                    applyClientOnlySelection();
                    if (!isLazyModelLoadingEnabled()) requestAllLazyModels();
                    forEachGuiWidget(widget -> { widget.onModelsUpdated(modelAssemblyMap); widget.onSyncComplete(); });
                    finishLocalReload(request, true, null);
                });
            } catch (Exception e) {
                YesSteveModel.LOGGER.error("[YSM] Failed to reload local models", e);
                finishLocalReload(request, false, Component.literal(e.toString()));
            }
        });
        return true;
    }

    static void finishLocalReload(CatalogLoad request, boolean success, @Nullable Component error) {
        Minecraft.getInstance().execute(() -> {
            if (!isCurrentCatalogLoad(request) || !activeCatalogLoad.compareAndSet(request, null)) return;
            syncState.setState(SyncState.IDLE);
            if (!success) clearParsedModelRequest();
            if (!success && error != null) {
                YesSteveModel.LOGGER.error("[YSM] {}", error.getString());
                forEachGuiWidget(widget -> widget.onSyncMessage(error));
            }
            if (request.completion() != null) {
                request.completion().accept(new LocalReloadResult(success, catalogEntries.size(),
                        TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - request.started()), error));
            }
        });
    }

    public static void applyClientOnlySelection() {
        if (!ClientOnlyMode.isActive() || !ClientOnlySelection.hasSelection()) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        PlayerCapability.get(player).ifPresent(cap -> {
            String selected = ClientOnlySelection.getModelId();
            requests.values().stream().filter(request -> request.priority == ModelLoadPriority.CURRENT
                    && !request.id.equals(selected) && !request.id.equals(switchingModelId))
                    .map(request -> request.id).toList().forEach(ClientModelManager::cancelRequest);
            requestModel(selected, ModelLoadPriority.CURRENT);
            if (isModelPending(selected)) return;
            applySelection(cap, selected, ClientOnlySelection.getTextureId(), modelAssemblyMap,
                    ClientOnlySelection::save);
            if (selectedModelAwaitingReady != null && selectedModelAwaitingReady.equals(cap.getModelId()) && cap.isModelReady()) {
                YesSteveModel.LOGGER.info("[YSM Load] Selected model ready: {}, {}ms after world entry",
                        selectedModelAwaitingReady, elapsedMillis(selectedModelStarted));
                selectedModelAwaitingReady = null;
            }
        });
    }

    private static void removeModelsMissingFromCatalog(Set<String> ids) {
        retainedModels.retainIds(ids);
        Object2ReferenceOpenHashMap<String, ModelAssembly> map = new Object2ReferenceOpenHashMap<>(modelAssemblyMap);
        for (String id : new ArrayList<>(lazyModelSources.keySet())) {
            if (ids.contains(id)) continue;
            cancelRequest(id);
            lazyModelSources.remove(id);
            Map<String, ModelCatalogEntry> next = new LinkedHashMap<>(catalogEntries);
            next.remove(id);
            catalogEntries = Collections.unmodifiableMap(next);
            localOnlyModelIds.remove(id);
            synchronized (loadedLocalModelAccessLock) { loadedLocalModelAccess.remove(id); }
            ModelAssembly removed = map.remove(id);
            if (removed != null) releaseModelAssembly(removed);
        }
        modelAssemblyMap = map;
    }

    /** Applies a loaded selection once, including a newly rebuilt assembly with the same ID. */
    static boolean applySelection(PlayerCapability cap, String requestedId, String requestedTexture,
                                  Map<String, ModelAssembly> catalog, BiConsumer<String, String> persist) {
        boolean requestedExists = catalog.containsKey(requestedId);
        String modelId = requestedExists ? requestedId : "default";
        ModelAssembly model = catalog.get(modelId);
        if (model == null) return false;
        var textures = model.getAnimationBundle().getTextures();
        if (textures.isEmpty()) return false;
        String preferredTexture = requestedExists ? requestedTexture : model.getModelData().getModelProperties().getDefaultTexture();
        String textureId = textures.containsKey(preferredTexture) ? preferredTexture : textures.getKeyAt(0);
        if (requestedExists && !textureId.equals(requestedTexture)) persist.accept(modelId, textureId);
        if (cap.getModelAssembly() != model || !modelId.equals(cap.getModelId()) || !textureId.equals(cap.getCurrentTextureName())) {
            cap.initModelWithTexture(modelId, textureId);
            return true;
        }
        return false;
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
            for (var cube : bone.cubes) bytes += cube.faces.size() * 256L;
        }
        return bytes;
    }

    private static long estimateAnimationBytes(Collection<RawYsmModel.RawAnimationFile> files) {
        long bytes = 0;
        for (var file : files) {
            for (var animation : file.animations.values()) {
                bytes += animation.boneAnimations.size() * 128L;
                for (var bone : animation.boneAnimations) {
                    bytes += 256L * ((long) bone.rotation.size() + bone.position.size() + bone.scale.size());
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

    private static OrderedStringMap<String, OuterFileTexture> toOrderedTextureMap(Map<String, OuterFileTexture> textures) {
        if (textures == null || textures.isEmpty()) {
            return new OrderedStringMap<>(new String[0], new OuterFileTexture[0]);
        }
        return new OrderedStringMap<>(
                textures.keySet().toArray(new String[0]),
                textures.values().toArray(new OuterFileTexture[0])
        );
    }

    private static void resetClientState() {
        resetClientState(false);
    }

    private static void resetClientState(boolean retainResources) {
        String preferred = preferredModelId();
        modelLoadGeneration.incrementAndGet();
        requests.values().forEach(request -> { if (request.job != null) request.job.cancel(); });
        requests.clear();
        previewOwners.clear();
        usedModels.clear();
        catalogEntries = Map.of();
        confirmedModelId = null;
        confirmedTexture = null;
        switchingModelId = null;
        selectedModelAwaitingReady = null;

        if (!retainResources) retainedModels.clear();
        Map<String, ModelAssembly> oldModels = modelAssemblyMap;
        // In access order, so the most recently used entries survive the cache's admission budget.
        Set<ModelAssembly> retained = Collections.newSetFromMap(new IdentityHashMap<>());
        if (retainResources) {
            synchronized (loadedLocalModelAccessLock) {
                List<String> retentionOrder = new ArrayList<>(loadedLocalModelAccess.keySet());
                // Previewing a page must not evict the equipped model from the reconnect cache.
                if (retentionOrder.remove(preferred)) retentionOrder.add(preferred);
                for (String id : retentionOrder) {
                    ModelAssembly model = oldModels.get(id);
                    LazyModelSource source = lazyModelSources.get(id);
                    if (model != null && source != null) {
                        retained.add(model); // The cache owns disposal, including rejected/evicted entries.
                        retainedModels.put(id, validatedRevisions.getOrDefault(id, source.revision()), model, model.getEstimatedRetainedBytes());
                    }
                }
            }
        }
        lazyModelSources.clear();
        validatedRevisions.clear();
        failedLazyModels.clear();
        localOnlyModelIds.clear();
        synchronized (loadedLocalModelAccessLock) {
            loadedLocalModelAccess.clear();
        }


        Object2ReferenceOpenHashMap<String, ModelAssembly> defaults = new Object2ReferenceOpenHashMap<>();
        ModelAssembly defaultModel = oldModels.get("default");
        if (defaultModel == null) defaultModel = localModelContext;
        if (defaultModel != null) defaults.put("default", defaultModel);
        modelAssemblyMap = defaults;
        if (defaultModel != null) putCatalogEntry(new ModelCatalogEntry("default", new ModelCatalogEntry.BuiltinSource("default"),
                defaultModel.getModelData(), false, ModelCatalogEntry.State.READY));
        ArrayList<ModelAssembly> discardedModels = new ArrayList<>();
        for (Map.Entry<String, ModelAssembly> entry : oldModels.entrySet()) {
            if (!"default".equals(entry.getKey()) && !retained.contains(entry.getValue())) discardedModels.add(entry.getValue());
        }
        if (!discardedModels.isEmpty()) {
            Minecraft.getInstance().execute(() -> discardedModels.forEach(ClientModelManager::releaseModelAssembly));
        }

        Map<String, ModelPackData> oldPreviews = modelPackMap;
        if (oldPreviews != null && !oldPreviews.isEmpty()) {
            for (ModelPackData preview : oldPreviews.values()) {
                if (preview.getTexture() != null) {
                    Identifier loc = FileTypeUtil.getPackIconLocation(preview.getPath());
                    Minecraft.getInstance().execute(() -> {
                        UploadManager.releaseNamedTexture(loc);
                    });
                }
            }
        }

        modelPackMap = new Object2ReferenceOpenHashMap<>();
        PendingModel discarded;
        while ((discarded = pendingModelQueue.poll()) != null) {
            if (discarded.assembly() != localModelContext) releaseModelAssembly(discarded.assembly());
        }

        forEachGuiWidget(l -> {
            try {
                l.onSyncBegin();
            } catch (Throwable t) {
                t.printStackTrace();
            }
        });
    }

    public static SyncStatus getSyncStatus() {
        RenderSystem.assertOnRenderThread();
        return syncState;
    }

    public static Map<String, ModelAssembly> getModelAssemblyMap() {
        return modelAssemblyMap;
    }

    public static Map<String, ModelPackData> getModelPackMap() {
        return modelPackMap;
    }

    public static Optional<ModelAssembly> getModelContext(String id) {
        return Optional.ofNullable(modelAssemblyMap.get(id));
    }

    public static Map<String, ModelCatalogEntry> getCatalogEntries() { return catalogEntries; }

    /** Metadata-only adapters for the existing GUI presenters; never published as runtime models. */
    public static Map<String, ModelAssembly> getCatalogDisplayModels() {
        Map<String, ModelAssembly> result = new LinkedHashMap<>();
        catalogEntries.forEach((id, entry) -> {
            ModelAssembly assembly = modelAssemblyMap.get(id);
            result.put(id, assembly != null ? assembly : new CatalogDisplayModel(entry));
        });
        ModelAssembly fallback = modelAssemblyMap.get("default");
        if (fallback != null) result.put("default", fallback);
        return result;
    }

    public static ModelAssembly getLocalModelContext() {
        runPendingModelCallback();
        flushPendingModels();

        ModelAssembly model = localModelContext;
        if (model != null) return model;

        // 触发预加载
        loadDefaultModel();
        runPendingModelCallback();
        flushPendingModels();
        model = localModelContext;
        if (model != null) return model;

        Map<String, ModelAssembly> reg = modelAssemblyMap;
        if (reg != null && !reg.isEmpty()) {
            model = reg.get("default");
            if (model == null) {
                for (ModelAssembly v : reg.values()) {
                    if (v != null) {
                        model = v;
                        break;
                    }
                }
            }
            if (model != null) {
                localModelContext = model;
                return model;
            }
        }
        return null;
    }

    public static Identifier getDefaultTexture() {
        return defaultTexture.getResourceLocation().get();
    }

    public static <T extends IGuiWidget> T registerGuiWidget(T t) {
        guiWidgets.put(t, null);
        return t;
    }

    public static void unregisterGuiWidget(IGuiWidget guiWidget) {
        guiWidgets.remove(guiWidget, null);
        setPreviewRequests(guiWidget, Set.of());
    }

    private static void forEachGuiWidget(Consumer<IGuiWidget> consumer) {
        Iterator<IGuiWidget> it = guiWidgets.keySet().iterator();
        while (it.hasNext()) {
            try {
                consumer.accept(it.next());
            } catch (Throwable th) {
                th.printStackTrace();
            }
        }
    }

    public static void resetSync() {
        invalidateCatalogSession();
        RemoteModelSync.reset();
        com.elfmcys.yesstevemodel.event.EntityJoinCallbackEvent.clear();
        isOysmServer = false;
        allowUpload = false;
        resetClientState(true);
        ClientOnlyMode.reset();
        NetworkHandler.resetClientHandshake();
        Minecraft.getInstance().execute(() -> {
            syncState.setState(SyncState.WAITING);
        });
    }

    public static boolean isAllowUpload() {
        return allowUpload;
    }

    public static void clearRetainedModels() { retainedModels.clear(); }

    public static boolean isOysmServer() {
        return isOysmServer;
    }

    public static void setAllowUpload(boolean value) { allowUpload = value; }

    public static void setOysmServer(boolean value) { isOysmServer = value; }

    public static void startSync(Connection connection, ByteBuffer data) {
        RemoteModelSync.receive(connection, data);
    }

    public static void startSync(Connection connection, byte[] data) {
        RemoteModelSync.receive(connection, data);
    }

    public static void tickRemoteSync() {
        RemoteModelSync.tick();
    }

    public static void onSyncConnected() {
        if (ClientOnlyMode.isForced()) return;
        // Cancel a timeout-triggered local scan before accepting the late server catalog.
        invalidateCatalogSession();
        runPendingModelCallback();
        resetClientState(true);
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) PlayerCapability.get(player).ifPresent(PlayerCapability::resetServerState);
        syncState.setState(SyncState.PREPARING);
        var listener = Minecraft.getInstance().getConnection();
        if (listener != null) RemoteModelSync.awaitServerSync(listener.getConnection());
    }

    static long beginRemoteSync() {
        String selected = confirmedModelId;
        String texture = confirmedTexture;
        invalidateCatalogSession();
        runPendingModelCallback();
        resetClientState(true);
        // The model-state packet can precede the catalog handshake in the same connection.
        confirmedModelId = selected;
        confirmedTexture = texture;
        syncState.setState(SyncState.PREPARING);
        return currentSession();
    }

    static boolean isRemoteSession(long session) {
        return currentSession() == session && NetworkHandler.isClientConnected() && !ClientOnlyMode.isActive();
    }

    static void remoteSyncProgress(long session, int total) {
        if (!isRemoteSession(session)) return;
        syncState.startSyncing(total);
        forEachGuiWidget(widget -> widget.onSyncProgress(total, 0));
    }

    static void receiveRemotePacks(long session, ModelPackData[] packs) {
        if (isRemoteSession(session)) onModelPacksReceived(packs);
    }

    static void installRemoteModel(String modelId, ServerModelInfo info, Path file, byte[] key, boolean authorized, String revision) {
        if ("default".equals(modelId)) return;
        enqueueRemoteModel(new RemoteInstallation(modelId, info, new ModelCacheStore.Reference(file, key, null), authorized, "remote:" + revision));
        flushPendingModels();
        recordRemoteModelProgress();
    }

    record RemoteInstallation(String id, ServerModelInfo info, ModelCacheStore.Reference cache, boolean authorized, String revision) { }

    static void installRemoteModels(long session, List<RemoteInstallation> models) {
        if (!isRemoteSession(session)) return;
        for (RemoteInstallation model : models) enqueueRemoteModel(model);
        flushPendingModels();
        forEachGuiWidget(widget -> widget.onModelsUpdated(modelAssemblyMap));
        syncState.syncedModels = Math.min(syncState.syncedModels + models.size(), syncState.totalModels);
        forEachGuiWidget(widget -> widget.onSyncProgress(syncState.totalModels, syncState.syncedModels));
    }

    private static void enqueueRemoteModel(RemoteInstallation model) {
        String modelId = model.id();
        if ("default".equals(modelId)) return;
        LazyModelSource source = new LazyModelSource(model.cache(), model.info(), model.authorized(), true,
                model.revision() + ':' + model.authorized(), null);
        cancelRequest(modelId);
        lazyModelSources.put(modelId, source);
        localOnlyModelIds.remove(modelId);
        putCatalogEntry(new ModelCatalogEntry(modelId, source, source.modelInfo(), source.isAuth(), ModelCatalogEntry.State.DISCOVERED));
        ModelAssembly reused = retainedModels.take(modelId, source.revision());
        if (reused != null) {
            pendingModelQueue.add(new PendingModel(reused, modelId, modelLoadGeneration.get(), source));
            YesSteveModel.LOGGER.info("[YSM Load] Reused complete model resources: {}", modelId);
            return;
        }
        if (modelId.equals(preferredModelId()) || modelId.equals(switchingModelId)) requestModel(modelId, ModelLoadPriority.CURRENT);
        else if (usedModels.containsKey(modelId)) requestModel(modelId, ModelLoadPriority.WORLD);
        else if (previewOwners.values().stream().anyMatch(ids -> ids.contains(modelId))) requestModel(modelId, ModelLoadPriority.PREVIEW);
        else if (!isLazyModelLoadingEnabled()) requestModel(modelId, ModelLoadPriority.BACKGROUND);
    }

    static void remoteDefaultAvailable(long session) {
        if (isRemoteSession(session)) recordRemoteModelProgress();
    }

    private static void recordRemoteModelProgress() {
        syncState.syncedModels = Math.min(syncState.syncedModels + 1, syncState.totalModels);
        forEachGuiWidget(widget -> widget.onSyncProgress(syncState.totalModels, syncState.syncedModels));
    }

    static void completeRemoteSync(long session) {
        if (!isRemoteSession(session)) return;
        flushPendingModels();
        syncState.setState(SyncState.IDLE);
        forEachGuiWidget(IGuiWidget::onSyncComplete);
    }

    static void remoteSyncFailed(long session, Component error) {
        if (!isRemoteSession(session)) return;
        forEachGuiWidget(widget -> widget.onSyncMessage(error));
        if (Minecraft.getInstance().player != null) Minecraft.getInstance().player.sendSystemMessage(error);
    }

    static void remoteModelsFailed(long session, int count, Component error) {
        if (!isRemoteSession(session)) return;
        syncState.syncedModels = Math.min(syncState.syncedModels + count, syncState.totalModels);
        forEachGuiWidget(widget -> widget.onSyncProgress(syncState.totalModels, syncState.syncedModels));
        remoteSyncFailed(session, error);
    }

    static void stopRemoteSync() {
        invalidateCatalogSession();
        RemoteModelSync.reset();
        com.elfmcys.yesstevemodel.event.EntityJoinCallbackEvent.clear();
        isOysmServer = false;
        allowUpload = false;
        runPendingModelCallback();
        resetClientState(true);
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) PlayerCapability.get(player).ifPresent(PlayerCapability::resetServerState);
        syncState.setState(SyncState.IDLE);
    }

    private static void registerLocalModelPacks() {
        Map<String, LocalModelRepository.LocalPackData> packs = LocalModelRepository.getPacks();
        if (packs == null || packs.isEmpty()) return;
        List<ModelPackData> parsedPacks = new ArrayList<>();
        for (LocalModelRepository.LocalPackData pack : packs.values()) {
            OuterFileTexture iconTexture = null;
            if (pack.iconData != null) {
                try {
                    iconTexture = YSMClientMapper.toTexture(pack.iconData, pack.iconFormat, pack.iconWidth, pack.iconHeight);
                } catch (Exception e) {
                    YesSteveModel.LOGGER.error("[YSM] Failed to decode pack icon: " + pack.folderPath, e);
                }
            }
            parsedPacks.add(new ModelPackData(pack.folderPath, pack.name != null ? pack.name : "", pack.description != null ? pack.description : "", iconTexture, pack.lang != null ? pack.lang : new HashMap<>()));
        }
        if (!parsedPacks.isEmpty()) {
            onModelPacksReceived(parsedPacks.toArray(new ModelPackData[0]));
        }
    }

    private static void onModelPacksReceived(ModelPackData[] packDataArr) {
        Object2ReferenceOpenHashMap<String, ModelPackData> newPackMap = new Object2ReferenceOpenHashMap<>();
        for (ModelPackData packData : packDataArr) {
            if (StringUtils.isBlank(packData.getName())) {
                packData = new ModelPackData(packData.getPath(), FileTypeUtil.getFinalPathSegment(packData.getPath()), packData.getDescription(), packData.getTexture(), packData.getTranslations());
            }
            newPackMap.put(packData.getPath(), packData);
            if (packData.getTexture() != null) packData.getTexture().prepareAsync();
        }

        long session = currentSession();
        Minecraft.getInstance().execute(() -> {
            if (currentSession() != session) {
                newPackMap.values().forEach(pack -> {
                    if (pack.getTexture() != null) pack.getTexture().discardPreparedImage();
                });
                return;
            }
            for (ModelPackData previous : modelPackMap.values()) {
                ModelPackData replacement = newPackMap.get(previous.getPath());
                if (previous.getTexture() != null && (replacement == null || replacement.getTexture() == null)) {
                    UploadManager.releaseNamedTexture(FileTypeUtil.getPackIconLocation(previous.getPath()));
                }
            }
            modelPackMap = newPackMap;
            for (ModelPackData pack : newPackMap.values()) {
                if (pack.getTexture() != null) {
                    // The selector's readiness check and the 4 ms upload budget share this queue.
                    UploadManager.enqueueNamedTexture(FileTypeUtil.getPackIconLocation(pack.getPath()), pack.getTexture());
                }
            }
        });
    }

    public static void runPendingModelCallback() {
        if (localModelContext != null) return;
        CompletableFuture<ModelAssembly> preparation = defaultModelPreparation;
        if (preparation != null && preparation.isDone() && !preparation.isCompletedExceptionally()) {
            installDefaultModel(preparation.join());
        }
    }

    public static void processModelData(@Nullable ClientModelInfo parsedBundle, String modelId, boolean isPrimary, boolean isAuth) {
        processModelData(parsedBundle, modelId, isPrimary, isAuth, modelLoadGeneration.get());
    }

    private static void processModelData(@Nullable ClientModelInfo parsedBundle, String modelId, boolean isPrimary, boolean isAuth, int generation) {
        processModelData(parsedBundle, modelId, isPrimary, isAuth, generation, null, Long.MAX_VALUE);
    }

    private static void processModelData(@Nullable ClientModelInfo parsedBundle, String modelId, boolean isPrimary,
                                         boolean isAuth, int generation, @Nullable LazyModelSource source, long estimatedBytes) {
        if (parsedBundle != null) {
            try {
                long assembling = System.nanoTime();
                ModelAssembly runtimeModel;
                try {
                    runtimeModel = ModelAssemblyFactory.buildAssembly(parsedBundle, isPrimary, isAuth);
                } catch (Exception | Error error) {
                    parsedBundle.discardPreparedImages();
                    throw error;
                }
                YesSteveModel.LOGGER.info("[YSM Load] {}: assembly={}ms", modelId, elapsedMillis(assembling));
                runtimeModel.setEstimatedRetainedBytes(estimatedBytes);
                if (generation != modelLoadGeneration.get() || (source != null && lazyModelSources.get(modelId) != source)) {
                    Minecraft.getInstance().execute(() -> releaseModelAssembly(runtimeModel));
                    return;
                }
                prepareBaseTexture(runtimeModel, modelId);
                pendingModelQueue.add(new PendingModel(runtimeModel, modelId, generation, source));
                if (isPrimary) {
                    localModelContext = runtimeModel;

                    Minecraft.getInstance().execute(() -> {
                        defaultTexture = UploadManager.getOrCreateLocatable(runtimeModel.getAnimationBundle().getTextures().getValueAt(0), true);
                    });
                    return;
                }
            } catch (Exception e) {
                if (isPrimary) throw e;
                if (source != null) reportLazyModelFailure(modelId, source, generation);
                YesSteveModel.LOGGER.error(
                        new StringFormattedMessage("Failed to process {}", modelId), e);
                return;
            }
        }
        Minecraft.getInstance().execute(() -> {
            if (generation == modelLoadGeneration.get() && ClientOnlyMode.isActive() && syncState.currentState == SyncState.SYNCING) {
                syncState.syncedModels = Math.min(syncState.syncedModels + 1, syncState.totalModels);
                int loaded = syncState.syncedModels;
                if (loaded >= syncState.totalModels) {
                    syncState.setState(SyncState.IDLE);
                }
                forEachGuiWidget(guiWidget -> {
                    guiWidget.onSyncProgress(syncState.getTotalModels(), loaded);
                });
            }
        });
    }

    private static void prepareBaseTexture(ModelAssembly assembly, String modelId) {
        PlayerModelBundle player = assembly.getAnimationBundle();
        AbstractTexture texture = player.getDefaultTexture();
        if (!"default".equals(modelId) && modelId.equals(preferredModelId())) {
            String selectedTexture = preferredTexture(modelId);
            if (selectedTexture != null && player.getTextures().containsKey(selectedTexture)) {
                texture = player.getTextures().get(selectedTexture);
            }
        }
        if (texture instanceof OuterFileTexture outer) outer.prepareAsync();
    }

    private static void onSyncError(@Nullable Object obj) {
        Minecraft.getInstance().execute(() -> {
            syncState.setState(SyncState.IDLE);
            forEachGuiWidget(guiWidget -> {
                guiWidget.onSyncMessage(obj == null ? null : (Component) obj);
            });
            if (obj instanceof Component component) {
                if (Minecraft.getInstance().player != null) {
                    Minecraft.getInstance().player.sendSystemMessage(component);
                }
                YesSteveModel.LOGGER.error(component.getString(256));
            }
        });
    }

    public static void flushPendingModels() {
        if (pendingModelQueue.isEmpty()) return;
        Object2ReferenceOpenHashMap<String, ModelAssembly> next = new Object2ReferenceOpenHashMap<>(modelAssemblyMap);
        long started = System.nanoTime();
        int installed = 0;
        while (installed < 4 && (installed == 0 || System.nanoTime() - started < 2_000_000L)) {
            PendingModel pending = pendingModelQueue.stream().min(Comparator.comparingInt(value ->
                    value.modelId().equals(preferredModelId()) || value.modelId().equals(switchingModelId) ? 0
                            : value.request() == null ? 1 : value.request().priority.ordinal())).orElse(null);
            if (pending == null) break;
            pendingModelQueue.remove(pending);
            if (pending.generation() != modelLoadGeneration.get()
                    || pending.source() != null && lazyModelSources.get(pending.modelId()) != pending.source()
                    || pending.request() != null && !pending.request().current()) {
                releaseModelAssembly(pending.assembly());
                continue;
            }
            ModelAssembly replaced = next.put(pending.modelId(), pending.assembly());
            if (replaced != null && replaced != pending.assembly()) releaseModelAssembly(replaced);
            ModelRequest request = pending.request();
            if (request != null) {
                requests.remove(pending.modelId(), request);
                var info = pending.assembly().getModelData();
                putCatalogEntry(new ModelCatalogEntry(pending.modelId(), pending.source(), info,
                        pending.source().isAuth(), ModelCatalogEntry.State.READY));
                AbstractTexture texture = pending.assembly().getAnimationBundle().getDefaultTexture();
                String selected = preferredTexture(pending.modelId());
                if (selected != null && pending.assembly().getAnimationBundle().getTextures().containsKey(selected))
                    texture = pending.assembly().getAnimationBundle().getTextures().get(selected);
                UploadManager.prioritize(texture, request.priority.ordinal());
                YesSteveModel.LOGGER.info("[YSM Load] {}: complete assembly installed after {}ms", pending.modelId(), elapsedMillis(request.started));
            } else {
                setCatalogState(pending.modelId(), ModelCatalogEntry.State.READY);
                if (inUse(pending.modelId())) {
                    var bundle = pending.assembly().getAnimationBundle();
                    String selected = preferredTexture(pending.modelId());
                    AbstractTexture texture = selected != null && bundle.getTextures().containsKey(selected)
                            ? bundle.getTextures().get(selected) : bundle.getDefaultTexture();
                    UploadManager.prioritize(texture, pending.modelId().equals(preferredModelId())
                            ? ModelLoadPriority.CURRENT.ordinal() : ModelLoadPriority.WORLD.ordinal());
                }
            }
            if (lazyModelSources.containsKey(pending.modelId())) touchLoadedLocalModel(pending.modelId());
            installed++;
        }
        trimLoadedLocalModels(next);
        modelAssemblyMap = next;
        forEachGuiWidget(widget -> widget.onModelsUpdated(next));
        finishRequestedSwitch();
    }

    public static void requestModel(String modelId, ModelLoadPriority priority) {
        if (modelId == null || "default".equals(modelId)) return;
        LazyModelSource source = lazyModelSources.get(modelId);
        if (source == null || source.revision().equals(failedLazyModels.get(modelId))) return;
        ModelAssembly loaded = modelAssemblyMap.get(modelId);
        if (loaded != null) {
            if (priority.ordinal() <= ModelLoadPriority.WORLD.ordinal()) {
                touchLoadedLocalModel(modelId);
                var textures = loaded.getAnimationBundle().getTextures();
                String selected = preferredTexture(modelId);
                AbstractTexture texture = selected != null && textures.containsKey(selected)
                        ? textures.get(selected) : loaded.getAnimationBundle().getDefaultTexture();
                UploadManager.prioritize(texture, priority.ordinal());
            }
            return;
        }
        ModelRequest existing = requests.get(modelId);
        if (existing != null) {
            if (priority.ordinal() < existing.priority.ordinal()) {
                existing.priority = priority;
                if (existing.job != null) existing.job.promote(priority);
            }
            return;
        }
        ModelRequest request = new ModelRequest(modelId, source, priority);
        requests.put(modelId, request);
        setCatalogState(modelId, ModelCatalogEntry.State.QUEUED);
        request.job = modelLoader.submit(priority, () -> loadRequestedModel(request));
    }

    private static void loadRequestedModel(ModelRequest request) {
        String id = request.id;
        if (!request.current()) return;
        try {
            ModelLoadCheckpoint.check();
            long reading = System.nanoTime();
            if (request.resolved == null && request.source.local() != null) {
                var resolved = LocalModelRepository.resolveSource(request.source.local());
                request.resolved = resolved.cached();
                YesSteveModel.LOGGER.info("[YSM Load] {}: sourceResolve={}ms", id, elapsedMillis(reading));
                executeCatalogTask(() -> {
                    try { if (request.validSource()) LocalModelRepository.publishResolved(resolved); }
                    catch (Exception error) { YesSteveModel.LOGGER.warn("[YSM] Could not persist metadata for {}", id, error); }
                });
                Minecraft.getInstance().execute(() -> {
                    if (!request.current()) return;
                    putCatalogEntry(new ModelCatalogEntry(id, request.source.local(), resolved.cached().model().getLoadedModelData(),
                            false, ModelCatalogEntry.State.LOADING));
                    forEachGuiWidget(widget -> widget.onModelsUpdated(modelAssemblyMap));
                });
            }
            ModelLoadCheckpoint.check();
            if (request.resolved != null) {
                CompletableFuture<Boolean> reused = new CompletableFuture<>();
                Minecraft.getInstance().execute(() -> {
                    if (!request.current()) { reused.complete(true); return; }
                    validatedRevisions.put(id, request.resolved.revision());
                    ModelAssembly retained = request.source.local().forceValidation() ? null : retainedModels.take(id, request.resolved.revision());
                    if (retained != null) {
                        pendingModelQueue.add(new PendingModel(retained, id, request.generation, request.source, request));
                        YesSteveModel.LOGGER.info("[YSM Load] Reused complete model resources: {}", id);
                    }
                    reused.complete(retained != null);
                });
                if (reused.join()) return;
            }
            ModelLoadCheckpoint.check();
            var cache = request.resolved != null ? request.resolved.source() : request.source.cache();
            long cacheStarted = System.nanoTime();
            RawYsmModel handoff = request.source.alwaysLazy() ? null : LocalModelRepository.takeParsedModel(id, cache);
            try (CachePayload payload = handoff == null ? LocalModelRepository.CACHE_STORE.read(cache) : null) {
                ModelLoadCheckpoint.check();
                long readDone = System.nanoTime();
                RawYsmModel raw = handoff != null ? handoff : CachedModelReader.read(payload);
                long parsedAt = System.nanoTime();
                defaultPreparation().join();
                ModelLoadCheckpoint.check();
                String revision = request.resolved != null ? request.resolved.revision() : request.source.revision();
                ClientModelInfo parsed = YSMClientMapper.buildParsedBundle(raw, id, revision, preferredTexture(id));
                long assembling = System.nanoTime();
                ModelAssembly assembly;
                try {
                    ModelLoadCheckpoint.check();
                    assembly = ModelAssemblyFactory.buildAssembly(parsed, false, request.source.isAuth());
                } catch (Exception | Error error) { parsed.discardPreparedImages(); throw error; }
                YesSteveModel.LOGGER.info("[YSM Load] {}: cacheRead={}ms, deserialize={}ms, cpuBuild={}ms, assembly={}ms", id,
                        TimeUnit.NANOSECONDS.toMillis(readDone - cacheStarted), TimeUnit.NANOSECONDS.toMillis(parsedAt - readDone),
                        TimeUnit.NANOSECONDS.toMillis(assembling - parsedAt), elapsedMillis(assembling));
                assembly.setEstimatedRetainedBytes(estimateRetainedBytes(raw, payload == null ? 0 : payload.data().length));
                if (!request.current()) { parsed.discardPreparedImages(); return; }
                prepareBaseTexture(assembly, id);
                pendingModelQueue.add(new PendingModel(assembly, id, request.generation, request.source, request));
                YesSteveModel.LOGGER.info("[YSM Load] {}: queue={}ms, resolve/read/build={}ms", id,
                        TimeUnit.NANOSECONDS.toMillis(reading - request.started), elapsedMillis(reading));
            }
        } catch (CancellationException yield) { throw yield; }
        catch (Exception error) {
            reportLazyModelFailure(id, request.source, request.generation);
            YesSteveModel.LOGGER.error("[YSM] Failed to load model {}", id, error);
            Minecraft.getInstance().execute(() -> {
                if (request.current()) { setCatalogState(id, ModelCatalogEntry.State.FAILED); requests.remove(id, request); }
            });
        }
    }

    private static void cancelRequest(String id) {
        ModelRequest request = requests.remove(id);
        if (request != null && request.job != null) request.job.cancel();
        setCatalogState(id, ModelCatalogEntry.State.DISCOVERED);
    }

    public static String preferredModelId() {
        return ClientOnlyMode.isActive() ? ClientOnlySelection.getModelId() : confirmedModelId;
    }

    private static String preferredTexture(String id) {
        if (id.equals(switchingModelId)) return switchingTexture;
        return id.equals(preferredModelId()) ? (ClientOnlyMode.isActive() ? ClientOnlySelection.getTextureId() : confirmedTexture) : null;
    }

    public static void requestUsedModel(String id, boolean localPlayer, String texture) {
        if (localPlayer && !ClientOnlyMode.isActive()) {
            String old = confirmedModelId;
            confirmedModelId = id;
            confirmedTexture = texture;
            if (old != null && !old.equals(id)) {
                usedModels.remove(old);
                cancelUnusedRequest(old);
            }
        }
        usedModels.put(id, System.nanoTime());
        requestModel(id, localPlayer ? ModelLoadPriority.CURRENT : ModelLoadPriority.WORLD);
    }

    public static void expireUnusedRequests() {
        usedModels.entrySet().removeIf(entry -> System.nanoTime() - entry.getValue() > TimeUnit.SECONDS.toNanos(2));
        requests.values().stream().filter(request -> request.priority == ModelLoadPriority.WORLD || request.priority == ModelLoadPriority.PREVIEW)
                .map(request -> request.id).toList().forEach(ClientModelManager::cancelUnusedRequest);
    }

    public static void setPreviewRequests(Object owner, Set<String> ids) {
        Set<String> old = previewOwners.remove(owner);
        if (!ids.isEmpty()) previewOwners.put(owner, Set.copyOf(ids));
        if (old != null) for (String id : old) if (!ids.contains(id)) cancelUnusedRequest(id);
        for (String id : ids) requestModel(id, ModelLoadPriority.PREVIEW);
    }

    private static boolean inUse(String id) {
        return id.equals(preferredModelId()) || id.equals(switchingModelId)
                || System.nanoTime() - usedModels.getOrDefault(id, 0L) < TimeUnit.SECONDS.toNanos(2);
    }

    private static void cancelUnusedRequest(String id) {
        if (!inUse(id) && previewOwners.values().stream().noneMatch(ids -> ids.contains(id))) cancelRequest(id);
    }

    /** Selecting a placeholder keeps authorization and server confirmation on the normal path. */
    public static void selectModel(String id, @Nullable String texture) {
        String old = switchingModelId;
        switchingModelId = id;
        switchingTexture = texture;
        if (old != null && !old.equals(id)) cancelUnusedRequest(old);
        if (ClientOnlyMode.isActive()) requestParsedModel(id);
        requestModel(id, ModelLoadPriority.CURRENT);
        finishRequestedSwitch();
    }

    private static void finishRequestedSwitch() {
        if (switchingModelId == null) return;
        ModelAssembly assembly = modelAssemblyMap.get(switchingModelId);
        if (assembly == null) return;
        String id = switchingModelId;
        var textures = assembly.getAnimationBundle().getTextures();
        String texture = textures.containsKey(switchingTexture) ? switchingTexture : assembly.getAnimationBundle().getDefaultTextureName();
        switchingModelId = null;
        if (ClientOnlyMode.isActive()) {
            ClientOnlySelection.save(id, texture);
            applyClientOnlySelection();
        } else NetworkHandler.sendToServer(new com.elfmcys.yesstevemodel.network.message.C2SRequestSwitchModelPacket(id, texture));
    }

    private static void reportLazyModelFailure(String modelId, LazyModelSource source, int generation) {
        if (Thread.currentThread().isInterrupted() || generation != modelLoadGeneration.get()
                || lazyModelSources.get(modelId) != source) return;
        if (source.revision().equals(failedLazyModels.put(modelId, source.revision()))) return;
        long session = currentSession();
        if (source.alwaysLazy()) RemoteModelSync.invalidateModel(session, modelId);
        Minecraft.getInstance().execute(() -> {
            if (generation != modelLoadGeneration.get() || lazyModelSources.get(modelId) != source) return;
            Component message = Component.literal(source.alwaysLazy()
                    ? "服务器模型加载失败：" + modelId + "。将在下次模型同步时重试，请查看日志。"
                    : "本地模型加载失败：" + modelId + "。请重新加载本地模型以重建缓存，并查看日志。");
            forEachGuiWidget(widget -> widget.onSyncMessage(message));
            if (Minecraft.getInstance().player != null) Minecraft.getInstance().player.sendSystemMessage(message);
        });
    }

    private static void requestAllLazyModels() {
        for (Map.Entry<String, LazyModelSource> entry : new ArrayList<>(lazyModelSources.entrySet())) {
            requestModel(entry.getKey(), ModelLoadPriority.BACKGROUND);
        }
    }

    private static boolean isLazyModelLoadingEnabled() {
        return GeneralConfig.LAZY_MODEL_LOADING == null || GeneralConfig.LAZY_MODEL_LOADING.get();
    }

    public static void updateModelLoadingMode() {
        boolean enabled = isLazyModelLoadingEnabled();
        boolean firstCall = lastLazyModelLoading == null;
        if (!firstCall && lastLazyModelLoading == enabled) return;
        lastLazyModelLoading = enabled;
        if (!firstCall) {
            if (enabled) requests.values().stream().filter(request -> request.priority == ModelLoadPriority.BACKGROUND)
                    .map(request -> request.id).toList().forEach(ClientModelManager::cancelRequest);
        }
        if (!enabled) {
            requestAllLazyModels();
            return;
        }
        Object2ReferenceOpenHashMap<String, ModelAssembly> map = new Object2ReferenceOpenHashMap<>(modelAssemblyMap);
        trimLoadedLocalModels(map);
        modelAssemblyMap = map;
        forEachGuiWidget(guiWidget -> guiWidget.onModelsUpdated(map));
    }

    private static void touchLoadedLocalModel(String modelId) {
        synchronized (loadedLocalModelAccessLock) {
            loadedLocalModelAccess.put(modelId, Boolean.TRUE);
        }
    }

    private static void trimLoadedLocalModels(Object2ReferenceOpenHashMap<String, ModelAssembly> map) {
        boolean localLazyLoading = isLazyModelLoadingEnabled();
        ArrayList<ModelAssembly> removed = new ArrayList<>();
        synchronized (loadedLocalModelAccessLock) {
            Iterator<String> iterator = loadedLocalModelAccess.keySet().iterator();
            while (loadedLocalModelAccess.size() > MAX_LOADED_LOCAL_MODELS && iterator.hasNext()) {
                String modelId = iterator.next();
                ModelAssembly assembly = map.get(modelId);
                LazyModelSource source = lazyModelSources.get(modelId);
                if (source == null || assembly == null || requests.containsKey(modelId)) {
                    iterator.remove();
                    continue;
                }
                if (!source.alwaysLazy() && !localLazyLoading) continue;
                if (inUse(modelId)) continue;
                map.remove(modelId);
                setCatalogState(modelId, ModelCatalogEntry.State.DISCOVERED);
                iterator.remove();
                removed.add(assembly);
            }
        }
        for (ModelAssembly assembly : removed) {
            releaseModelAssembly(assembly);
        }
    }

    private static void releaseModelAssembly(ModelAssembly assembly) {
        for (AbstractTexture texture : assembly.getTextures()) {
            if (texture instanceof OuterFileTexture outer) outer.discardPreparedImage();
            UploadManager.removeTexture(texture);
        }
    }

    private record LazyModelSource(ModelCacheStore.Reference cache, ServerModelInfo modelInfo, boolean isAuth,
                                   boolean alwaysLazy, String revision, LocalModelRepository.DiscoveredSource local) implements ModelCatalogEntry.Source {}

    private static final class CatalogDisplayModel extends ModelAssembly {
        CatalogDisplayModel(ModelCatalogEntry entry) { this(entry, displayInfo(entry)); }
        private CatalogDisplayModel(ModelCatalogEntry entry, ServerModelInfo info) {
            super(null, Map.of(), Map.of(), new ModelResourceBundle(Map.of(), new Object2ReferenceOpenHashMap<>(),
                    new Object2ReferenceOpenHashMap<>(), info.getTranslations()), info,
                    new ModelDisplayAssets(entry.id(), entry.authorized(), Map.of(), Map.of()), List.of());
        }
        private static ServerModelInfo displayInfo(ModelCatalogEntry entry) {
            if (entry.metadata() != null) return entry.metadata();
            var properties = new com.elfmcys.yesstevemodel.resource.models.ModelProperties(1, 1, "", "idle",
                    new OrderedStringMap<>(new String[0], new String[0]),
                    new com.elfmcys.yesstevemodel.client.gui.custom.ExtraAnimationButtons[0],
                    new com.elfmcys.yesstevemodel.util.data.StringMapPair[0], false, false, false);
            return new ServerModelInfo(null, properties, null, 0, "0000000000000000", "", 0, "", Map.of());
        }
    }

    public static int getPendingModelCount() {
        return pendingModelQueue.size();
    }

    public static boolean isModelPending(String modelId) {
        return catalogEntries.containsKey(modelId) && !modelAssemblyMap.containsKey(modelId);
    }

    public static class SyncStatus {
        private SyncState currentState = SyncState.WAITING;

        private int totalModels = -1;

        private int syncedModels = -1;

        public SyncState getCurrentState() {
            return this.currentState;
        }

        public int getSyncedModels() {
            return this.syncedModels;
        }

        public int getTotalModels() {
            return this.totalModels;
        }

        public void setState(SyncState syncState) {
            System.out.println("Sync state: " + syncState);
            this.currentState = syncState;
            this.totalModels = -1;
            this.syncedModels = -1;
        }

        public void startSyncing(int totalModels) {
            this.currentState = SyncState.SYNCING;
            this.totalModels = totalModels;
            this.syncedModels = 0;
        }
    }


    public static void exportAllCachedModels(@Nullable String extra, @Nullable Consumer<ExportResult> callback) {
        LocalModelExporter.dump(extra, callback);
    }
}
