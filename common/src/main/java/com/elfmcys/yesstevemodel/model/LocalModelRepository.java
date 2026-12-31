package com.elfmcys.yesstevemodel.model;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.config.ModelFolders;
import com.elfmcys.yesstevemodel.model.cache.BuiltinModelSource;
import com.elfmcys.yesstevemodel.model.cache.ModelCatalogStore;
import com.elfmcys.yesstevemodel.model.cache.ModelPackMetadata;
import com.elfmcys.yesstevemodel.model.cache.ModelSourceTraversal;
import com.elfmcys.yesstevemodel.model.cache.ModelSourceTraversal.ModelSource;
import com.elfmcys.yesstevemodel.model.format.ServerModelData;
import com.elfmcys.yesstevemodel.model.format.ServerModelInfo;
import com.elfmcys.yesstevemodel.resource.YSMBinaryDeserializer;
import com.elfmcys.yesstevemodel.model.cache.ModelCacheStore;
import com.elfmcys.yesstevemodel.model.cache.ModelMetadataSnapshot;
import com.elfmcys.yesstevemodel.model.cache.ParsedModelHandoff;
import com.elfmcys.yesstevemodel.model.cache.ModelSourceScanner.SourceSnapshot;
import static com.elfmcys.yesstevemodel.model.cache.ModelSourceScanner.*;
import com.elfmcys.yesstevemodel.resource.YSMBinarySerializer;
import com.elfmcys.yesstevemodel.resource.YSMFolderDeserializer;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.google.common.collect.Maps;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import com.elfmcys.yesstevemodel.legacy.YesModelUtils;
import com.elfmcys.yesstevemodel.security.YSMByteBuf;
import com.elfmcys.yesstevemodel.security.YsmCrypt;

import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

public final class LocalModelRepository {
    /**
     * 配置相关文件夹
     */
    public static final Path FOLDER = ModelFolders.CONFIG;

    /**
     * 自定义模型所放置的文件夹
     */
    public static final Path CUSTOM = ModelFolders.INSTANCE;
    public static final Path EXPORT = FOLDER.resolve("export");

    /**
     * 生成缓存文件的文件夹
     */
    public static final Path CACHE = ModelFolders.CACHE;
    public static final Path CACHE_INDEX_FILE = CACHE.resolve("local_index");
    public static final Path CACHE_CATALOG_FILE = CACHE.resolve("local_catalog.json");
    public static final Path CACHE_LOCAL = CACHE.resolve("local");
    public static final Path CACHE_INTERNAL = CACHE.resolve("internal").resolve("v1");
    public static final ModelCacheStore CACHE_STORE = new ModelCacheStore(CACHE_INTERNAL);

    /**
     * 模型名称 -> 模型额外信息缓存
     * Local metadata used to populate the model selector.
     */
    private static Map<String, ServerModelData> CACHE_NAME_INFO = Maps.newHashMap();



    
    private static final Map<String, LocalPackData> packs = new ConcurrentHashMap<>();
    public static byte[] cacheKey;
    private static volatile boolean initialized = false;
    private static volatile String loadedSourceState;
    private static final Gson GSON = new Gson();
    private static final int CATALOG_VERSION = 3;
    private static final ModelCatalogStore<CatalogFile> catalogStore =
            new ModelCatalogStore<>(CACHE_CATALOG_FILE, CATALOG_VERSION, CatalogFile.class);
    private static final Map<String, ResolvedSource> pendingResolved = new LinkedHashMap<>();
    private static final ParsedModelHandoff parsedModelHandoff = new ParsedModelHandoff(
            Math.min(256L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 8));

    /** Builtin Paths borrow the loader filesystem; nested archive entries are reopened on demand. */
    public record DiscoveredSource(String id, String group, Path file, @Nullable String archiveEntry,
                                   boolean binary, long generation, boolean forceValidation,
                                   @Nullable BuiltinModelSource builtin,
                                   @Nullable ArchiveSnapshot archive) implements ModelCatalogEntry.Source {
        public DiscoveredSource(String id, String group, Path file, @Nullable String archiveEntry,
                                boolean binary, long generation, boolean forceValidation, @Nullable BuiltinModelSource builtin) {
            this(id, group, file, archiveEntry, binary, generation, forceValidation, builtin, null);
        }
        public DiscoveredSource(String id, String group, Path file, @Nullable String archiveEntry,
                                boolean binary, long generation, boolean forceValidation) {
            this(id, group, file, archiveEntry, binary, generation, forceValidation, null);
        }
    }
    public record ResolvedSource(DiscoveredSource source, CachedModelSource cached,
                                 @Nullable CachedModelMetadata metadata) {
        public boolean needsCatalogWrite() { return metadata != null; }
    }
    private static final java.util.concurrent.atomic.AtomicLong discoveryGeneration = new java.util.concurrent.atomic.AtomicLong();
    private static volatile Map<String, ModelCatalogEntry> discoveredCatalog = Map.of();
    private static volatile Set<String> localModelIds = Set.of();

    public static Map<String, ModelCatalogEntry> getDiscoveredCatalog() { return discoveredCatalog; }
    public static Set<String> getLocalModelIds() { return localModelIds; }

