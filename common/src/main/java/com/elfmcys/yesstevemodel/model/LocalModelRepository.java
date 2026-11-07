package com.elfmcys.yesstevemodel.model;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.model.cache.BuiltinModelSource;
import com.elfmcys.yesstevemodel.model.format.ServerAnimationInfo;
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
import com.google.common.collect.Sets;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.architectury.platform.Platform;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import com.elfmcys.yesstevemodel.legacy.YesModelUtils;
import com.elfmcys.yesstevemodel.security.YSMByteBuf;
import com.elfmcys.yesstevemodel.security.YsmCrypt;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Stream;

public final class LocalModelRepository {
    /**
     * 配置相关文件夹
     */
    public static final Path FOLDER = Platform.getConfigFolder().resolve(YesSteveModel.MOD_ID);

    /**
     * 自定义模型所放置的文件夹
     */
    public static final Path CUSTOM = FOLDER.resolve("custom");
    public static final Path EXPORT = FOLDER.resolve("export");

    /**
     * 生成缓存文件的文件夹
     */
    public static final Path CACHE = FOLDER.resolve("cache");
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
    private static volatile CatalogFile loadedCatalog;
    private static long catalogSize = -1;
    private static long catalogModified = -1;
    private static final Gson GSON = new Gson();
    private static final int CATALOG_VERSION = 3;
    private static final Set<String> failedModelSources = ConcurrentHashMap.newKeySet();
    private static final ParsedModelHandoff parsedModelHandoff = new ParsedModelHandoff(
            Math.min(256L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 8));

    /** Builtin Paths borrow the loader filesystem; nested archive entries are reopened on demand. */
    public record DiscoveredSource(String id, String group, Path file, @Nullable String archiveEntry,
                                   boolean binary, long generation, boolean forceValidation,
                                   @Nullable BuiltinModelSource builtin) implements ModelCatalogEntry.Source {
        public DiscoveredSource(String id, String group, Path file, @Nullable String archiveEntry,
                                boolean binary, long generation, boolean forceValidation) {
            this(id, group, file, archiveEntry, binary, generation, forceValidation, null);
        }
    }
    public record ResolvedSource(DiscoveredSource source, CachedModelSource cached,
                                 CachedModelMetadata metadata) {}
    private static final java.util.concurrent.atomic.AtomicLong discoveryGeneration = new java.util.concurrent.atomic.AtomicLong();
    private static volatile Map<String, ModelCatalogEntry> discoveredCatalog = Map.of();

    public static Map<String, ModelCatalogEntry> getDiscoveredCatalog() { return discoveredCatalog; }

    /** Enumeration only: no hashes, decryption, model deserialization or cache generation. */
    public static Map<String, ModelCatalogEntry> discoverModels(boolean force, @Nullable String selected,
                                                               Consumer<ModelCatalogEntry> selectedFound) throws IOException {
        long generation = discoveryGeneration.incrementAndGet();
        Map<String, ModelCatalogEntry> result = new LinkedHashMap<>();
        Set<String> discoveredKeys = new HashSet<>();
        boolean complete = true;
        // A direct folder/file lookup can release the selected model before the full inventory.
        if (selected != null) {
            Path path = CUSTOM.resolve(selected).toAbsolutePath().normalize();
            if (path.startsWith(CUSTOM.toAbsolutePath().normalize())
                    && (Files.isRegularFile(path) && selected.endsWith(".ysm") || isModelDirectory(path))) {
                var entry = discovered(new DiscoveredSource(selected, "custom", path, null,
                        selected.endsWith(".ysm"), generation, force));
                result.put(selected, entry);
                selectedFound.accept(entry);
            }
        }
        BuiltinModelSource builtins = BuiltinModelSource.open(FOLDER, force);
        packs.clear();
        for (Path base : List.of(CUSTOM, builtins.root())) {
            Path root = base.toAbsolutePath().normalize();
            BuiltinModelSource builtin = base.equals(CUSTOM) ? null : builtins;
            String group = builtin == null ? "custom" : "built";
            // Custom inventory has already established overrides; release a direct builtin selection now.
            if (builtin != null && selected != null && !result.containsKey(selected)) {
                Path path = root.resolve(selected).normalize();
                if (path.startsWith(root) && builtin.allows(path)
                        && (Files.isRegularFile(path) && selected.endsWith(".ysm") || isModelDirectory(path))) {
                    var entry = discovered(new DiscoveredSource(selected, group, path, null,
                            selected.endsWith(".ysm"), generation, force, builtin));
                    result.put(selected, entry);
                    selectedFound.accept(entry);
                }
            }
            SourceScan scan = builtin == null ? new SourceScan() : builtin.scan();
            SourceTree tree = inventory(root, scan);
            complete &= scan.complete();
            scanDirectoryPacks(root, "", scan);
            List<Path> folders = tree.modelFolders();
            for (Path path : folders) if (builtin == null || builtin.allows(path))
                discoverPath(result, discoveredKeys, root, path, "", group, builtin, null, generation, force);
            for (Path path : tree.ysmFiles(folders)) if (builtin == null || builtin.allows(path))
                discoverPath(result, discoveredKeys, root, path, "", group, builtin, null, generation, force);
            for (Path zip : tree.zipFiles()) {
                if (builtin != null && !builtin.allows(zip)) continue;
                try (FileSystem fs = FileSystems.newFileSystem(zip, Map.of())) {
                    Path zipRoot = fs.getPath("/");
                    SourceScan zipScan = new SourceScan();
                    SourceTree zipTree = inventory(zipRoot, zipScan);
                    complete &= zipScan.complete();
                    String prefix = root.relativize(zip.getParent()).toString().replace('\\', '/');
                    if (!prefix.isEmpty()) prefix += '/';
                    if (zipTree.isModelFolder(zipRoot)) {
                        String name = zip.getFileName().toString();
                        String id = prefix + name.substring(0, name.length() - 4);
                        discoveredKeys.add(catalogKey(group, id));
                        result.putIfAbsent(id, discovered(new DiscoveredSource(id, group,
                                zip, "/", false, generation, force, builtin)));
                    } else {
                        scanDirectoryPacks(zipRoot, prefix, zipScan);
                        List<Path> zipFolders = zipTree.modelFolders();
                        for (Path path : zipFolders) discoverPath(result, discoveredKeys, zipRoot, path, prefix, group, builtin, zip, generation, force);
                        for (Path path : zipTree.ysmFiles(zipFolders)) discoverPath(result, discoveredKeys, zipRoot, path, prefix, group, builtin, zip, generation, force);
                    }
                } catch (IOException error) {
                    complete = false;
                    YesSteveModel.LOGGER.warn("[YSM] Cannot discover archive {}", zip, error);
                }
            }
            if (selected != null && result.containsKey(selected)) selectedFound.accept(result.get(selected));
        }
        discoveredCatalog = Collections.unmodifiableMap(new LinkedHashMap<>(result));
        if (complete) {
            try { pruneCatalog(discoveredKeys); collectUnusedCaches(); }
            catch (IOException error) { YesSteveModel.LOGGER.warn("[YSM] Could not prune local model catalog", error); }
        }
        return discoveredCatalog;
    }

