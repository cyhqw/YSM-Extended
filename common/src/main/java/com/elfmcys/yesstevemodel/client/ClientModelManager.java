package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.ClientModelRequests.PendingModel;
import com.elfmcys.yesstevemodel.client.ClientModelRequests.Request;
import com.elfmcys.yesstevemodel.client.ClientModelRequests.Source;
import com.elfmcys.yesstevemodel.client.gui.IGuiWidget;
import com.elfmcys.yesstevemodel.client.gui.GalleryThumbnails;
import com.elfmcys.yesstevemodel.client.gui.metadata.ModelDisplayAssets;
import com.elfmcys.yesstevemodel.client.model.*;
import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.client.upload.IResourceLocatable;
import com.elfmcys.yesstevemodel.client.upload.UploadManager;
import com.elfmcys.yesstevemodel.model.*;
import com.elfmcys.yesstevemodel.model.LocalModelRepository.CachedModelSource;
import com.elfmcys.yesstevemodel.model.format.ServerModelInfo;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.resource.YSMClientMapper;
import com.elfmcys.yesstevemodel.resource.YSMFolderDeserializer;
import com.elfmcys.yesstevemodel.resource.models.ModelPackData;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.elfmcys.yesstevemodel.util.YSMThreadPool;
import com.elfmcys.yesstevemodel.util.data.OrderedStringMap;
import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.objects.Object2ReferenceOpenHashMap;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.apache.logging.log4j.message.StringFormattedMessage;
import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.BiConsumer;

@Environment(EnvType.CLIENT)
public class ClientModelManager {

    private static final int CATALOG_BATCH_SIZE = 256;
    private static final int INSTALLATIONS_PER_TICK = 4;
    private static final long INSTALL_BUDGET_NANOS = TimeUnit.MILLISECONDS.toNanos(2);
    private static final Map<String, CatalogItem> catalogEntries = Collections.synchronizedMap(new LinkedHashMap<>());
    private static Set<String> serverCatalogIds = Set.of();
    private static Set<String> appliedDisabledIds = ClientModelBlacklist.disabledModelIds();
    private static final Map<Object, Set<String>> previewOwners = new IdentityHashMap<>();
    private static final Map<String, ModelUse> usedModels = new HashMap<>();
    private static volatile String confirmedModelId;
    private static volatile String confirmedTexture;
    private static String switchingModelId;
    private static String switchingTexture;