    /** Enumeration only: no hashes, decryption, model deserialization or cache generation. */
    public static Map<String, ModelCatalogEntry> discoverModels(boolean force, @Nullable String selected,
                                                               Consumer<ModelCatalogEntry> selectedFound) throws IOException {
        return discoverModels(force, selected, selectedFound, null);
    }

    public static Map<String, ModelCatalogEntry> discoverEnabledModels(Set<String> ids) throws IOException {
        return discoverModels(false, null, entry -> {}, ids);
    }

    private static Map<String, ModelCatalogEntry> discoverModels(boolean force, @Nullable String selected,
            Consumer<ModelCatalogEntry> selectedFound, @Nullable Set<String> requestedIds) throws IOException {
        long generation = discoveryGeneration.incrementAndGet();
        Map<String, ModelCatalogEntry> result = new LinkedHashMap<>();
        Map<Path, ArchiveSnapshot> archives = new HashMap<>();
        Set<String> discoveredKeys = new HashSet<>();
        Set<String> localIds = new HashSet<>();
        Set<String> disabledIds = GeneralConfig.disabledModelIds();
        CatalogFile metadata;
        synchronized (LocalModelRepository.class) { metadata = readCatalog(); }
        boolean complete = true;
        boolean selectedPublished = false;
        BuiltinModelSource builtins = BuiltinModelSource.open(FOLDER, force);
        if (requestedIds == null) packs.clear();
        List<Path> roots = new ArrayList<>(ModelFolders.roots());
        roots.add(builtins.root());
        for (Path root : roots) {
            BuiltinModelSource builtin = root.equals(builtins.root()) ? builtins : null;
            String group = builtin == null ? "custom" : "built";
            // Finish higher-priority archives before releasing a direct selection from this root.
            if (!selectedPublished && selected != null && !disabledIds.contains(selected)) {
                Path path = root.resolve(selected).normalize();
                if (path.startsWith(root) && (builtin == null || builtin.allows(path))
                        && (Files.isRegularFile(path) && selected.endsWith(".ysm") || isModelDirectory(path))) {
                    var entry = discovered(new DiscoveredSource(selected, group, path, null,
                            selected.endsWith(".ysm"), generation, force, builtin), metadata);
                    result.put(selected, entry);
                    selectedFound.accept(entry);
                    selectedPublished = true;
                }
            }
            SourceScan scan = builtin == null ? new SourceScan() : builtin.scan();
            complete &= ModelSourceTraversal.walk(root, scan, path -> builtin == null || builtin.allows(path),
                    new ModelSourceTraversal.Visitor() {
                        @Override
                        public void model(ModelSource source) {
                            if (requestedIds != null && !requestedIds.contains(source.id())) return;
                            if (builtin != null && localIds.contains(source.id())) return;
                            if (builtin == null) localIds.add(source.id());
                            discoveredKeys.add(catalogKey(group, source.id()));
                            if (disabledIds.contains(source.id())) return;
                            ArchiveSnapshot archive = builtin == null && source.archiveEntry() != null
                                    ? archives.computeIfAbsent(source.sourceFile(), ignored -> new ArchiveSnapshot()) : null;
                            result.computeIfAbsent(source.id(), id -> discovered(new DiscoveredSource(id, group,
                                    source.sourceFile(), source.archiveEntry(), source.binary(), generation, force, builtin, archive), metadata));
                        }

                        @Override
                        public void pack(Path directory, String folderPath) {
                            if (requestedIds == null && !packs.containsKey(folderPath)) readPack(directory, folderPath);
                        }

                        @Override
                        public void failed(Path source, Exception error) {
                            YesSteveModel.LOGGER.warn("[YSM] Cannot discover model source {}", source, error);
                        }
                    });
            if (!selectedPublished && selected != null && result.containsKey(selected)) {
                selectedFound.accept(result.get(selected));
                selectedPublished = true;
            }
        }
        if (requestedIds != null) {
            var merged = new LinkedHashMap<>(discoveredCatalog);
            merged.putAll(result);
            discoveredCatalog = Collections.unmodifiableMap(merged);
            return result;
        }
        localModelIds = Set.copyOf(localIds);
        discoveredCatalog = Collections.unmodifiableMap(result);
        if (complete) collectUnusedCaches(discoveredKeys);
        return discoveredCatalog;
    }

    private static boolean isModelDirectory(Path path) {
        return Files.isRegularFile(path.resolve("ysm.json"))
                || Files.isRegularFile(path.resolve("main.json")) && Files.isRegularFile(path.resolve("arm.json"));
    }

    private static ModelCatalogEntry discovered(DiscoveredSource source, CatalogFile metadata) {
        CachedModelMetadata previous = metadata.models.get(catalogKey(source.group(), source.id()));
        ServerModelInfo info = null;
        if (previous != null && previous.source != null && sourceIdentity(source.file()).equals(previous.source.path)) {
            try { info = previous.restore(); }
            catch (IllegalArgumentException invalidMetadata) {
                YesSteveModel.LOGGER.debug("[YSM] Metadata will be rebuilt on request: {}", source.id());
            }
        }
        return new ModelCatalogEntry(source.id(), source, info, false, ModelCatalogEntry.State.DISCOVERED);
    }