    private static boolean isModelDirectory(Path path) {
        return Files.isRegularFile(path.resolve("ysm.json"))
                || Files.isRegularFile(path.resolve("main.json")) && Files.isRegularFile(path.resolve("arm.json"));
    }

    private static void discoverPath(Map<String, ModelCatalogEntry> result, Set<String> discoveredKeys, Path root, Path path, String prefix,
                                     String group, @Nullable BuiltinModelSource builtin, @Nullable Path archive, long generation, boolean force) {
        String id = prefix + root.relativize(path).toString().replace('\\', '/');
        discoveredKeys.add(catalogKey(group, id));
        result.putIfAbsent(id, discovered(new DiscoveredSource(id, group,
                archive == null ? path : archive, archive == null ? null : path.toString(),
                path.getFileName().toString().endsWith(".ysm"), generation, force, builtin)));
    }

    private static ModelCatalogEntry discovered(DiscoveredSource source) {
        CachedModelMetadata previous;
        synchronized (LocalModelRepository.class) { previous = readCatalog().models.get(catalogKey(source.group(), source.id())); }
        ServerModelInfo info = null;
        if (previous != null) {
            try { info = previous.restore(); }
            catch (IllegalArgumentException invalidMetadata) {
                YesSteveModel.LOGGER.debug("[YSM] Metadata will be rebuilt on request: {}", source.id());
            }
        }
        return new ModelCatalogEntry(source.id(), source, info, false, ModelCatalogEntry.State.DISCOVERED);
    }

    /** The worker returns its own metadata; only publishResolved updates shared catalog state. */
    public static ResolvedSource resolveSource(DiscoveredSource source) throws Exception {
        ModelLoadCheckpoint.check();
        CachedModelMetadata previous;
        synchronized (LocalModelRepository.class) {
            var cached = readCatalog().models.get(catalogKey(source.group(), source.id()));
            previous = cached == null ? null : GSON.fromJson(GSON.toJson(cached), CachedModelMetadata.class);
        }
        SourceScan scan = source.forceValidation() ? new SourceScan(source.file()) : new SourceScan();
        SourceSnapshot snapshot = source.builtin() == null
                ? snapshot(source.file(), previous == null ? null : previous.source, scan)
                : source.builtin().snapshot(source.file(), previous == null ? null : previous.source);
        if (!Files.exists(source.file())) throw new NoSuchFileException(source.file().toString());
        ServerModelData data = restoreCachedModel(source.id(), previous, snapshot, CACHE_LOCAL, false, new HashSet<>());
        if (data != null) {
            try {
                CACHE_STORE.verify(cacheReference(previous));
                previous.source = snapshot;
                return new ResolvedSource(source, describeCachedModel(data, previous), previous);
            } catch (CancellationException cancelled) { throw cancelled; }
            catch (Exception invalidCache) {
                YesSteveModel.LOGGER.debug("[YSM] Rebuilding damaged cache: {}", source.id(), invalidCache);
            }
        }
        ModelLoadCheckpoint.check();
        RawYsmModel raw;
        if (source.archiveEntry() == null) raw = parseSource(source.file(), source.binary());
        else try (FileSystem fs = FileSystems.newFileSystem(source.file(), Map.of())) {
            raw = parseSource(fs.getPath(source.archiveEntry()), source.binary());
        }
        ModelLoadCheckpoint.check();
        LocalModelValidator.validate(raw);
        CachedModelFile processed = processAndCacheModel(source.id(), raw, CACHE_LOCAL, false, new HashSet<>());
        if (processed == null) throw new IOException("Could not cache model " + source.id());
        CachedModelMetadata metadata = createCachedMetadata(source.id(), raw, snapshot, processed.source(), false);
        return new ResolvedSource(source, describeCachedModel(processed.data(), metadata), metadata);
    }