    private static final AtomicLong clientSession = new AtomicLong();
    private static final AtomicReference<CatalogLoad> activeCatalogLoad = new AtomicReference<>();
    private static final AtomicBoolean catalogPrewarmStarted = new AtomicBoolean();
    private static String requestedParsedModelId;
    private static final ScheduledExecutorService catalogExecutor = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "YSM-Local-Catalog");
        thread.setDaemon(true);
        return thread;
    });


    private static volatile ModelAssembly localModelContext;
    private static final Object defaultModelLock = new Object();
    private static volatile CompletableFuture<ModelAssembly> defaultModelPreparation;
    private static IResourceLocatable defaultTexture;

    private static final ClientModelResidency residency = new ClientModelResidency();
    private static final ClientModelRequests loads = new ClientModelRequests(clientSession, residency, catalogExecutor,
            ClientModelManager::defaultPreparation, new ClientModelRequests.Listener() {
                @Override public void resolved(String id, Source source, CachedModelSource resolved) {
                    metadataDirty |= updateCatalogMetadata(id, source.local(), resolved.model().getLoadedModelData(), false);
                }
                @Override public void failed(String id, Source source) { onModelLoadFailed(id, source); }
            });
    private static long selectedModelStarted;
    private static String selectedModelAwaitingReady;
    private static String lastRequestedLocalModelId;
    private static String lastRequestedLocalTexture;
    private static String lastRequestedLocalRevision;

    record CatalogLoad(long session, long started, @Nullable Consumer<LocalReloadResult> completion) {}
    private record LocalCatalogPublication(CatalogLoad request, Iterator<ModelCatalogEntry> remaining) {}
    private static LocalCatalogPublication localCatalogPublication;
    private static RemoteCatalogPublication remoteCatalogPublication;
    private static boolean catalogDirty, metadataDirty, modelsDirty, progressDirty, syncCompleted;
    private static final WeakHashMap<IGuiWidget, Object> guiWidgets = new WeakHashMap<>();
    private static final SyncStatus syncState = new SyncStatus();
    private static boolean isOysmServer = false;
    private static boolean allowUpload = false;

    public enum SyncState {
        WAITING, LOADING, IDLE, PREPARING, SYNCING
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
            assembly.setEstimatedRetainedBytes(ClientModelResidency.estimateRetainedBytes(assembly, parsed));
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
        loads.enqueue(new PendingModel(assembly, "default", loads.generation()));
        Minecraft.getInstance().execute(() -> {
            defaultTexture = UploadManager.getOrCreateLocatable(assembly.getAnimationBundle().getDefaultTexture(), true);
            notifyCatalogUpdated();
        });
    }

    private static void installDiscoveredEntry(ModelCatalogEntry entry, Map<String, CatalogItem> batch) {
        if ("default".equals(entry.id())) return;
        if (ClientModelBlacklist.isDisabled(entry.id())) return;
        var local = (LocalModelRepository.DiscoveredSource) entry.source();
        Source old = loads.source(entry.id());
        if (old != null && old.local() != null && old.local().generation() >= local.generation()) return;
        Source source = new Source(null, entry.metadata(), false, false,
                local.file() + ":" + local.archiveEntry() + ":" + local.generation(), local);
        loads.replaceSource(entry.id(), source);
        batch.put(entry.id(), new CatalogItem(entry));
    }

    private static void putCatalogEntry(ModelCatalogEntry entry) {
        catalogEntries.put(entry.id(), new CatalogItem(entry));
    }

    private static boolean updateCatalogMetadata(String id, ModelCatalogEntry.Source source,
                                                 @Nullable ServerModelInfo info, boolean authorized) {
        CatalogItem item = catalogEntries.get(id);
        ServerModelInfo previous = item == null ? null : item.entry.metadata();
        boolean sameMetadata = item != null && item.entry.authorized() == authorized
                && (previous == info || previous != null && info != null
                && Objects.equals(previous.getModelHash(), info.getModelHash()));
        if (sameMetadata) {
            if (!Objects.equals(item.entry.source(), source)) {
                var entry = new ModelCatalogEntry(id, source, previous, authorized, ModelCatalogEntry.State.DISCOVERED);
                catalogEntries.put(id, new CatalogItem(entry, item.display));
            }
        } else {
            putCatalogEntry(new ModelCatalogEntry(id, source, info, authorized, ModelCatalogEntry.State.DISCOVERED));
        }
        return !sameMetadata;
    }

    private static void notifyCatalogUpdated() {
        catalogDirty = true;
    }

    private static void publishModelChanges() {
        if (!catalogDirty && !metadataDirty && !modelsDirty && !progressDirty && !syncCompleted) return;
        boolean catalog = catalogDirty, metadata = metadataDirty, models = modelsDirty;
        boolean progress = progressDirty, completed = syncCompleted;
        int total = syncState.totalModels, synced = syncState.syncedModels;
        catalogDirty = metadataDirty = modelsDirty = progressDirty = syncCompleted = false;
        if (completed && !ClientOnlyMode.isActive()) syncState.setState(SyncState.IDLE);
        forEachGuiWidget(widget -> {
            if (catalog) widget.onModelCatalogUpdated();
            if (metadata) widget.onModelMetadataUpdated();
            if (models) widget.onModelsUpdated(residency.models());
            if (progress) widget.onSyncProgress(total, synced);
            if (completed) widget.onSyncComplete();
        });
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
        Source existing = loads.source(modelId);
        if (existing != null && existing.revision().equals(cached.revision())) return;
        Source source = new Source(cached.source(), cached.model().getLoadedModelData(),
                cached.model().isAuth(), false, cached.revision(), null);
        loads.replaceSource(modelId, source);
        putCatalogEntry(new ModelCatalogEntry(modelId, source, source.modelInfo(), source.isAuth(), ModelCatalogEntry.State.DISCOVERED));
        notifyCatalogUpdated();
        ModelAssembly reused = residency.takeRetained(modelId, source.revision());
        if (reused != null) loads.enqueue(new PendingModel(reused, modelId, loads.generation(), source));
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
        localCatalogPublication = null;
        if (remoteCatalogPublication != null) remoteCatalogPublication.cancel();
        remoteCatalogPublication = null;
        clearParsedModelRequest();
    }

    private static void requestParsedModel(@Nullable String modelId) {
        if (modelId == null || ClientModelBlacklist.isDisabled(modelId)) {
            clearParsedModelRequest();
        } else {
            LocalModelRepository.requestParsedModel(modelId);
            requestedParsedModelId = modelId;
        }
    }

    private static void clearParsedModelRequest() {
        if (requestedParsedModelId == null) return;
        requestedParsedModelId = null;
        LocalModelRepository.clearParsedModelRequest();
    }

    static void executeCatalogTask(Runnable task) { catalogExecutor.execute(task); }

    public static void flushLocalCatalogMetadata() {
        CompletableFuture.runAsync(loads::flushMetadata, catalogExecutor).join();
    }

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
                loads.flushMetadata();
                long scanStarted = System.nanoTime();
                if (forceReload) Minecraft.getInstance().execute(() -> {
                    if (isCurrentCatalogLoad(request)) resetClientState();
                });
                Map<String, ModelCatalogEntry> discovered = LocalModelRepository.discoverModels(forceReload, preferredModel, entry ->
                        Minecraft.getInstance().execute(() -> {
                            if (!isCurrentCatalogLoad(request)) return;
                            Map<String, CatalogItem> batch = new LinkedHashMap<>();
                            installDiscoveredEntry(entry, batch);
                            if (batch.isEmpty()) return;
                            catalogEntries.putAll(batch);
                            if (entry.id().equals(preferredModelId())) applyClientOnlySelection();
                            notifyCatalogUpdated();
                        }));
                YesSteveModel.LOGGER.info("[YSM Load] Directory discovery: {}ms, entries={}", elapsedMillis(scanStarted), discovered.size());
                Minecraft.getInstance().execute(() -> {
                    if (!isCurrentCatalogLoad(request)) return;
                    localCatalogPublication = new LocalCatalogPublication(request, discovered.values().iterator());
                });
            } catch (Exception e) {
                YesSteveModel.LOGGER.error("[YSM] Failed to reload local models", e);
                finishLocalReload(request, false, Component.literal(e.toString()));
            }
        });
        return true;
    }

    public static void publishLocalCatalogBatch() {
        LocalCatalogPublication publication = localCatalogPublication;
        if (publication == null || !isCurrentCatalogLoad(publication.request())) return;
        Map<String, CatalogItem> batch = new LinkedHashMap<>();
        Iterator<ModelCatalogEntry> remaining = publication.remaining();
        for (int i = 0; i < CATALOG_BATCH_SIZE && remaining.hasNext(); i++) {
            installDiscoveredEntry(remaining.next(), batch);
        }
        catalogEntries.putAll(batch);
        if (remaining.hasNext()) {
            if (!batch.isEmpty()) notifyCatalogUpdated();
            return;
        }
        localCatalogPublication = null;
        removeModelsMissingFromCatalog(LocalModelRepository.getDiscoveredCatalog().keySet());
        registerLocalModelPacks();
        runPendingModelCallback();
        applyClientOnlySelection();
        notifyCatalogUpdated();
        modelsDirty = syncCompleted = true;
        finishLocalReload(publication.request(), true, null);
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
            if (ClientModelBlacklist.isDisabled(selected)) {
                cap.setModelId(selected);
                return;
            }
            loads.requestedAt(ModelLoadPriority.CURRENT).stream()
                    .filter(id -> !id.equals(selected) && !id.equals(switchingModelId))
                    .forEach(loads::cancel);
            requestModel(selected, ModelLoadPriority.CURRENT);
            if (isModelPending(selected)) return;
            applySelection(cap, selected, ClientOnlySelection.getTextureId(), residency.models(),
                    ClientOnlySelection::save);
            if (selectedModelAwaitingReady != null && selectedModelAwaitingReady.equals(cap.getModelId()) && cap.isModelReady()) {
                YesSteveModel.LOGGER.info("[YSM Load] Selected model ready: {}, {}ms after world entry",
                        selectedModelAwaitingReady, elapsedMillis(selectedModelStarted));
                selectedModelAwaitingReady = null;
            }
        });
    }

    private static void removeModelsMissingFromCatalog(Set<String> ids) {
        residency.retainIds(ids);
        for (String id : loads.sourceIds()) {
            if (ids.contains(id)) continue;
            loads.removeSource(id);
            catalogEntries.remove(id);
            residency.remove(id);
        }
    }

    /** Applies a loaded selection once, including a newly rebuilt assembly with the same ID. */
    static boolean applySelection(PlayerCapability cap, String requestedId, String requestedTexture,
                                  Map<String, ModelAssembly> catalog, BiConsumer<String, String> persist) {
        boolean requestedExists = catalog.containsKey(requestedId);
        String modelId = requestedExists ? requestedId : "default";
        ModelAssembly model = catalog.get(modelId);
        if (model == null || !model.hasPreparedMolang()) return false;
        var textures = model.getAnimationBundle().getTextures();
        if (textures.isEmpty()) return false;
        String preferredTexture = requestedExists ? requestedTexture : model.getModelData().getModelProperties().getDefaultTexture();
        String textureId = textures.containsKey(preferredTexture) ? preferredTexture : textures.getKeyAt(0);
        if (requestedExists && !textureId.equals(requestedTexture)) persist.accept(modelId, textureId);
        if (cap.getModelAssembly() != model || !modelId.equals(cap.getModelId()) || !textureId.equals(cap.currentTextureName)) {
            cap.initModelWithTexture(modelId, textureId);
            return true;
        }
        return false;
    }

    private static void resetClientState() {
        resetClientState(false);
    }

    private static void resetClientState(boolean retainResources) {
        String preferred = preferredModelId();
        // Invalidate jobs before transferring or releasing resources from the old catalog.
        loads.reset(localModelContext);
        residency.reset(retainResources, preferred, localModelContext);
        previewOwners.clear();
        usedModels.clear();
        catalogEntries.clear();
        catalogDirty = metadataDirty = modelsDirty = progressDirty = syncCompleted = false;
        serverCatalogIds = Set.of();
        confirmedModelId = null;
        confirmedTexture = null;
        switchingModelId = null;
        switchingTexture = null;
        selectedModelAwaitingReady = null;
        lastRequestedLocalModelId = null;
        lastRequestedLocalTexture = null;
        lastRequestedLocalRevision = null;

        ModelAssembly defaultModel = residency.get("default");
        if (defaultModel != null) putCatalogEntry(new ModelCatalogEntry("default", new ModelCatalogEntry.BuiltinSource("default"),
                defaultModel.getModelData(), false, ModelCatalogEntry.State.READY));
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
        return residency.models();
    }

    public static Map<String, ModelPackData> getModelPackMap() {
        return residency.packs();
    }

    public static Optional<ModelAssembly> getModelContext(String id) {
        return Optional.ofNullable(residency.models().get(id));
    }

    public static Optional<ModelAssembly> getFullModelContext(String id) {
        return getModelContext(id).filter(ModelAssembly::hasPreparedMolang);
    }

    public static Map<String, ModelCatalogEntry> getCatalogEntries() {
        Map<String, ModelCatalogEntry> snapshot = new LinkedHashMap<>();
        catalogEntries.forEach((id, item) -> {
            ModelCatalogEntry entry = item.entry;
            ModelCatalogEntry.State state = modelState(id);
            snapshot.put(id, state == entry.state() ? entry : entry.withState(state));
        });
        return Collections.unmodifiableMap(snapshot);
    }

    public static @Nullable ModelCatalogEntry getCatalogEntry(String id) {
        CatalogItem item = catalogEntries.get(id);
        return item == null ? null : item.entry;
    }

    public static List<String> getEnabledCatalogIds() {
        Set<String> disabled = ClientModelBlacklist.disabledModelIds();
        synchronized (catalogEntries) {
            return catalogEntries.keySet().stream().filter(id -> !disabled.contains(id)).sorted().toList();
        }
    }

    public static Set<String> getServerCatalogIds() { return serverCatalogIds; }
    public static boolean hasCatalogEntry(String id) { return catalogEntries.containsKey(id); }
    public static int getCatalogSize() { return catalogEntries.size(); }

    public static ModelCatalogEntry.State modelState(String id) {
        if (ClientModelBlacklist.isDisabled(id)) return ModelCatalogEntry.State.DISCOVERED;
        if (residency.get(id) != null) return ModelCatalogEntry.State.READY;
        ModelTransferProgress transfer = modelTransfer(id);
        if (transfer != null && loads.source(id) == null) {
            return switch (transfer.stage()) {
                case QUEUED -> ModelCatalogEntry.State.QUEUED;
                case RECEIVING, PROCESSING -> ModelCatalogEntry.State.LOADING;
                case UNAVAILABLE -> ModelCatalogEntry.State.FAILED;
            };
        }
        return loads.state(id);
    }

    public static boolean isRemoteModelMissingCache(String id) {
        return serverCatalogIds.contains(id) && loads.source(id) == null;
    }

    public static Map<String, ModelAssembly> getCatalogDisplayModels() {
        return catalogDisplayModels(residency.models());
    }

    /** Stable metadata for listing and search, independent of runtime model installation. */
    public static Map<String, ModelAssembly> getCatalogListModels() {
        return catalogDisplayModels(Map.of());
    }

    private static Map<String, ModelAssembly> catalogDisplayModels(Map<String, ModelAssembly> runtime) {
        Map<String, ModelAssembly> result = new LinkedHashMap<>();
        catalogEntries.forEach((id, item) -> {
            if (ClientModelBlacklist.isDisabled(id)) return;
            ModelAssembly assembly = runtime.get(id);
            result.put(id, assembly == null ? item.display() : assembly);
        });
        ModelAssembly fallback = residency.models().get("default");
        if (fallback != null && !ClientModelBlacklist.isDisabled("default")) result.put("default", fallback);
        return result;
    }

    public static @Nullable ModelAssembly getCatalogListModel(String id) {
        CatalogItem item = catalogEntries.get(id);
        return item == null ? null : item.display();
    }

    public static ModelAssembly getLocalModelContext() {
        runPendingModelCallback();

        ModelAssembly model = localModelContext;
        if (model != null) return model;

        // 触发预加载
        loadDefaultModel();
        runPendingModelCallback();
        model = localModelContext;
        if (model != null) return model;

        Map<String, ModelAssembly> reg = residency.models();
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

    public static ResourceLocation getDefaultTexture() {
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

    public static void clearRetainedModels() { residency.clearRetained(); }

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

    static void receiveRemoteInventory(Set<String> ids, ModelPackData[] packs, RemoteCatalogPublication publication) {
        if (!isRemoteSession(publication.session)) return;
        serverCatalogIds = ids;
        remoteCatalogPublication = publication;
        syncState.startSyncing(ids.size());
        progressDirty = true;
        onModelPacksReceived(packs);
        notifyCatalogUpdated();
    }

    private static void publishRemoteCatalogBatch() {
        if (remoteCatalogPublication == null || !isRemoteSession(remoteCatalogPublication.session)) return;
        var batch = remoteCatalogPublication.take(CATALOG_BATCH_SIZE, preferredModelId(), switchingModelId);
        if (batch == null) return;
        int advanced = batch.skipped();
        LocalPlayer player = Minecraft.getInstance().player;
        String localModel = player == null ? null : PlayerCapability.get(player).map(PlayerCapability::getModelId).orElse(null);
        for (var model : batch.entries()) {
            if (model instanceof RemoteCatalogPublication.Installation source) {
                catalogDirty |= enqueueRemoteModel(source, localModel);
                if (source.advancesProgress()) advanced++;
                continue;
            }
            if (ClientModelBlacklist.isDisabled(model.id())) continue;
            if (!catalogEntries.containsKey(model.id())) {
                putCatalogEntry(new ModelCatalogEntry(model.id(), null, null, model.authorized(), ModelCatalogEntry.State.DISCOVERED));
                catalogDirty = true;
            }
            if (inUse(model.id()) || model.id().equals(localModel)) RemoteModelSync.requestModel(model.id());
        }
        if (!batch.entries().isEmpty()) modelsDirty = true;
        if (syncState.currentState == SyncState.SYNCING) {
            syncState.syncedModels = Math.min(syncState.syncedModels + advanced, syncState.totalModels);
            progressDirty |= advanced > 0;
            syncCompleted = batch.complete();
        }
        if (batch.complete()) finishRequestedSwitch();
    }

    private static boolean enqueueRemoteModel(RemoteCatalogPublication.Installation model, @Nullable String localModel) {
        String modelId = model.id();
        if ("default".equals(modelId) || ClientModelBlacklist.isDisabled(modelId)) return false;
        Source source = new Source(model.cache(), model.info(), model.authorized(), true,
                model.revision() + ':' + model.authorized(), null);
        loads.replaceSource(modelId, source);
        boolean catalogChanged = updateCatalogMetadata(modelId, source, source.modelInfo(), source.isAuth());
        ModelAssembly reused = residency.takeRetained(modelId, source.revision());
        if (reused != null) {
            loads.enqueue(new PendingModel(reused, modelId, loads.generation(), source));
            YesSteveModel.LOGGER.info("[YSM Load] Reused complete model resources: {}", modelId);
            return catalogChanged;
        }
        if (modelId.equals(preferredModelId()) || modelId.equals(switchingModelId) || modelId.equals(localModel))
            requestModel(modelId, ModelLoadPriority.CURRENT);
        else if (usedModels.containsKey(modelId)) requestModel(modelId, ModelLoadPriority.WORLD);
        else if (!previewOwners.isEmpty() && previewOwners.values().stream().anyMatch(ids -> ids.contains(modelId)))
            requestModel(modelId, ModelLoadPriority.PREVIEW);
        return catalogChanged;
    }

    static void remoteSyncFailed(long session, Component error) {
        if (!isRemoteSession(session)) return;
        forEachGuiWidget(widget -> widget.onSyncMessage(error));
        if (Minecraft.getInstance().player != null) Minecraft.getInstance().player.sendSystemMessage(error);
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
        Map<String, ModelPackData> prepared = ClientModelResidency.preparePacks(packDataArr);
        long session = currentSession();
        Minecraft.getInstance().execute(() -> {
            if (currentSession() != session) ClientModelResidency.discardPreparedPacks(prepared);
            else {
                residency.installPacks(prepared);
                notifyCatalogUpdated();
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
        processModelData(parsedBundle, modelId, isPrimary, isAuth, loads.generation());
    }

    private static void processModelData(@Nullable ClientModelInfo parsedBundle, String modelId, boolean isPrimary, boolean isAuth, int generation) {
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
                runtimeModel.setEstimatedRetainedBytes(ClientModelResidency.estimateRetainedBytes(runtimeModel, parsedBundle));
                if (!loads.isCurrent(modelId, null, generation)) {
                    Minecraft.getInstance().execute(() -> residency.release(runtimeModel));
                    return;
                }
                prepareBaseTexture(runtimeModel, modelId);
                loads.enqueue(new PendingModel(runtimeModel, modelId, generation));
                if (isPrimary) {
                    localModelContext = runtimeModel;

                    Minecraft.getInstance().execute(() -> {
                        defaultTexture = UploadManager.getOrCreateLocatable(runtimeModel.getAnimationBundle().getTextures().getValueAt(0), true);
                    });
                    return;
                }
            } catch (Exception e) {
                if (isPrimary) throw e;
                YesSteveModel.LOGGER.error(
                        new StringFormattedMessage("Failed to process {}", modelId), e);
                return;
            }
        }
        Minecraft.getInstance().execute(() -> {
            if (generation == loads.generation() && ClientOnlyMode.isActive() && syncState.currentState == SyncState.SYNCING) {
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
        ClientModelResidency.prepareBaseTexture(assembly,
                !"default".equals(modelId) && modelId.equals(preferredModelId()) ? selectedTexture(modelId) : null);
    }

    public static void flushPendingModels() {
        // The client tick is the only installation point, even during a catalog transfer.
        applyDisabledModelChanges(List.of());
        publishRemoteCatalogBatch();
        installPendingModels();
        publishModelChanges();
    }

    private static void installPendingModels() {
        if (loads.pendingCount() == 0) return;
        ClientModelResidency.Installation installation = null;
        Map<String, ModelLoadPriority> fullRequests = new HashMap<>();
        long started = System.nanoTime();
        for (int count = 0; count < INSTALLATIONS_PER_TICK; count++) {
            if (count > 0 && System.nanoTime() - started >= INSTALL_BUDGET_NANOS) break;
            PendingModel pending = loads.poll(preferredModelId(), switchingModelId);
            if (pending == null) break;
            if (!loads.isCurrent(pending)) {
                loads.complete(pending);
                if (!pending.preparesResidentModel()) residency.release(pending.assembly());
                continue;
            }
            modelsDirty = true;
            if (pending.preparesResidentModel()) {
                loads.complete(pending);
                continue;
            }
            if (installation == null) installation = residency.beginInstallation();
            installation.install(pending.modelId(), pending.assembly(), loads.revision(pending));
            loads.complete(pending);
            Request request = pending.request();
            if (request != null) {
                var info = pending.assembly().getModelData();
                var source = pending.source();
                metadataDirty |= updateCatalogMetadata(pending.modelId(), source.local() == null ? source : source.local(),
                        info, source.isAuth());
                prioritizeTexture(pending.assembly(), pending.modelId(), request.priority);
                YesSteveModel.LOGGER.info("[YSM Load] {}: assembly installed after {}ms (Molang fully prepared: {})",
                        pending.modelId(), elapsedMillis(request.started), pending.assembly().hasPreparedMolang());
            } else if (inUse(pending.modelId())) {
                String id = pending.modelId();
                prioritizeTexture(pending.assembly(), id, id.equals(preferredModelId()) || id.equals(switchingModelId)
                        ? ModelLoadPriority.CURRENT : ModelLoadPriority.WORLD);
            }
            if (!pending.assembly().hasPreparedMolang()) {
                String id = pending.modelId();
                if (id.equals(preferredModelId()) || id.equals(switchingModelId)) fullRequests.put(id, ModelLoadPriority.CURRENT);
                else if (inUse(id)) fullRequests.put(id, ModelLoadPriority.WORLD);
                else if (request != null && request.priority != ModelLoadPriority.PREVIEW) fullRequests.put(id, request.priority);
            }
        }
        if (installation != null) installation.finish(inUseModelIds(), loads.requestedIds());
        fullRequests.forEach(ClientModelManager::requestModel);
        finishRequestedSwitch();
    }

    public static void requestModel(String modelId, ModelLoadPriority priority) {
        if (modelId == null || "default".equals(modelId) || ClientModelBlacklist.isDisabled(modelId)) return;
        Source source = loads.source(modelId);
        if (source == null && catalogEntries.containsKey(modelId) && !ClientOnlyMode.isActive()) {
            RemoteModelSync.requestModel(modelId);
            return;
        }
        if (source == null || loads.failed(modelId, source)) return;
        ModelAssembly loaded = residency.get(modelId);
        if (loaded != null) {
            if (priority.ordinal() <= ModelLoadPriority.WORLD.ordinal()) {
                residency.touch(modelId);
                prioritizeTexture(loaded, modelId, priority);
            }
            if (priority == ModelLoadPriority.PREVIEW || loaded.hasPreparedMolang()) return;
        }
        loads.request(modelId, priority, preferredTexture(modelId), loaded);
    }

    public static String preferredModelId() {
        return ClientOnlyMode.isActive() ? ClientOnlySelection.getModelId() : confirmedModelId;
    }

    private static String selectedTexture(String id) {
        if (id.equals(switchingModelId)) return switchingTexture;
        return ClientOnlyMode.isActive() ? ClientOnlySelection.getTextureId() : confirmedTexture;
    }

    // Consult world selections on the client thread, including when a remote download finishes later.
    private static String preferredTexture(String id) {
        if (id.equals(switchingModelId) || id.equals(preferredModelId())) return selectedTexture(id);
        ModelUse use = usedModels.get(id);
        return use != null ? use.texture : null;
    }

    private static void prioritizeTexture(ModelAssembly model, String id, ModelLoadPriority priority) {
        String texture = preferredTexture(id);
        var skins = model.getAnimationBundle().getTextures();
        // A stale equipped name falls back to the first skin. Gallery switches use the declared default.
        if (texture != null && !id.equals(switchingModelId) && !skins.containsKey(texture)) texture = skins.getKeyAt(0);
        ClientModelResidency.prioritize(model, texture, priority.ordinal());
    }

    private static final class ModelUse {
        long lastUsed;
        @Nullable String texture;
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
        ModelUse use = usedModels.computeIfAbsent(id, ignored -> new ModelUse());
        use.lastUsed = System.nanoTime();
        // Vehicles and projectiles also request their owner's assembly without selecting a skin.
        if (texture != null) use.texture = texture;
        requestModel(id, localPlayer ? ModelLoadPriority.CURRENT : ModelLoadPriority.WORLD);
    }

    public static void requestLocalPlayerModel() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        PlayerCapability.get(player).ifPresent(cap -> {
            String modelId = cap.getModelId();
            if (ClientModelBlacklist.isDisabled(modelId)) return;
            // The renderer may still be showing the fallback while the selected skin uploads.
            String texture = cap.currentTextureName;
            Source source = loads.source(modelId);
            String revision = source == null ? null : source.revision();
            if (Objects.equals(lastRequestedLocalModelId, modelId)
                    && Objects.equals(lastRequestedLocalTexture, texture)
                    && Objects.equals(lastRequestedLocalRevision, revision)) return;
            requestUsedModel(modelId, true, texture);
            lastRequestedLocalModelId = modelId;
            lastRequestedLocalTexture = texture;
            lastRequestedLocalRevision = revision;
        });
    }

    public static void expireUnusedRequests() {
        long now = System.nanoTime();
        usedModels.values().removeIf(use -> now - use.lastUsed > TimeUnit.SECONDS.toNanos(2));
        loads.requestedAt(ModelLoadPriority.WORLD, ModelLoadPriority.PREVIEW).forEach(ClientModelManager::cancelUnusedRequest);
    }

    public static void setPreviewRequests(Object owner, Set<String> ids) {
        Set<String> old = previewOwners.get(owner);
        if (ids.isEmpty()) previewOwners.remove(owner);
        else if (!ids.equals(old)) previewOwners.put(owner, Set.copyOf(ids));
        if (old != null) for (String id : old) if (!ids.contains(id)) cancelUnusedRequest(id);
        for (String id : ids) requestModel(id, ModelLoadPriority.PREVIEW);
    }

    private static boolean inUse(String id) {
        ModelUse use = usedModels.get(id);
        return id.equals(preferredModelId()) || id.equals(switchingModelId)
                || use != null && System.nanoTime() - use.lastUsed < TimeUnit.SECONDS.toNanos(2);
    }

    private static void cancelUnusedRequest(String id) {
        ModelLoadPriority priority = loads.priority(id);
        if (priority == null || priority == ModelLoadPriority.BACKGROUND || inUse(id)
                || previewOwners.values().stream().anyMatch(ids -> ids.contains(id))) return;
        loads.cancel(id);
    }

    /** Selecting a placeholder keeps authorization and server confirmation on the normal path. */
    public static void selectModel(String id, @Nullable String texture) {
        if (ClientModelBlacklist.isDisabled(id) || modelState(id) == ModelCatalogEntry.State.FAILED) return;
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
        Source source = loads.source(switchingModelId);
        if (ClientModelBlacklist.isDisabled(switchingModelId) || modelState(switchingModelId) == ModelCatalogEntry.State.FAILED
                || source != null && loads.failed(switchingModelId, source)) {
            switchingModelId = null;
            switchingTexture = null;
            return;
        }
        ModelAssembly assembly = residency.get(switchingModelId);
        if (assembly == null || !assembly.hasPreparedMolang()) return;
        String id = switchingModelId;
        var textures = assembly.getAnimationBundle().getTextures();
        String texture = textures.containsKey(switchingTexture) ? switchingTexture : assembly.getAnimationBundle().getDefaultTextureName();
        switchingModelId = null;
        switchingTexture = null;
        if (ClientOnlyMode.isActive()) {
            ClientOnlySelection.save(id, texture);
            applyClientOnlySelection();
        } else NetworkHandler.sendToServer(new com.elfmcys.yesstevemodel.network.message.C2SRequestSwitchModelPacket(id, texture));
    }

    private static void onModelLoadFailed(String modelId, Source source) {
        finishRequestedSwitch();
        Component message = Component.literal(source.alwaysLazy()
                ? "服务器模型加载失败：" + modelId + "。将在下次模型同步时重试，请查看日志。"
                : "本地模型加载失败：" + modelId + "。请重新加载本地模型以重建缓存，并查看日志。");
        forEachGuiWidget(widget -> widget.onSyncMessage(message));
        if (Minecraft.getInstance().player != null) Minecraft.getInstance().player.sendSystemMessage(message);
    }

    public static void onModelsDisabled(Collection<String> modelIds) {
        if (!modelIds.isEmpty()) applyDisabledModelChanges(List.of());
    }

    public static void onModelsEnabled(Collection<String> modelIds) {
        // Enabling a legacy builtin rule may leave the configured ID set unchanged.
        applyDisabledModelChanges(modelIds);
    }

    // GUI saves apply immediately. File watcher callbacks only publish a snapshot, consumed on the client tick.
    private static void applyDisabledModelChanges(Collection<String> restored) {
        Set<String> current = ClientModelBlacklist.disabledModelIds();
        if (current == appliedDisabledIds && restored.isEmpty()) return;
        Set<String> disabled = new HashSet<>(current);
        disabled.removeAll(appliedDisabledIds);
        Set<String> enabled = new LinkedHashSet<>(appliedDisabledIds);
        enabled.addAll(restored);
        enabled.removeAll(current);
        appliedDisabledIds = current;
        if (disabled.isEmpty() && enabled.isEmpty()) return;

        if (!disabled.isEmpty()) {
            if (disabled.contains(requestedParsedModelId)) clearParsedModelRequest();
            if (disabled.contains(switchingModelId)) {
                switchingModelId = null;
                switchingTexture = null;
            }
            if (disabled.contains(lastRequestedLocalModelId)) lastRequestedLocalModelId = null;
            for (String id : disabled) {
                loads.disable(id);
                usedModels.remove(id);
            }
            residency.removeDisabled(disabled);
            RemoteModelSync.onModelsDisabled(disabled);
        }
        if (!enabled.isEmpty()) restoreEnabledModels(enabled);
        notifyCatalogUpdated();
        modelsDirty = true;
        reloadIntegratedModelCatalog();
    }

    private static void reloadIntegratedModelCatalog() {
        var server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) return;
        server.execute(() -> {
            if (dev.architectury.utils.GameInstance.getServer() != server) return;
            ServerModelManager.reloadModels(server, true, result -> {
                if (result.isSuccess()) return;
                Minecraft.getInstance().execute(() -> {
                    var client = Minecraft.getInstance();
                    if (client.getSingleplayerServer() != server) return;
                    YesSteveModel.LOGGER.error("[YSM] Integrated server model reload failed after saving disabled models");
                    Component message = Component.translatable("gui.yes_steve_model.config.model_blacklist.reload_failed");
                    if (client.player != null) client.player.sendSystemMessage(message);
                    forEachGuiWidget(widget -> widget.onSyncMessage(message));
                });
            });
        });
    }

    private static void restoreEnabledModels(Collection<String> modelIds) {
        GalleryThumbnails.deletePersisted(modelIds);
        Set<String> missing = new LinkedHashSet<>();
        for (String id : modelIds) {
            if (ClientModelBlacklist.isDisabled(id)) continue;
            if (loads.source(id) == null) missing.add(id);
        }
        if (!missing.isEmpty()) {
            if (ClientOnlyMode.isActive()) restoreLocalModelSources(missing);
            else if (Minecraft.getInstance().getSingleplayerServer() == null) RemoteModelSync.onModelsEnabled(missing);
        }
    }

    private static void restoreLocalModelSources(Set<String> ids) {
        long session = currentSession();
        executeCatalogTask(() -> {
            if (session != currentSession()) return;
            try {
                loads.flushMetadata();
                var entries = LocalModelRepository.discoverEnabledModels(ids);
                Minecraft.getInstance().execute(() -> {
                    if (session != currentSession() || !ClientOnlyMode.isActive()) return;
                    Map<String, CatalogItem> batch = new LinkedHashMap<>();
                    entries.values().forEach(entry -> installDiscoveredEntry(entry, batch));
                    catalogEntries.putAll(batch);
                    applyClientOnlySelection();
                    if (!batch.isEmpty()) notifyCatalogUpdated();
                    modelsDirty = true;
                });
            } catch (Exception error) {
                YesSteveModel.LOGGER.error("[YSM] Failed to rediscover enabled models {}", ids, error);
            }
        });
    }

    private static Set<String> inUseModelIds() {
        Set<String> protectedIds = new HashSet<>();
        String preferred = preferredModelId();
        if (preferred != null) protectedIds.add(preferred);
        if (switchingModelId != null) protectedIds.add(switchingModelId);
        for (String id : usedModels.keySet()) if (inUse(id)) protectedIds.add(id);
        previewOwners.values().forEach(protectedIds::addAll);
        return protectedIds;
    }

    private static final class CatalogItem {
        final ModelCatalogEntry entry;
        private volatile CatalogDisplayModel display;

        CatalogItem(ModelCatalogEntry entry) { this(entry, null); }

        CatalogItem(ModelCatalogEntry entry, @Nullable CatalogDisplayModel display) {
            this.entry = entry;
            this.display = display;
        }

        synchronized ModelAssembly display() {
            if (display == null) display = new CatalogDisplayModel(entry);
            return display;
        }
    }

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
        return loads.pendingCount();
    }

    public static long currentModelLoadStartedNanos() {
        String id = switchingModelId != null ? switchingModelId : preferredModelId();
        return id == null ? 0L : loads.startedNanos(id);
    }

    public static boolean isModelPending(String modelId) {
        return !ClientModelBlacklist.isDisabled(modelId)
                && catalogEntries.containsKey(modelId) && !residency.models().containsKey(modelId);
    }

    public static String remoteSyncProgressStatus() {
        return RemoteModelSync.progressStatus();
    }

    public static @Nullable ModelTransferProgress currentTransfer() {
        return RemoteModelSync.currentTransfer();
    }

    public static RemoteSyncProgress remoteSyncProgress() {
        return RemoteModelSync.syncProgress();
    }

    public static @Nullable ModelTransferProgress modelTransfer(String id) {
        return RemoteModelSync.transferFor(id);
    }

    public record RemoteSyncProgress(long session, int totalModels, int pendingModels, double receivingModels) {
        public int syncedModels() {
            return totalModels - pendingModels;
        }

        public float fraction() {
            if (totalModels == 0) return 0.0f;
            if (pendingModels == 0) return 1.0f;
            return (float) Math.clamp((syncedModels() + receivingModels) / totalModels, 0.0, Math.nextDown(1.0f));
        }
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