    /** The worker returns its own metadata for the catalog worker to validate and stage. */
    public static ResolvedSource resolveSource(DiscoveredSource source) throws Exception {
        return resolveSource(source, null, false);
    }

    /** Request workers validate the cache while reading it. A retry bypasses only the damaged object. */
    public static ResolvedSource resolveSource(DiscoveredSource source, @Nullable ParsedModelHandoff handoff,
                                               boolean rebuild) throws Exception {
        checkModelEnabled(source.id());
        long started = System.nanoTime();
        ModelLoadCheckpoint.check();
        CachedModelMetadata previous;
        synchronized (LocalModelRepository.class) {
            String key = catalogKey(source.group(), source.id());
            ResolvedSource pending = pendingResolved.get(key);
            var cached = pending != null && pending.source().equals(source) ? pending.metadata() : readCatalog().models.get(key);
            previous = cached == null ? null : cached.copy();
        }
        SourceSnapshot prior = previous == null ? null : previous.source;
        SourceScan scan = null;
        SourceSnapshot snapshot;
        if (source.builtin() != null) {
            scan = source.builtin().scan();
            snapshot = source.builtin().snapshot(source.file(), prior);
        } else if (source.archive() != null) {
            snapshot = source.archive().resolve(source.file(), prior, source.forceValidation());
        } else {
            scan = source.forceValidation() ? new SourceScan(source.file()) : new SourceScan();
            snapshot = snapshot(source.file(), prior, scan);
        }
        long snapshotReady = System.nanoTime();
        ModelLoadProfiler.duration("source snapshot/hash", started, snapshotReady);
        if (!Files.exists(source.file())) throw new NoSuchFileException(source.file().toString());
        ServerModelData data = rebuild ? null : restoreCachedModel(source.id(), previous, snapshot, false, new HashSet<>());
        if (data != null) {
            try {
                if (handoff == null) CACHE_STORE.verify(cacheReference(previous));
                long verified = System.nanoTime();
                ModelLoadProfiler.duration("existing cache lookup", snapshotReady, verified);
                YesSteveModel.LOGGER.info("[YSM Load] {} source stages: snapshot={}ms, cacheLookup={}ms, cacheHit=true",
                        source.id(), (snapshotReady - started) / 1_000_000, (verified - snapshotReady) / 1_000_000);
                boolean changed = !sameSnapshot(previous.source, snapshot);
                previous.source = snapshot;
                return new ResolvedSource(source, describeCachedModel(data, previous), changed ? previous : null);
            } catch (CancellationException cancelled) { throw cancelled; }
            catch (Exception invalidCache) {
                YesSteveModel.LOGGER.debug("[YSM] Rebuilding damaged cache: {}", source.id(), invalidCache);
            }
        }
        ModelLoadCheckpoint.check();
        long parsing = System.nanoTime();
        checkModelEnabled(source.id());
        RawYsmModel raw;
        if (source.archiveEntry() == null) raw = parseSource(source.file(), source.binary(), scan);
        else try (FileSystem fs = ModelSourceTraversal.openArchive(source.file())) {
            raw = parseSource(fs.getPath(source.archiveEntry()), source.binary(), null);
        }
        long parsed = System.nanoTime();
        ModelLoadProfiler.duration("source read/parse", parsing, parsed);
        ModelLoadCheckpoint.check();
        checkModelEnabled(source.id());
        LocalModelValidator.validate(raw);
        long validated = System.nanoTime();
        CachedModelFile processed = processAndCacheModel(source.id(), raw, false, new HashSet<>(), handoff, rebuild);
        long cached = System.nanoTime();
        ModelLoadProfiler.duration("source validation", parsed, validated);
        ModelLoadProfiler.duration("cache serialization/compression/persistence", validated, cached);
        if (processed == null) throw new IOException("Could not cache model " + source.id());
        CachedModelMetadata metadata = createCachedMetadata(processed, snapshot);
        long described = System.nanoTime();
        ModelLoadProfiler.duration("source metadata", cached, described);
        YesSteveModel.LOGGER.info("[YSM Load] {} source stages: snapshot={}ms, parse/cachePrepare={}ms, validate={}ms, cachePersist={}ms, metadata={}ms, cacheHit=false",
                source.id(), (snapshotReady - started) / 1_000_000, (parsed - parsing) / 1_000_000,
                (validated - parsed) / 1_000_000, (cached - validated) / 1_000_000, (described - cached) / 1_000_000);
        return new ResolvedSource(source, describeCachedModel(processed.data(), metadata), metadata);
    }

    private static RawYsmModel parseSource(Path path, boolean binary, @Nullable SourceScan scan) throws Exception {
        if (!binary) try (var reader = new YSMFolderDeserializer(path, scan == null ? null : scan.folderResources(path))) {
            return reader.deserialize();
        }
        long readStarted = System.nanoTime();
        try (var input = ModelCacheStore.readInput(path)) {
            return parseBinarySource(path, input.data(), readStarted);
        }
    }