    private static RawYsmModel parseSource(Path path, boolean binary) throws Exception {
        if (!binary) try (YSMFolderDeserializer reader = new YSMFolderDeserializer(path)) { return reader.deserialize(); }
        byte[] bytes = ModelCacheStore.readBounded(path);
        int version = YesModelUtils.getYsmCryptoVersion(bytes);
        if (version == -1) throw new IOException("Unknown YSM crypto version: " + path);
        if (version == 1 || version == 2) {
            try (YSMFolderDeserializer reader = new YSMFolderDeserializer(YesModelUtils.input(bytes))) { return reader.deserialize(); }
        }
        try (var decrypted = YsmCrypt.decryptYsmFileLeased(bytes);
             YSMBinaryDeserializer reader = new YSMBinaryDeserializer(decrypted.data())) {
            RawYsmModel raw = reader.deserializeKeepOpen();
            reader.parseYSMFooter(raw);
            return raw;
        }
    }

    public static synchronized void publishResolved(ResolvedSource resolved) throws IOException {
        ModelCatalogEntry entry = discoveredCatalog.get(resolved.source().id());
        if (entry == null || !entry.source().equals(resolved.source())) return;
        CatalogFile next = new CatalogFile();
        next.models.putAll(readCatalog().models);
        next.models.put(catalogKey(resolved.source().group(), resolved.source().id()), resolved.metadata());
        writeCatalog(next);
        loadedCatalog = next;
    }

    private static synchronized void pruneCatalog(Set<String> discoveredKeys) throws IOException {
        CatalogFile previous = readCatalogForCleanup();
        CatalogFile next = new CatalogFile();
        previous.models.forEach((key, value) -> { if (discoveredKeys.contains(key)) next.models.put(key, value); });
        if (next.models.size() == previous.models.size()) return;
        writeCatalog(next);
        loadedCatalog = next;
    }

    public static synchronized void collectUnusedCaches() {
        try {
            List<ModelCacheStore.Reference> sources = new ArrayList<>();
            for (CachedModelMetadata metadata : readCatalogForCleanup().models.values()) {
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
        if (Files.notExists(CACHE_CATALOG_FILE)) return new CatalogFile();
        try {
            JsonObject json = GSON.fromJson(Files.readString(CACHE_CATALOG_FILE), JsonObject.class);
            if (json == null || json.get("version").getAsInt() != CATALOG_VERSION || !json.get("models").isJsonObject())
                throw new IOException("Unsupported local model catalog");
            return GSON.fromJson(json, CatalogFile.class);
        } catch (RuntimeException error) {
            throw new IOException("Cannot inspect local cache references", error);
        }
    }

    public static void requestParsedModel(@Nullable String modelId) { parsedModelHandoff.request(modelId); }
    public static void clearParsedModelRequest() { parsedModelHandoff.clear(); }
    @Nullable
    public static RawYsmModel takeParsedModel(String modelId, ModelCacheStore.Reference source) {
        return parsedModelHandoff.take(modelId, source);
    }

    public static class LocalPackData {
        public String folderPath;
        public byte[] iconData;
        public int iconWidth, iconHeight, iconFormat;
        public String name;
        public String description;
        public Map<String, Map<String, String>> lang;
    }

    private static class CatalogFile {
        int version = CATALOG_VERSION;
        Map<String, CachedModelMetadata> models = new LinkedHashMap<>();
    }

    private static class CachedModelMetadata extends ModelMetadataSnapshot {
        SourceSnapshot source;
        boolean auth;
        boolean customSkinModel;
        Map<String, String[]> animations;
        String[] textures;
        String[][] projectiles;
        String[][] vehicles;
        long cacheSize;
        long cacheModified;
        transient boolean changed;
        transient ServerModelData restored;
        String cacheObject;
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
        failedModelSources.clear();
        long begin = System.currentTimeMillis();
        ForkJoinPool pool = createLoadPool();
        try {
            Map<String, ServerModelData> loadedModels = new ConcurrentHashMap<>();
            Set<String> authIds = ConcurrentHashMap.newKeySet();
            Set<String> validCacheFiles = ConcurrentHashMap.newKeySet();
            CatalogFile previousCatalog = readCatalog();
            CatalogFile nextCatalog = new CatalogFile();
            Map<String, CachedModelMetadata> nextCatalogModels = new ConcurrentHashMap<>();
            SourceScan snapshots = refreshCustomFiles ? new SourceScan(CUSTOM) : new SourceScan();
            BuiltinModelSource builtins = BuiltinModelSource.open(FOLDER, refreshCustomFiles);

            packs.clear();

            pool.submit(() -> {
                scanBuiltins(builtins, loadedModels, authIds, validCacheFiles, previousCatalog, nextCatalogModels);
                scanSource(CUSTOM, CACHE_LOCAL, loadedModels, authIds, validCacheFiles, false, refreshCustomFiles ? new CatalogFile() : previousCatalog, nextCatalogModels, snapshots);
                return null;
            }).get();

            nextCatalog.models.putAll(nextCatalogModels);
            boolean complete = snapshots.complete() && builtins.scan().complete() && failedModelSources.isEmpty();
            if (!complete) previousCatalog.models.forEach(nextCatalog.models::putIfAbsent);
            loadedCatalog = nextCatalog;
            loadedSourceState = computeModelSourceState(snapshots, builtins);

            Map<String, ServerModelData> orderedModels = new LinkedHashMap<>();
            loadedModels.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> orderedModels.put(entry.getKey(), entry.getValue()));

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
            Component warning = failedModelSources.isEmpty() ? null : Component.literal(
                    failedModelSources.size() + " 个本地模型文件加载失败，已跳过，请查看日志。");
            ModelLoadResult result = new ModelLoadResult(true, warning, orderedModels, authIds.toArray(new String[0]));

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

    private static void scanBuiltins(BuiltinModelSource builtin, Map<String, ServerModelData> loaded,
                                     Set<String> authIds, Set<String> validCaches, CatalogFile previous,
                                     Map<String, CachedModelMetadata> next) throws IOException {
        Path root = builtin.root();
        SourceScan scan = builtin.scan();
        SourceTree tree = builtin.tree();
        scanDirectoryPacks(root, "", scan);
        builtin.modelFolders().parallelStream().forEach(path -> processModelFolder(path, root, "", CACHE_LOCAL,
                loaded, authIds, validCaches, false, previous, next, scan, "built", null));
        tree.ysmFiles(tree.modelFolders()).parallelStream().filter(builtin::allows).forEach(path ->
                processYsmFile(path, root, "", CACHE_LOCAL, loaded, authIds, validCaches, false, previous, next, scan, "built", null));
        tree.zipFiles().parallelStream().filter(builtin::allows).forEach(path ->
                processZip(path, root, CACHE_LOCAL, loaded, authIds, validCaches, false, previous, next, scan, "built"));
    }

    private static void scanSource(Path baseDir, Path cacheDir, Map<String, ServerModelData> loaded, Set<String> authIds, Set<String> validCaches, boolean isAuth, CatalogFile previousCatalog, Map<String, CachedModelMetadata> nextCatalog, ConcurrentMap<String, SourceSnapshot> snapshots) {
        if (baseDir == null) return;
        Path root = baseDir.toAbsolutePath().normalize();
        try {
            SourceTree tree = inventory(root, snapshots);
            scanDirectoryPacks(root, "", snapshots);
            String sourceGroup = root.getFileName().toString();
            scanDirectoryModels(root, "", cacheDir, loaded, authIds, validCaches, isAuth, previousCatalog, nextCatalog, snapshots, sourceGroup, null);
            tree.zipFiles().parallelStream().forEach(zipFile -> processZip(zipFile, root, cacheDir, loaded, authIds, validCaches, isAuth, previousCatalog, nextCatalog, snapshots, sourceGroup));
        } catch (IOException error) {
            failedModelSources.add(root.toString());
            YesSteveModel.LOGGER.error("Failed to inventory model source: " + root, error);
        }
    }

    private static void processZip(Path zipFile, Path baseDir, Path cacheDir, Map<String, ServerModelData> loaded, Set<String> authIds, Set<String> validCaches, boolean isAuth, CatalogFile previousCatalog, Map<String, CachedModelMetadata> nextCatalog, ConcurrentMap<String, SourceSnapshot> snapshots, String sourceGroup) {
        String zipName = zipFile.getFileName().toString();
        String zipBaseName = zipName.substring(0, zipName.length() - 4);

        Path parent = zipFile.getParent();
        String prefix = parent != null ? baseDir.relativize(parent).toString().replace('\\', '/') : "";
        if (!prefix.isEmpty() && !prefix.endsWith("/")) prefix += "/";

        try {
            try (FileSystem fs = FileSystems.newFileSystem(zipFile, Collections.emptyMap())) {
                Path root = fs.getPath("/");
                if (inventory(root, snapshots).isModelFolder(root)) {
                    String modelId = prefix + zipBaseName;
                    String catalogKey = catalogKey(sourceGroup, modelId);
                    CachedModelMetadata previous = previousCatalog.models.get(catalogKey);
                    SourceSnapshot snapshot = snapshot(zipFile, previous != null ? previous.source : null, snapshots);
                    ServerModelData cached = restoreCachedModel(modelId, previous, snapshot, cacheDir, isAuth, validCaches);
                    if (cached != null) {
                        registerModel(catalogKey, modelId, cached, previous, snapshot, loaded, authIds, nextCatalog, isAuth);
                    } else {
                        try (YSMFolderDeserializer deserializer = new YSMFolderDeserializer(root)) {
                            RawYsmModel rawModel = deserializer.deserialize();
                            registerParsedModel(catalogKey, modelId, rawModel, snapshot, cacheDir, loaded, authIds, validCaches, nextCatalog, isAuth);
                        } catch (Exception e) {
                            failedModelSources.add(zipFile.toString());
                            YesSteveModel.LOGGER.error("Failed to load model in zip: " + zipFile, e);
                        }
                    }
                } else {
                    scanDirectoryPacks(root, prefix, snapshots);
                    scanDirectoryModels(root, prefix, cacheDir, loaded, authIds, validCaches, isAuth, previousCatalog, nextCatalog, snapshots, sourceGroup, zipFile);
                }
            }
        } catch (Exception e) {
            failedModelSources.add(zipFile.toString());
            YesSteveModel.LOGGER.error("Failed to scan zip model source: " + zipFile, e);
        }
    }

    private static void scanDirectoryModels(Path searchRoot, String prefix, Path cacheDir, Map<String, ServerModelData> loaded, Set<String> authIds, Set<String> validCaches, boolean isAuth, CatalogFile previousCatalog, Map<String, CachedModelMetadata> nextCatalog, ConcurrentMap<String, SourceSnapshot> snapshots, String sourceGroup, @Nullable Path sourceOverride) {
        if (searchRoot == null) return;
        Path root = searchRoot.toAbsolutePath().normalize();
        try {
            SourceTree tree = inventory(root, snapshots);
            List<Path> folders = tree.modelFolders();
            List<Path> files = tree.ysmFiles(folders);
            folders.parallelStream().forEach(dir -> processModelFolder(dir, root, prefix, cacheDir, loaded, authIds, validCaches, isAuth, previousCatalog, nextCatalog, snapshots, sourceGroup, sourceOverride));
            files.parallelStream().forEach(file -> processYsmFile(file, root, prefix, cacheDir, loaded, authIds, validCaches, isAuth, previousCatalog, nextCatalog, snapshots, sourceGroup, sourceOverride));
        } catch (IOException error) {
            failedModelSources.add(root.toString());
            YesSteveModel.LOGGER.error("Failed to inventory model directory: " + root, error);
        }
    }

    private static void processModelFolder(Path dir, Path searchRoot, String prefix, Path cacheDir, Map<String, ServerModelData> loaded, Set<String> authIds, Set<String> validCaches, boolean isAuth, CatalogFile previousCatalog, Map<String, CachedModelMetadata> nextCatalog, ConcurrentMap<String, SourceSnapshot> snapshots, String sourceGroup, @Nullable Path sourceOverride) {
        try {
            String modelId = prefix + searchRoot.relativize(dir).toString().replace('\\', '/');
            String key = catalogKey(sourceGroup, modelId);
            CachedModelMetadata previous = previousCatalog.models.get(key);
            Path source = sourceOverride != null ? sourceOverride : dir;
            SourceSnapshot current = snapshot(source, previous != null ? previous.source : null, snapshots);
            ServerModelData cached = restoreCachedModel(modelId, previous, current, cacheDir, isAuth, validCaches);
            if (cached != null) {
                registerModel(key, modelId, cached, previous, current, loaded, authIds, nextCatalog, isAuth);
                return;
            }

            RawYsmModel rawModel = null;
            try (YSMFolderDeserializer deserializer = new YSMFolderDeserializer(dir)) {
                rawModel = deserializer.deserialize();
            } catch (Exception e) {
                failedModelSources.add(dir.toString());
            YesSteveModel.LOGGER.error("Failed to load model at: " + dir, e);
            }

            if (rawModel != null) {
                try {
                    registerParsedModel(key, modelId, rawModel, current, cacheDir, loaded, authIds, validCaches, nextCatalog, isAuth);
                } catch (Exception e) {
                    failedModelSources.add(dir.toString());
            YesSteveModel.LOGGER.error("Failed to process model at: " + dir, e);
                }
            }
        } catch (Exception e) {
            failedModelSources.add(dir.toString());
            YesSteveModel.LOGGER.error("Error processing model folder: " + dir, e);
        }
    }

    private static void processYsmFile(Path file, Path searchRoot, String prefix, Path cacheDir, Map<String, ServerModelData> loaded, Set<String> authIds, Set<String> validCaches, boolean isAuth, CatalogFile previousCatalog, Map<String, CachedModelMetadata> nextCatalog, ConcurrentMap<String, SourceSnapshot> snapshots, String sourceGroup, @Nullable Path sourceOverride) {
        try {
            String modelId = prefix + searchRoot.relativize(file).toString().replace('\\', '/');
            String key = catalogKey(sourceGroup, modelId);
            CachedModelMetadata previous = previousCatalog.models.get(key);
            Path source = sourceOverride != null ? sourceOverride : file;
            SourceSnapshot current = snapshot(source, previous != null ? previous.source : null, snapshots);
            ServerModelData cached = restoreCachedModel(modelId, previous, current, cacheDir, isAuth, validCaches);
            if (cached != null) {
                registerModel(key, modelId, cached, previous, current, loaded, authIds, nextCatalog, isAuth);
                return;
            }
            byte[] raw = ModelCacheStore.readBounded(file);
            int ysmCryptoVersion = YesModelUtils.getYsmCryptoVersion(raw);
            if (ysmCryptoVersion == -1) throw new IllegalStateException("Unknown YSM crypto version for file: " + file);

            RawYsmModel rawModel;
            if (ysmCryptoVersion == 1 || ysmCryptoVersion == 2) {
                Map<String, byte[]> input = YesModelUtils.input(raw);
                try (YSMFolderDeserializer deserializer = new YSMFolderDeserializer(input)) {
                    rawModel = deserializer.deserialize();
                }
            } else {
                try (var decrypted = YsmCrypt.decryptYsmFileLeased(raw);
                     YSMBinaryDeserializer deserializer = new YSMBinaryDeserializer(decrypted.data())) {
                    rawModel = deserializer.deserializeKeepOpen();
                    deserializer.parseYSMFooter(rawModel);
                }
            }

            registerParsedModel(key, modelId, rawModel, current, cacheDir, loaded, authIds, validCaches, nextCatalog, isAuth);
        } catch (Exception e) {
            failedModelSources.add(file.toString());
            YesSteveModel.LOGGER.error("Failed to load binary model at: " + file, e);
        }
    }

    private static CatalogFile readCatalog() {
        if (!Files.isRegularFile(CACHE_CATALOG_FILE)) return new CatalogFile();
        try {
            BasicFileAttributes attributes = Files.readAttributes(CACHE_CATALOG_FILE, BasicFileAttributes.class);
            if (loadedCatalog != null && attributes.size() == catalogSize
                    && attributes.lastModifiedTime().toMillis() == catalogModified) return loadedCatalog;
            try (var reader = Files.newBufferedReader(CACHE_CATALOG_FILE, StandardCharsets.UTF_8)) {
                CatalogFile catalog = GSON.fromJson(reader, CatalogFile.class);
                if (catalog == null || catalog.version != CATALOG_VERSION || catalog.models == null) return new CatalogFile();
                catalogSize = attributes.size();
                catalogModified = attributes.lastModifiedTime().toMillis();
                loadedCatalog = catalog;
                return catalog;
            }
        } catch (Exception e) {
            YesSteveModel.LOGGER.warn("Failed to read local model catalog", e);
            return new CatalogFile();
        }
    }

    private static void writeCatalog(CatalogFile catalog) throws IOException {
        com.elfmcys.yesstevemodel.model.cache.ModelCacheStore.writeAtomic(CACHE_CATALOG_FILE, GSON.toJson(catalog).getBytes(StandardCharsets.UTF_8));
        BasicFileAttributes attributes = Files.readAttributes(CACHE_CATALOG_FILE, BasicFileAttributes.class);
        catalogSize = attributes.size();
        catalogModified = attributes.lastModifiedTime().toMillis();
        catalog.models.values().forEach(metadata -> metadata.changed = false);
    }

    private static String catalogKey(String sourceGroup, String modelId) {
        return sourceGroup + '|' + modelId;
    }

    @Nullable
    private static ServerModelData restoreCachedModel(String modelId, @Nullable CachedModelMetadata cached, SourceSnapshot current, Path cacheDir, boolean isAuth, Set<String> validCaches) {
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

            ServerModelInfo info = cached.restore();
            ServerAnimationInfo animations = new ServerAnimationInfo(cached.animations != null ? cached.animations : Collections.emptyMap(), cached.textures != null ? cached.textures : new String[0]);
            String[][] projectiles = cached.projectiles != null ? cached.projectiles : new String[0][];
            String[][] vehicles = cached.vehicles != null ? cached.vehicles : new String[0][];
            validCaches.add(cacheFileName);
            cached.restored = new ServerModelData(modelId, animations, projectiles, vehicles, info, cached.customSkinModel, isAuth);
            return cached.restored;
        } catch (Exception e) {
            YesSteveModel.LOGGER.warn("Failed to restore cached model metadata: " + modelId, e);
            return null;
        }
    }

    private static void registerModel(String key, String modelId, ServerModelData data, CachedModelMetadata metadata, SourceSnapshot current, Map<String, ServerModelData> loaded, Set<String> authIds, Map<String, CachedModelMetadata> nextCatalog, boolean isAuth) {
        metadata.changed = metadata.source != current;
        metadata.source = current;
        loaded.put(modelId, data);
        nextCatalog.put(key, metadata);
        if (isAuth) authIds.add(modelId);
    }

    private static void registerParsedModel(String key, String modelId, @Nullable RawYsmModel raw, SourceSnapshot source, Path cacheDir, Map<String, ServerModelData> loaded, Set<String> authIds, Set<String> validCaches, Map<String, CachedModelMetadata> nextCatalog, boolean isAuth) {
        if (raw == null) return;
        LocalModelValidator.validate(raw);
        CachedModelFile processed = processAndCacheModel(modelId, raw, cacheDir, isAuth, validCaches);
        if (processed == null) return;
        loaded.put(modelId, processed.data());
        if (isAuth) authIds.add(modelId);
        try {
            CachedModelMetadata metadata = createCachedMetadata(modelId, raw, source, processed.source(), isAuth);
            nextCatalog.put(key, metadata);
        } catch (IOException e) {
            YesSteveModel.LOGGER.warn("Failed to cache model metadata: " + modelId, e);
        }
    }

    private static CachedModelMetadata createCachedMetadata(String modelId, RawYsmModel raw, SourceSnapshot source, ModelCacheStore.Reference reference, boolean isAuth) throws IOException {
        CachedModelMetadata cached = new CachedModelMetadata();
        cached.source = source;
        cached.auth = isAuth;
        cached.customSkinModel = "misc/2_steve".equals(modelId) || "misc/1_alex".equals(modelId);
        ModelMetadataSnapshot.captureInto(raw, cached);
        cached.animations = new LinkedHashMap<>();
        for (Map.Entry<String, RawYsmModel.RawAnimationFile> entry : raw.mainEntity.animationFiles.entrySet()) {
            cached.animations.put(entry.getKey(), entry.getValue().animations.keySet().toArray(new String[0]));
        }
        cached.textures = raw.mainEntity.textures.keySet().toArray(new String[0]);
        cached.projectiles = raw.projectiles.stream().map(value -> value.matchIds != null ? value.matchIds : new String[0]).toArray(String[][]::new);
        cached.vehicles = raw.vehicles.stream().map(value -> value.matchIds != null ? value.matchIds : new String[0]).toArray(String[][]::new);

        Path cacheFile = reference.file();
        cached.cacheObject = CACHE_STORE.objectName(reference);
        BasicFileAttributes attributes = Files.readAttributes(cacheFile, BasicFileAttributes.class);
        cached.cacheSize = attributes.size();
        cached.cacheModified = attributes.lastModifiedTime().toMillis();
        return cached;
    }

    private static void scanDirectoryPacks(Path searchRoot, String prefix, ConcurrentMap<String, SourceSnapshot> snapshots) {
        if (searchRoot == null) return;
        try {
            inventory(searchRoot, snapshots).packDirectories().forEach(path -> {
                Path packJson = path.resolve("ysm-pack.json");
                if (Files.exists(packJson)) {
                    try {
                        LocalPackData packData = new LocalPackData();
                        String rel = searchRoot.relativize(path).toString().replace('\\', '/');
                        packData.folderPath = prefix + rel + (rel.endsWith("/") ? "" : "/");

                        String jsonStr = Files.readString(packJson, StandardCharsets.UTF_8);
                        JsonObject json = JsonParser.parseString(jsonStr).getAsJsonObject();
                        if (json.has("name")) packData.name = json.get("name").getAsString();
                        if (json.has("description")) packData.description = json.get("description").getAsString();

                        if (json.has("lang") && json.get("lang").isJsonObject()) {
                            packData.lang = new HashMap<>();
                            JsonObject langObj = json.getAsJsonObject("lang");
                            for (Map.Entry<String, JsonElement> entry : langObj.entrySet()) {
                                if (entry.getValue().isJsonObject()) {
                                    Map<String, String> translations = new HashMap<>();
                                    for (Map.Entry<String, JsonElement> transEntry : entry.getValue().getAsJsonObject().entrySet()) {
                                        translations.put(transEntry.getKey(), transEntry.getValue().getAsString());
                                    }
                                    packData.lang.put(entry.getKey(), translations);
                                }
                            }
                        }

                        Path packPng = path.resolve("ysm-pack.png");
                        if (Files.exists(packPng)) {
                            byte[] data = Files.readAllBytes(packPng);
                            int[] dims = getPngDimensions(data);
                            packData.iconData = data;
                            packData.iconWidth = dims[0];
                            packData.iconHeight = dims[1];
                            packData.iconFormat = 2; // 2=PNG
                        }
                        packs.put(packData.folderPath, packData);
                    } catch (Exception e) {
                        YesSteveModel.LOGGER.error("Failed to load pack metadata: " + packJson, e);
                    }
                }
            });
        } catch (Exception e) {
            YesSteveModel.LOGGER.error("Failed to walk directory for packs: " + searchRoot, e);
        }
    }

    private static int[] getPngDimensions(byte[] data) {
        if (data == null || data.length < 24) return new int[]{0, 0};
        if ((data[0] & 0xFF) != 0x89 || data[1] != 0x50 || data[2] != 0x4E || data[3] != 0x47) return new int[]{0, 0};
        int width = ((data[16] & 0xFF) << 24) | ((data[17] & 0xFF) << 16) | ((data[18] & 0xFF) << 8) | (data[19] & 0xFF);
        int height = ((data[20] & 0xFF) << 24) | ((data[21] & 0xFF) << 16) | ((data[22] & 0xFF) << 8) | (data[23] & 0xFF);
        return new int[]{width, height};
    }

    private record CachedModelFile(ServerModelData data, ModelCacheStore.Reference source) { }

    private static CachedModelFile processAndCacheModel(String modelId, RawYsmModel model, Path localCacheDir, boolean isAuth, Set<String> validCacheFiles) {
        String sha256 = model.properties.sha256;
        if (sha256 == null || sha256.isEmpty()) return null;

        try {
            ModelCacheStore.Reference reference;
            try (YSMByteBuf serialized = YSMBinarySerializer.serializeCache(model);
                 var payload = new YsmCrypt.CachePayload(serialized.toArray(), 32)) {
                reference = CACHE_STORE.write(payload);
                parsedModelHandoff.offer(modelId, reference, model, payload.data().length);
            }
            validCacheFiles.add(reference.file().getFileName().toString());

            boolean isCustomSkinModel = "misc/2_steve".equals(modelId) || "misc/1_alex".equals(modelId); // 对没错就是写死的

            return new CachedModelFile(mapToDataClass(modelId, model, isAuth, isCustomSkinModel), reference);
        } catch (Exception e) {
            failedModelSources.add(modelId.toString());
            YesSteveModel.LOGGER.error("Failed to process and cache model: " + modelId, e);
            return null;
        }
    }


    private static ServerModelData mapToDataClass(String modelId, RawYsmModel raw, boolean isAuth, boolean isCustomSkinModel) {
        return ModelCatalogMetadata.fromModel(modelId, raw, isAuth, isCustomSkinModel);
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
        if (modelId == null || "default".equals(modelId)) return null;
        CatalogFile catalog = loadedCatalog != null ? loadedCatalog : readCatalog();
        // Custom sources overwrite builtins during the normal scan, so inspect custom first here too.
        for (String group : List.of("custom", "built")) {
            CachedModelMetadata cached = catalog.models.get(catalogKey(group, modelId));
            if (cached == null) continue;
            try {
                BuiltinModelSource builtin = group.equals("built") ? BuiltinModelSource.open(FOLDER, false) : null;
                Path root = builtin == null ? FOLDER.toAbsolutePath().normalize() : builtin.root();
                // Older catalogs have no source path. Folder/.ysm entries can still use the fast path.
                Path source = builtin != null ? root.resolve(modelId).normalize()
                        : root.resolve(cached.source != null && cached.source.path != null
                        ? cached.source.path : group + '/' + modelId).normalize();
                if (!source.startsWith(builtin == null ? root.resolve(group) : root) || !Files.exists(source)) return null;
                SourceSnapshot current = builtin == null ? snapshot(source, cached.source, new ConcurrentHashMap<>())
                        : builtin.snapshot(source, cached.source);
                ServerModelData restored = restoreCachedModel(modelId, cached, current, CACHE_LOCAL, false, new HashSet<>());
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
        if (model == null || loadedCatalog == null) return null;
        CachedModelMetadata metadata = loadedCatalog.models.get(catalogKey("custom", modelId));
        if (metadata == null) metadata = loadedCatalog.models.get(catalogKey("built", modelId));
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
    public static Map<String, ModelCacheStore.Reference> getExportSources() {
        if (cacheKey == null) cacheKey = readLegacyCacheKey();
        CatalogFile catalog = loadedCatalog != null ? loadedCatalog : readCatalog();
        Map<String, ModelCacheStore.Reference> result = new LinkedHashMap<>();
        for (String group : List.of("built", "custom")) {
            for (var entry : catalog.models.entrySet()) {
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
        return computeModelSourceState(new SourceScan(), BuiltinModelSource.open(FOLDER, false));
    }

    private static String computeModelSourceState(SourceScan snapshots, BuiltinModelSource builtin) throws IOException {
        MessageDigest digest = newSha256();
        builtin.addState(digest);
        snapshots.addState(CUSTOM, "custom", digest);
        return snapshots.complete() && builtin.scan().complete() ? HexFormat.of().formatHex(digest.digest()) : null;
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