    private static RawYsmModel parseBinarySource(Path path, byte[] bytes, long readStarted) throws Exception {
        ModelLoadProfiler.duration("encrypted source read", readStarted, System.nanoTime());
        int version = YesModelUtils.getYsmCryptoVersion(bytes);
        if (version == -1) throw new IOException("Unknown YSM crypto version: " + path);
        if (version == 1 || version == 2) {
            try (YSMFolderDeserializer reader = new YSMFolderDeserializer(YesModelUtils.input(bytes))) { return reader.deserialize(); }
        }
        long decryptStarted = System.nanoTime();
        try (var decrypted = YsmCrypt.decryptYsmFileLeased(bytes)) {
            long decompressed = System.nanoTime();
            ModelLoadProfiler.duration("source decryption/decompression", decryptStarted, decompressed);
            ModelLoadProfiler.detail("decompressedSource=" + decrypted.data().length + " bytes");
            try (YSMBinaryDeserializer reader = new YSMBinaryDeserializer(decrypted.data())) {
                RawYsmModel raw = reader.deserializeKeepOpen();
                reader.parseYSMFooter(raw);
                ModelLoadProfiler.duration("source binary/footer parsing (Java)", decompressed, System.nanoTime());
                return raw;
            }
        }
    }

    public static synchronized boolean stageResolved(ResolvedSource resolved) {
        if (resolved.metadata() == null || !canPublish(resolved.source(), discoveredCatalog)) return false;
        DiscoveredSource source = resolved.source();
        pendingResolved.put(catalogKey(source.group(), source.id()), resolved);
        return true;
    }

    public static synchronized void publishResolved() throws IOException {
        Map<String, ModelCatalogEntry> inventory = discoveredCatalog;
        pendingResolved.values().removeIf(resolved -> !canPublish(resolved.source(), inventory));
        if (pendingResolved.isEmpty()) return;
        CatalogFile next = new CatalogFile();
        next.models.putAll(readCatalog().models);
        pendingResolved.forEach((key, resolved) -> next.models.put(key, resolved.metadata()));
        writeCatalog(next);
        pendingResolved.clear();
    }

    private static boolean canPublish(DiscoveredSource source, Map<String, ModelCatalogEntry> inventory) {
        ModelCatalogEntry entry = inventory.get(source.id());
        return entry != null && entry.source().equals(source) && !GeneralConfig.isModelDisabled(source.id());
    }

    public static void collectUnusedCaches() { collectUnusedCaches(null); }

    private static synchronized void collectUnusedCaches(@Nullable Set<String> discoveredKeys) {
        try {
            CatalogFile catalog = readCatalogForCleanup();
            if (discoveredKeys != null && catalog.models.keySet().retainAll(discoveredKeys)) writeCatalog(catalog);
            List<ModelCacheStore.Reference> sources = new ArrayList<>();
            for (CachedModelMetadata metadata : catalog.models.values()) {
                ModelCacheStore.Reference reference = cacheReference(metadata);
                if (reference == null) throw new IOException("Local cache reference cannot be resolved");
                sources.add(reference);
            }
            int removed = CACHE_STORE.collectUnused(sources, CACHE_LOCAL);
            if (removed > 0) YesSteveModel.LOGGER.info("[YSM] Reclaimed {} unused model cache files", removed);
        } catch (Exception error) {
            YesSteveModel.LOGGER.warn("[YSM] Could not collect unused model caches", error);
        }
    }

    private static CatalogFile readCatalogForCleanup() throws IOException {
        CatalogFile catalog = catalogStore.readFresh();
        return catalog == null ? new CatalogFile() : catalog;
    }

    public static void requestParsedModel(@Nullable String modelId) { parsedModelHandoff.request(modelId); }
    public static void clearParsedModelRequest() { parsedModelHandoff.clear(); }
    @Nullable
    public static RawYsmModel takeParsedModel(String modelId, ModelCacheStore.Reference source) {
        return parsedModelHandoff.take(modelId, source);
    }

    public static class LocalPackData extends ModelPackMetadata {}

    private static class CatalogFile {
        int version = CATALOG_VERSION;
        Map<String, CachedModelMetadata> models = new LinkedHashMap<>();
    }

    private static class CachedModelMetadata extends ModelCatalogMetadata {
        SourceSnapshot source;
        long cacheSize;
        long cacheModified;
        transient boolean changed;
        String cacheObject;

        CachedModelMetadata copy() {
            CachedModelMetadata result = ModelMetadataSnapshot.copyInto(this, new CachedModelMetadata());
            if (source != null) {
                result.source = new SourceSnapshot();
                result.source.path = source.path;
                result.source.fingerprint = source.fingerprint;
                result.source.files = source.files == null ? null : new LinkedHashMap<>();
                if (source.files != null) source.files.forEach((name, state) -> {
                    SourceFileState copy = null;
                    if (state != null) {
                        copy = new SourceFileState();
                        copy.size = state.size;
                        copy.modified = state.modified;
                        copy.sha256 = state.sha256;
                    }
                    result.source.files.put(name, copy);
                });
            }
            result.auth = auth;
            result.customSkinModel = customSkinModel;
            result.animations = animations == null ? null : new LinkedHashMap<>();
            if (animations != null) animations.forEach((name, tracks) ->
                    result.animations.put(name, tracks == null ? null : tracks.clone()));
            result.textures = textures == null ? null : textures.clone();
            result.projectiles = copyRows(projectiles);
            result.vehicles = copyRows(vehicles);
            result.cacheSize = cacheSize;
            result.cacheModified = cacheModified;
            result.cacheObject = cacheObject;
            // The worker rebuilds its own transient restored model and change tracking.
            return result;
        }

        private static String[][] copyRows(String[][] source) {
            if (source == null) return null;
            String[][] result = source.clone();
            for (int index = 0; index < result.length; index++)
                if (result[index] != null) result[index] = result[index].clone();
            return result;
        }
    }

    public static void reloadPacks() throws IOException {
        initialized = false;
        loadedSourceState = null;
        CACHE_NAME_INFO = Maps.newHashMap();

        createFolder(FOLDER);
        createFolder(CUSTOM);
        createFolder(EXPORT);

        createFolder(CACHE);
        createFolder(CACHE_LOCAL);

        BuiltinModelSource.initialize(FOLDER);

        // New internal objects are not encrypted. Keep an existing key only for legacy reads.
        cacheKey = readLegacyCacheKey();
    }

    @Nullable
    private static byte[] readLegacyCacheKey() {
        if (!Files.isRegularFile(CACHE_INDEX_FILE)) return null;
        try {
            JsonObject index = GSON.fromJson(Files.readString(CACHE_INDEX_FILE), JsonObject.class);
            byte[] key = Base64.getDecoder().decode(index.get("cache_key").getAsString());
            if (key.length == 56) return key;
        } catch (Exception error) {
            YesSteveModel.LOGGER.debug("[YSM] Legacy local cache key could not be read", error);
        }
        return null;
    }

    private static void createFolder(Path path) {
        File folder = path.toFile();
        if (!folder.isDirectory()) {
            try {
                Files.createDirectories(folder.toPath());
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }

    private static boolean loadLocalModels(Object callback, boolean refreshCustomFiles) {
        long begin = System.currentTimeMillis();
        ForkJoinPool pool = createLoadPool();
        try {
            CatalogFile previousCatalog = readCatalog();
            CatalogLoad load = new CatalogLoad(previousCatalog, GeneralConfig.disabledModelIds());
            CatalogFile nextCatalog = new CatalogFile();
            List<Path> roots = ModelFolders.roots();
            SourceScan snapshots = refreshCustomFiles ? new SourceScan(roots.toArray(Path[]::new)) : new SourceScan();
            BuiltinModelSource builtins = BuiltinModelSource.open(FOLDER, refreshCustomFiles);

            packs.clear();

            pool.submit(() -> {
                load.scanCustom(roots, snapshots, refreshCustomFiles);
                load.scanBuiltins(builtins);
                return null;
            }).get();

            localModelIds = Set.copyOf(load.localIds);
            nextCatalog.models.putAll(load.next);
            boolean complete = load.complete && snapshots.complete() && builtins.scan().complete() && load.failures.isEmpty();
            if (!complete) previousCatalog.models.forEach((key, metadata) -> {
                if (sourceExists(metadata == null || metadata.source == null ? null : metadata.source.path)) {
                    nextCatalog.models.putIfAbsent(key, metadata);
                }
            });
            catalogStore.remember(nextCatalog);
            loadedSourceState = load.complete ? computeModelSourceState(roots, snapshots, builtins, load.disabledIds) : null;

            Map<String, ServerModelData> orderedModels = new LinkedHashMap<>();
            load.loaded.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> orderedModels.put(entry.getKey(), entry.getValue()));

            try {
                boolean unchanged = previousCatalog.models.size() == nextCatalog.models.size()
                        && nextCatalog.models.entrySet().stream().allMatch(entry ->
                        previousCatalog.models.get(entry.getKey()) == entry.getValue() && !entry.getValue().changed);
                if (!unchanged) writeCatalog(nextCatalog);
            } catch (IOException e) {
                YesSteveModel.LOGGER.warn("Failed to write local model catalog", e);
            }

            if (complete) collectUnusedCaches();

            YesSteveModel.LOGGER.info("[YSM] Loaded {} models in {}ms", orderedModels.size(), System.currentTimeMillis() - begin);
            Component warning = load.failures.isEmpty() ? null : Component.literal(
                    load.failures.size() + " 个本地模型文件加载失败，已跳过，请查看日志。");
            ModelLoadResult result = new ModelLoadResult(true, warning, orderedModels, new String[0]);

            onModelLoadComplete(result, callback);
            return true;
        } catch (Exception e) {
            YesSteveModel.LOGGER.error("[YSM] Model loading failed", e);
            onModelLoadComplete(new ModelLoadResult(false, Component.literal(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()), Map.of(), new String[0]), callback);
            return false;
        } finally {
            pool.shutdown();
        }
    }

    private static ForkJoinPool createLoadPool() {
        int cpuLimit = Runtime.getRuntime().availableProcessors();
        Runtime runtime = Runtime.getRuntime();
        long usedMemory = runtime.totalMemory() - runtime.freeMemory();
        long availableMemory = runtime.maxMemory() - usedMemory;
        long perThreadBudget = 1024L * 1024 * 1024;
        int memoryLimit = Math.max(1, (int) Math.min(cpuLimit, availableMemory / perThreadBudget));
        int parallelism = Math.max(1, Math.min(cpuLimit, memoryLimit));
        YesSteveModel.LOGGER.info("Begin build cache with {} worker(s). (cpu={}, mem={}MB free, budget={}MB/thread)", parallelism, cpuLimit, availableMemory / (1024 * 1024), perThreadBudget / (1024 * 1024));
        AtomicInteger index = new AtomicInteger();
        return new ForkJoinPool(parallelism, p -> {
            ForkJoinWorkerThread thread = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(p);
            thread.setName("ModelWorker#" + index.getAndIncrement());
            thread.setDaemon(true);
            thread.setPriority(Thread.NORM_PRIORITY);
            return thread;
        }, null, true);
    }

    private static final class CatalogLoad {
        final ModelSourceTraversal traversal = new ModelSourceTraversal();
        final CatalogFile previous;
        final Set<String> disabledIds;
        final Map<String, ServerModelData> loaded = new ConcurrentHashMap<>();
        final Map<String, CachedModelMetadata> next = new ConcurrentHashMap<>();
        final Set<String> validCaches = ConcurrentHashMap.newKeySet();
        final Set<String> localIds = ConcurrentHashMap.newKeySet();
        final Set<String> failures = ConcurrentHashMap.newKeySet();
        boolean complete = true;

        CatalogLoad(CatalogFile previous, Set<String> disabledIds) {
            this.previous = previous;
            this.disabledIds = disabledIds;
        }

        void scanBuiltins(BuiltinModelSource builtin) {
            complete &= traversal.walkFirst(builtin.root(), builtin.scan(), builtin::allows,
                    new SourceLoad("built", previous, builtin.scan()));
        }

        void scanCustom(List<Path> roots, SourceScan snapshots, boolean refresh) {
            complete &= traversal.walkCustom(roots, snapshots,
                    new SourceLoad("custom", refresh ? new CatalogFile() : previous, snapshots));
        }

        private final class SourceLoad implements ModelSourceTraversal.Visitor {
            private final String group;
            private final CatalogFile previous;
            private final SourceScan snapshots;

            SourceLoad(String group, CatalogFile previous, SourceScan snapshots) {
                this.group = group;
                this.previous = previous;
                this.snapshots = snapshots;
            }

            @Override
            public void model(ModelSource source) {
                try {
                    if ("custom".equals(group)) localIds.add(source.id());
                    String key = catalogKey(group, source.id());
                    if (disabledIds.contains(source.id())) {
                        CachedModelMetadata existing = CatalogLoad.this.previous.models.get(key);
                        if (existing != null) next.put(key, existing);
                        return;
                    }
                    CachedModelMetadata metadata = previous.models.get(key);
                    SourceSnapshot current = snapshot(source.sourceFile(), metadata == null ? null : metadata.source, snapshots);
                    ServerModelData cached = restoreCachedModel(source.id(), metadata, current, false, validCaches);
                    if (cached != null) {
                        metadata.changed = !sameSnapshot(metadata.source, current);
                        metadata.source = current;
                        loaded.put(source.id(), cached);
                        next.put(key, metadata);
                        return;
                    }
                    RawYsmModel raw = parseSource(source.path(), source.binary(), snapshots);
                    LocalModelValidator.validate(raw);
                    CachedModelFile processed = processAndCacheModel(source.id(), raw, false, validCaches, null, false);
                    if (processed == null) {
                        failures.add(source.id());
                        return;
                    }
                    loaded.put(source.id(), processed.data());
                    try {
                        next.put(key, createCachedMetadata(processed, current));
                    } catch (IOException error) {
                        YesSteveModel.LOGGER.warn("Failed to cache model metadata: " + source.id(), error);
                    }
                } catch (Exception error) {
                    failed("/".equals(source.archiveEntry()) ? source.sourceFile() : source.path(), error);
                }
            }

            @Override
            public void pack(Path directory, String folderPath) {
                readPack(directory, folderPath);
            }

            @Override
            public void failed(Path source, Exception error) {
                failures.add(source.toString());
                YesSteveModel.LOGGER.error("Failed to load model source: " + source, error);
            }
        }
    }

    private static CatalogFile readCatalog() {
        try {
            CatalogFile catalog = catalogStore.read();
            return catalog == null ? new CatalogFile() : catalog;
        } catch (IOException error) {
            YesSteveModel.LOGGER.warn("Failed to read local model catalog", error);
            return new CatalogFile();
        }
    }

    private static void writeCatalog(CatalogFile catalog) throws IOException {
        catalogStore.write(catalog);
        catalog.models.values().forEach(metadata -> metadata.changed = false);
    }

    private static String catalogKey(String sourceGroup, String modelId) {
        return sourceGroup + '|' + modelId;
    }

    @Nullable
    private static ServerModelData restoreCachedModel(String modelId, @Nullable CachedModelMetadata cached, SourceSnapshot current, boolean isAuth, Set<String> validCaches) {
        if (cached == null || cached.source == null || cached.source.fingerprint == null || !cached.source.fingerprint.equals(current.fingerprint) || cached.auth != isAuth || cached.properties == null || cached.properties.sha256 == null || cached.properties.sha256.isEmpty()) return null;
        try {
            ModelCacheStore.Reference reference = cacheReference(cached);
            if (reference == null) return null;
            Path cacheFile = reference.file();
            String cacheFileName = cacheFile.getFileName().toString();
            BasicFileAttributes attributes = Files.readAttributes(cacheFile, BasicFileAttributes.class);
            if (!attributes.isRegularFile() || attributes.size() != cached.cacheSize
                    || attributes.lastModifiedTime().toMillis() != cached.cacheModified) return null;
            validCaches.add(cacheFileName);
            if (cached.restored != null) return cached.restored;

            cached.restored = cached.modelData(modelId, cached.restore());
            return cached.restored;
        } catch (Exception e) {
            YesSteveModel.LOGGER.warn("Failed to restore cached model metadata: " + modelId, e);
            return null;
        }
    }

    private static CachedModelMetadata createCachedMetadata(CachedModelFile processed, SourceSnapshot source) throws IOException {
        CachedModelMetadata cached = processed.metadata();
        cached.source = source;
        ModelCacheStore.Reference reference = processed.source();
        Path cacheFile = reference.file();
        cached.cacheObject = CACHE_STORE.objectName(reference);
        BasicFileAttributes attributes = Files.readAttributes(cacheFile, BasicFileAttributes.class);
        cached.cacheSize = attributes.size();
        cached.cacheModified = attributes.lastModifiedTime().toMillis();
        return cached;
    }

    private static void readPack(Path directory, String folderPath) {
        try {
            packs.put(folderPath, ModelPackMetadata.read(directory, folderPath, new LocalPackData()));
        } catch (Exception error) {
            YesSteveModel.LOGGER.error("Failed to load pack metadata: " + directory.resolve("ysm-pack.json"), error);
        }
    }

    private record CachedModelFile(CachedModelMetadata metadata, ModelCacheStore.Reference source) {
        ServerModelData data() { return metadata.restored; }
    }

    private static CachedModelFile processAndCacheModel(String modelId, RawYsmModel model, boolean isAuth,
                                                        Set<String> validCacheFiles, @Nullable ParsedModelHandoff handoff,
                                                        boolean rebuild) {
        String sha256 = model.properties.sha256;
        if (sha256 == null || sha256.isEmpty()) return null;

        try {
            ModelCacheStore.Reference reference;
            try (YSMByteBuf serialized = YSMBinarySerializer.serializeCache(model)) {
                var buffer = serialized.getRawBuf();
                int length = buffer.readableBytes();
                int offset = buffer.hasArray() ? buffer.arrayOffset() + buffer.readerIndex() : 0;
                byte[] bytes = buffer.hasArray() ? buffer.array() : serialized.toArray();
                reference = CACHE_STORE.write(bytes, offset, length, 32, rebuild);
                ModelLoadCheckpoint.check();
                if (handoff != null) handoff.offerSerialized(modelId, reference, model, bytes, offset, length);
                else parsedModelHandoff.offer(modelId, reference, model, length);
            }
            validCacheFiles.add(reference.file().getFileName().toString());
            CachedModelMetadata metadata = new CachedModelMetadata();
            metadata.describe(modelId, model, isAuth);
            return new CachedModelFile(metadata, reference);
        } catch (CancellationException cancelled) {
            throw cancelled;
        } catch (Exception e) {
            YesSteveModel.LOGGER.error("Failed to process and cache model: " + modelId, e);
            return null;
        }
    }


    public static Optional<ServerModelData> getModelDefinition(String str) {
        return Optional.ofNullable(CACHE_NAME_INFO.get(str));
    }

    public static Map<String, ServerModelData> getModelCatalog() {
        return CACHE_NAME_INFO;
    }

    /** Called on the catalog worker. Validates just the selected source before the full directory scan. */
    @Nullable
    public static CachedModelSource findSelectedCachedModel(String modelId) {
        if (modelId == null || "default".equals(modelId) || GeneralConfig.isModelDisabled(modelId)) return null;
        CatalogFile catalog = catalogStore.peek() != null ? catalogStore.peek() : readCatalog();
        // Match discovery priority when reading older catalogs with entries for both groups.
        for (String group : List.of("custom", "built")) {
            CachedModelMetadata cached = catalog.models.get(catalogKey(group, modelId));
            if (cached == null) continue;
            try {
                BuiltinModelSource builtin = group.equals("built") ? BuiltinModelSource.open(FOLDER, false) : null;
                Path root = builtin == null ? CUSTOM.toAbsolutePath().normalize() : builtin.root();
                // Older catalogs have no source path. Folder/.ysm entries can still use the fast path.
                Path source = builtin == null && cached.source != null && cached.source.path != null
                        ? FOLDER.resolve(cached.source.path).toAbsolutePath().normalize() : root.resolve(modelId).normalize();
                boolean allowed = builtin == null ? ModelFolders.roots().stream().anyMatch(source::startsWith)
                        : builtin.allows(source);
                if (!allowed || !Files.exists(source)) return null;
                SourceSnapshot current = builtin == null ? snapshot(source, cached.source, new ConcurrentHashMap<>())
                        : builtin.snapshot(source, cached.source);
                ServerModelData restored = restoreCachedModel(modelId, cached, current, false, new HashSet<>());
                return restored == null ? null : describeCachedModel(restored, cached);
            } catch (Exception e) {
                YesSteveModel.LOGGER.debug("[YSM Load] Selected source needs a full scan: {}", modelId, e);
                return null;
            }
        }
        return null;
    }

    /** Immutable load descriptor published to the client after catalog validation. */
    public record CachedModelSource(ServerModelData model, ModelCacheStore.Reference source, String revision) {
        public CachedModelSource(ServerModelData model, Path file, byte[] key, String revision) {
            this(model, new ModelCacheStore.Reference(file, key, null), revision);
        }
        public Path cacheFile() { return source.file(); }
        public byte[] key() { return source.key(); }
    }

    @Nullable
    public static CachedModelSource getCachedModelSource(String modelId) {
        ServerModelData model = CACHE_NAME_INFO.get(modelId);
        if (model == null || catalogStore.peek() == null) return null;
        CachedModelMetadata metadata = catalogStore.peek().models.get(catalogKey("custom", modelId));
        if (metadata == null) metadata = catalogStore.peek().models.get(catalogKey("built", modelId));
        return metadata == null ? null : describeCachedModel(model, metadata);
    }

    private static CachedModelSource describeCachedModel(ServerModelData model, CachedModelMetadata metadata) {
        ModelCacheStore.Reference source = cacheReference(metadata);
        if (source == null) return null;
        Path file = source.file();
        String revision = file + ":" + metadata.source.fingerprint + ":" + metadata.cacheSize + ":" + metadata.cacheModified;
        return new CachedModelSource(model, source, revision);
    }

    private static ModelCacheStore.Reference cacheReference(CachedModelMetadata metadata) {
        if (metadata.cacheObject != null) return CACHE_STORE.object(metadata.cacheObject);
        byte[] key = cacheKey;
        if (key == null || metadata.properties == null || metadata.properties.sha256 == null) return null;
        long[] hashes = YsmCrypt.calculateModelHashes(metadata.properties.sha256, key);
        return new ModelCacheStore.Reference(CACHE_LOCAL.resolve("%016x%016x".formatted(hashes[0], hashes[1])),
                key, new UUID(hashes[0], hashes[1]));
    }

    /** Export the current persisted catalog; a later discovery removes entries whose sources disappeared. */
    public static synchronized Map<String, ModelCacheStore.Reference> getExportSources() {
        if (cacheKey == null) cacheKey = readLegacyCacheKey();
        CatalogFile catalog = catalogStore.peek() != null ? catalogStore.peek() : readCatalog();
        Map<String, ModelCatalogEntry> inventory = discoveredCatalog;
        Map<String, CachedModelMetadata> models = new LinkedHashMap<>(catalog.models);
        pendingResolved.forEach((key, resolved) -> {
            if (canPublish(resolved.source(), inventory)) models.put(key, resolved.metadata());
        });
        Map<String, ModelCacheStore.Reference> result = new LinkedHashMap<>();
        for (String group : List.of("built", "custom")) {
            for (var entry : models.entrySet()) {
                if (!entry.getKey().startsWith(group + '|')) continue;
                try {
                    ModelCacheStore.Reference source = cacheReference(entry.getValue());
                    if (source != null) result.put(entry.getKey().substring(group.length() + 1), source);
                } catch (Exception ignored) { }
            }
        }
        return result;
    }


    public static boolean canReuseLoadedModels() {
        if (!initialized || loadedSourceState == null) return false;
        try {
            return loadedSourceState.equals(computeModelSourceState());
        } catch (IOException e) {
            return false;
        }
    }

    private static String computeModelSourceState() throws IOException {
        return computeModelSourceState(ModelFolders.roots(), new SourceScan(), BuiltinModelSource.open(FOLDER, false),
                GeneralConfig.disabledModelIds());
    }

    private static String computeModelSourceState(List<Path> roots, SourceScan snapshots, BuiltinModelSource builtin, Set<String> disabledIds) throws IOException {
        MessageDigest digest = newSha256();
        builtin.addState(digest);
        snapshots.addCustomState(roots, digest);
        disabledIds.stream().sorted().forEach(id -> {
            digest.update(("disabled:" + id).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            digest.update((byte) 0);
        });
        return snapshots.complete() && builtin.scan().complete() ? HexFormat.of().formatHex(digest.digest()) : null;
    }

    private static void checkModelEnabled(String id) {
        if (GeneralConfig.isModelDisabled(id)) throw new CancellationException("Model is disabled: " + id);
    }

    public static boolean loadModels(Consumer<ModelLoadResult> callback) {
        return loadModels(false, callback);
    }

    /** An explicit reload rereads custom files even when their timestamps were preserved. */
    public static boolean loadModels(boolean refreshCustomFiles, Consumer<ModelLoadResult> callback) {
        return loadLocalModels(callback, refreshCustomFiles);
    }

    @SuppressWarnings("unchecked")
    private static void onModelLoadComplete(ModelLoadResult result, Object callback) {
        if (result.isSuccess()) {
            CACHE_NAME_INFO = result.getModelDefinitions();
        }
        initialized = result.isSuccess();
        if (callback instanceof Consumer<?>) {
            ((Consumer<ModelLoadResult>) callback).accept(result);
        }
    }

    public static Map<String, LocalPackData> getPacks() {
        return packs;
    }
}
