package com.elfmcys.yesstevemodel.model;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.model.cache.BuiltinModelSource;
import com.elfmcys.yesstevemodel.model.cache.ModelSourceScanner.SourceSnapshot;
import static com.elfmcys.yesstevemodel.model.cache.ModelSourceScanner.*;
import com.elfmcys.yesstevemodel.capability.AuthModelsCapability;
import com.elfmcys.yesstevemodel.capability.ModelInfoCapability;
import com.elfmcys.yesstevemodel.client.ExportResult;
import com.elfmcys.yesstevemodel.config.ServerConfig;
import com.elfmcys.yesstevemodel.model.format.ServerAnimationInfo;
import com.elfmcys.yesstevemodel.model.format.ServerModelData;
import com.elfmcys.yesstevemodel.model.format.ServerModelInfo;
import com.elfmcys.yesstevemodel.model.format.UUIDComponentData;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.network.message.S2CModelSyncPayload;
import com.elfmcys.yesstevemodel.network.message.S2CSyncAuthModelsPacket;
import com.elfmcys.yesstevemodel.resource.YSMBinaryDeserializer;
import com.elfmcys.yesstevemodel.resource.YSMBinarySerializer;
import com.elfmcys.yesstevemodel.resource.YSMServerMapper;
import com.elfmcys.yesstevemodel.resource.YSMFolderDeserializer;
import com.elfmcys.yesstevemodel.resource.models.MainModelInfo;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.elfmcys.yesstevemodel.util.YSMThreadPool;
import com.google.common.collect.Maps;
import com.google.common.collect.Sets;
import com.elfmcys.yesstevemodel.util.ModelDownloadScheduler;
import com.elfmcys.yesstevemodel.mixin.ServerCommonPacketListenerImplAccessor;
import net.minecraft.network.Connection;
import java.nio.channels.FileChannel;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.architectury.platform.Platform;
import dev.architectury.utils.GameInstance;
import io.netty.buffer.Unpooled;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import com.elfmcys.yesstevemodel.api.PlatformAPI;
import com.elfmcys.yesstevemodel.legacy.YesModelUtils;
import com.elfmcys.yesstevemodel.security.YSMByteBuf;
import com.elfmcys.yesstevemodel.security.YsmCrypt;
import com.elfmcys.yesstevemodel.security.YsmCrypt.CachePayload;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Stream;

public final class ServerModelManager {
    /**
     * 配置相关文件夹
     */
    public static final Path FOLDER = Platform.getConfigFolder().resolve(YesSteveModel.MOD_ID);

    /**
     * 自定义模型所放置的文件夹
     */
    public static final Path CUSTOM = FOLDER.resolve("custom");
    public static final Path AUTH = FOLDER.resolve("auth");
    public static final Path EXPORT = FOLDER.resolve("export");

    /**
     * 生成缓存文件的文件夹
     */
    public static final Path CACHE = FOLDER.resolve("cache");
    public static final Path CACHE_SERVER_INDEX_FILE = CACHE.resolve("server_index");
    public static final Path CACHE_SERVER_CATALOG_FILE = CACHE.resolve("server_catalog.json");
    public static final Path CACHE_SERVER = CACHE.resolve("server");
    public static final Path CACHE_CLIENT = CACHE.resolve("client");

    /**
     * 模型名称 -> 模型额外信息缓存
     * 可以方便的通过此缓存，来判断客户端发来的 MD5 在不在服务端
     * 从而将服务器文件发送给玩家
     * 还可以获取其他服务端模型信息
     */
    private static volatile Map<String, ServerModelData> CACHE_NAME_INFO = Map.of();

    private static IntOpenHashSet modelHashSet = new IntOpenHashSet();

    /**
     * 放置授权模型名称
     */
    private static volatile Set<String> AUTH_MODELS = Set.of();

    private static final Map<UUID, PlayerSyncState> syncStates = new ConcurrentHashMap<>();
    private static final Map<String, ServerPackData> packs = new ConcurrentHashMap<>();
    private static final SecureRandom theRandom = new SecureRandom();
    public static byte[] serverKey;
    private static volatile boolean initialized = false;
    private static volatile String loadedSourceState;
    private static volatile CatalogFile loadedCatalog;
    private static long catalogSize = -1;
    private static long catalogModified = -1;
    private static final Gson GSON = new Gson();
    private static final int CATALOG_VERSION = 2;

    private static final ModelDownloadScheduler DOWNLOADS = YSMThreadPool.downloads(
            () -> {
                int configured = ServerConfig.THREAD_COUNT.get();
                return configured > 0 ? configured : Math.max(2, Runtime.getRuntime().availableProcessors() - 1);
            }, () -> Math.max(1L, ServerConfig.BANDWIDTH_LIMIT.get()) * 131072L);

    public static class ServerPackData {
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

    private static class CachedModelMetadata {
        SourceSnapshot source;
        boolean auth;
        boolean customSkinModel;
        RawYsmModel.RawMetadata metadata;
        RawYsmModel.RawProperties properties;
        RawYsmModel.RawFooter footer;
        int bones;
        int cubes;
        int faces;
        Map<String, String[]> animations;
        Map<String, Map<String, String>> translations;
        String[] textures;
        String[][] projectiles;
        String[][] vehicles;
        long cacheSize;
        long cacheModified;
        transient boolean changed;
        transient ServerModelData restored;
    }

    public static void reloadPacks() throws IOException {
        initialized = false;
        loadedSourceState = null;
        CACHE_NAME_INFO = Map.of();
        AUTH_MODELS = Set.of();
        syncStates.clear();
        DOWNLOADS.clear();

        createFolder(FOLDER);
        createFolder(CUSTOM);
        createFolder(AUTH);
        createFolder(EXPORT);

        createFolder(CACHE);
        createFolder(CACHE_SERVER);
        createFolder(CACHE_CLIENT);

        BuiltinModelSource.initialize(FOLDER);

        Path serverIndex = CACHE_SERVER_INDEX_FILE;
        byte[] serverKeyBytes;

        if (Files.exists(serverIndex)) {
            try {
                String jsonStr = Files.readString(serverIndex, StandardCharsets.UTF_8);
                JsonObject jsonElement = JsonParser.parseString(jsonStr).getAsJsonObject();

                if (jsonElement.get("server_key") != null && jsonElement.get("server_key").getAsJsonPrimitive().isString()) {
                    serverKeyBytes = Base64.getDecoder().decode(jsonElement.get("server_key").getAsString());
                    if (serverKeyBytes.length != 56) {
                        throw new IllegalStateException("ServerKey length must be 56 bytes, but got " + serverKeyBytes.length);
                    }
                } else {
                    serverKeyBytes = new byte[56];
                    new SecureRandom().nextBytes(serverKeyBytes);
                    jsonElement.addProperty("server_key", Base64.getEncoder().encodeToString(serverKeyBytes));
                    Files.writeString(serverIndex, jsonElement.toString(), StandardCharsets.UTF_8);
                }
            } catch (Exception e) {
                serverKeyBytes = new byte[56];
                new SecureRandom().nextBytes(serverKeyBytes);
                JsonObject jsonElement = new JsonObject();
                jsonElement.addProperty("server_key", Base64.getEncoder().encodeToString(serverKeyBytes));
                Files.writeString(serverIndex, jsonElement.toString(), StandardCharsets.UTF_8);
            }
        } else {
            serverKeyBytes = new byte[56];
            new SecureRandom().nextBytes(serverKeyBytes);
            JsonObject jsonElement = new JsonObject();
            jsonElement.addProperty("server_key", Base64.getEncoder().encodeToString(serverKeyBytes));
            Files.writeString(serverIndex, jsonElement.toString(), StandardCharsets.UTF_8);
        }

        serverKey = serverKeyBytes;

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

    static class PlayerSyncState {
        byte[] clientKey = new byte[56];
        byte[] key1;
        byte[] clientNextKey;
        int step = 0;
        Connection connection;
        volatile boolean downloading;
        volatile long lastActivity = System.nanoTime();
        List<ServerModelData> allowedModels = new ArrayList<>();

        // Stable across reconnects so a player's downloaded cache can be reused.
        PlayerSyncState(UUID uuid) {
            try {
                MessageDigest digest = MessageDigest.getInstance("SHA-512");
                digest.update(serverKey);
                clientKey = Arrays.copyOf(digest.digest(uuid.toString().getBytes(StandardCharsets.US_ASCII)), 56);
            } catch (java.security.NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    public static void receiveSyncPacket(UUID uuid, Connection connection, byte[] packetBytes) {
        PlayerSyncState state = syncStates.get(uuid);
        if (state == null || state.connection != connection || !NetworkHandler.isConnectionValid(connection)) return;
        YSMThreadPool.submitSync(() -> {
            if (syncStates.get(uuid) == state && NetworkHandler.isConnectionValid(connection)) {
                processSyncPacket(uuid, state, packetBytes);
            }
        });
    }

    private static void processSyncPacket(UUID uuid, PlayerSyncState state, byte[] packetBytes) {
        synchronized (state) {
            try {
                state.lastActivity = System.nanoTime();

                if (state.step == 1) {
                    // 等待Pong
                    byte[] decrypted = YsmCrypt.decrypt(packetBytes, state.key1);
                    if (decrypted == null || decrypted.length < 56) return;

                    // 客戶端生成的密鑰
                    state.clientNextKey = Arrays.copyOfRange(decrypted, decrypted.length - 56, decrypted.length);
                    byte[] payload = Arrays.copyOfRange(decrypted, 0, decrypted.length - 56);

                    try (YSMByteBuf buf = new YSMByteBuf(Unpooled.wrappedBuffer(payload))) {
                        buf.skipGarbageHeader();
                        if (buf.getRawBuf().readByte() != 0x02) return;
                    }

                    // 發送可用模型
                    state.step = 2;
                    sendPacket03(uuid, state);
                } else if (state.step == 2) {
                    byte[] decrypted = YsmCrypt.decrypt(packetBytes, state.key1);
                    if (decrypted == null) return;

                    try (YSMByteBuf buf = new YSMByteBuf(Unpooled.wrappedBuffer(decrypted))) {
                        buf.skipGarbageHeader();
                        if (buf.getRawBuf().readByte() != 0x04) return;

                        int numRequests = buf.readVarInt();
                        if (numRequests < 0 || numRequests > state.allowedModels.size()) return;
                        List<long[]> requestedHashes = new ArrayList<>();
                        for (int i = 0; i < numRequests; i++) {
                            requestedHashes.add(new long[]{buf.readVarLong(), buf.readVarLong()});
                        }
                        state.step = 3;
                        sendPacket05(uuid, state, requestedHashes);
                    }
                }
            } catch (Exception e) {
                syncStates.remove(uuid, state);
                YesSteveModel.LOGGER.warn("[YSM] Rejected sync packet from {}: {}", uuid, e.toString());
            }
        }
    }

    private static boolean loadModelCatalog(@Nullable Consumer<ModelLoadResult> callback) {
        long begin = System.currentTimeMillis();
        ForkJoinPool pool = createLoadPool();
        try {
            Map<String, ServerModelData> loadedModels = new ConcurrentHashMap<>();
            Set<String> authIds = ConcurrentHashMap.newKeySet();
            Set<String> validCacheFiles = ConcurrentHashMap.newKeySet();
            CatalogFile previousCatalog = readCatalog();
            CatalogFile nextCatalog = new CatalogFile();
            Map<String, CachedModelMetadata> nextCatalogModels = new ConcurrentHashMap<>();
            SourceScan snapshots = new SourceScan();
            BuiltinModelSource builtins = BuiltinModelSource.open(FOLDER, true);

            packs.clear();

            pool.submit(() -> {
                scanBuiltins(builtins, loadedModels, authIds, validCacheFiles, previousCatalog, nextCatalogModels);
                scanSource(CUSTOM, CACHE_SERVER, loadedModels, authIds, validCacheFiles, false, previousCatalog, nextCatalogModels, snapshots);
                scanSource(AUTH, CACHE_SERVER, loadedModels, authIds, validCacheFiles, true, previousCatalog, nextCatalogModels, snapshots);
                return null;
            }).get();

            nextCatalog.models.putAll(nextCatalogModels);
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
                YesSteveModel.LOGGER.warn("Failed to write server model catalog", e);
            }

            try (Stream<Path> stream = Files.list(CACHE_SERVER)) {
                stream.forEach(file -> {
                    if (!validCacheFiles.contains(file.getFileName().toString())) {
                        try { Files.deleteIfExists(file); } catch (Exception ignored) {}
                    }
                });
            } catch (Exception ignored) {}

            YesSteveModel.LOGGER.info("[YSM] Loaded {} models in {}ms", orderedModels.size(), System.currentTimeMillis() - begin);
            ModelLoadResult result = new ModelLoadResult(true, null, orderedModels, authIds.toArray(new String[0]));
            AUTH_MODELS = new HashSet<>(authIds);

            onModelLoadComplete(result, callback);
            return true;
        } catch (Exception e) {
            YesSteveModel.LOGGER.error("[YSM] Model loading failed", e);
            onModelLoadComplete(new ModelLoadResult(false, Component.literal(e.toString()), null, null), callback);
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
        builtin.modelFolders().parallelStream().forEach(path -> processModelFolder(path, root, "", CACHE_SERVER,
                loaded, authIds, validCaches, false, previous, next, scan, "built", null));
        tree.ysmFiles(tree.modelFolders()).parallelStream().filter(builtin::allows).forEach(path ->
                processYsmFile(path, root, "", CACHE_SERVER, loaded, authIds, validCaches, false, previous, next, scan, "built", null));
        tree.zipFiles().parallelStream().filter(builtin::allows).forEach(path ->
                processZip(path, root, CACHE_SERVER, loaded, authIds, validCaches, false, previous, next, scan, "built"));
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
                            YesSteveModel.LOGGER.error("Failed to load model in zip: " + zipFile, e);
                        }
                    }
                } else {
                    scanDirectoryPacks(root, prefix, snapshots);
                    scanDirectoryModels(root, prefix, cacheDir, loaded, authIds, validCaches, isAuth, previousCatalog, nextCatalog, snapshots, sourceGroup, zipFile);
                }
            }
        } catch (Exception e) {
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
                YesSteveModel.LOGGER.error("Failed to load model at: " + dir, e);
            }

            if (rawModel != null) {
                try {
                    registerParsedModel(key, modelId, rawModel, current, cacheDir, loaded, authIds, validCaches, nextCatalog, isAuth);
                } catch (Exception e) {
                    YesSteveModel.LOGGER.error("Failed to process model at: " + dir, e);
                }
            }
        } catch (Exception e) {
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
            byte[] raw = Files.readAllBytes(file);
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
            YesSteveModel.LOGGER.error("Failed to load binary model at: " + file, e);
        }
    }

    private static CatalogFile readCatalog() {
        if (!Files.isRegularFile(CACHE_SERVER_CATALOG_FILE)) return new CatalogFile();
        try {
            BasicFileAttributes attributes = Files.readAttributes(CACHE_SERVER_CATALOG_FILE, BasicFileAttributes.class);
            if (loadedCatalog != null && attributes.size() == catalogSize
                    && attributes.lastModifiedTime().toMillis() == catalogModified) return loadedCatalog;
            try (var reader = Files.newBufferedReader(CACHE_SERVER_CATALOG_FILE, StandardCharsets.UTF_8)) {
                CatalogFile catalog = GSON.fromJson(reader, CatalogFile.class);
                if (catalog == null || catalog.version != CATALOG_VERSION || catalog.models == null) return new CatalogFile();
                catalogSize = attributes.size();
                catalogModified = attributes.lastModifiedTime().toMillis();
                loadedCatalog = catalog;
                return catalog;
            }
        } catch (Exception e) {
            YesSteveModel.LOGGER.warn("Failed to read server model catalog", e);
            return new CatalogFile();
        }
    }

    private static void writeCatalog(CatalogFile catalog) throws IOException {
        com.elfmcys.yesstevemodel.model.cache.ModelCacheStore.writeAtomic(CACHE_SERVER_CATALOG_FILE, GSON.toJson(catalog).getBytes(StandardCharsets.UTF_8));
        BasicFileAttributes attributes = Files.readAttributes(CACHE_SERVER_CATALOG_FILE, BasicFileAttributes.class);
        catalogSize = attributes.size();
        catalogModified = attributes.lastModifiedTime().toMillis();
        catalog.models.values().forEach(metadata -> metadata.changed = false);
    }

    private static String catalogKey(String sourceGroup, String modelId) {
        return sourceGroup + '|' + modelId;
    }

    private static ServerModelData restoreCachedModel(String modelId, @Nullable CachedModelMetadata cached, SourceSnapshot current, Path cacheDir, boolean isAuth, Set<String> validCaches) {
        if (cached == null || cached.source == null || cached.source.fingerprint == null || !cached.source.fingerprint.equals(current.fingerprint) || cached.auth != isAuth || cached.properties == null || cached.properties.sha256 == null || cached.properties.sha256.isEmpty()) return null;
        try {
            long[] hashes = YsmCrypt.calculateModelHashes(cached.properties.sha256, serverKey);
            String cacheFileName = String.format("%016x%016x", hashes[0], hashes[1]);
            Path cacheFile = cacheDir.resolve(cacheFileName);
            BasicFileAttributes attributes = Files.readAttributes(cacheFile, BasicFileAttributes.class);
            if (!attributes.isRegularFile() || attributes.size() != cached.cacheSize
                    || attributes.lastModifiedTime().toMillis() != cached.cacheModified) return null;
            validCaches.add(cacheFileName);
            if (cached.restored != null) return cached.restored;

            RawYsmModel raw = new RawYsmModel();
            raw.metadata = cached.metadata != null ? cached.metadata : new RawYsmModel.RawMetadata();
            raw.properties = cached.properties;
            raw.footer = cached.footer != null ? cached.footer : new RawYsmModel.RawFooter();
            if (cached.translations != null) {
                cached.translations.forEach((locale, values) -> raw.languageFiles.put(locale, new RawYsmModel.RawLanguageFile("", values)));
            }
            ServerModelInfo info = YSMServerMapper.buildModelInfo(raw, new MainModelInfo(cached.bones, cached.cubes, cached.faces));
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
        ServerModelData data = processAndCacheModel(modelId, raw, cacheDir, isAuth, validCaches);
        if (data == null) return;
        loaded.put(modelId, data);
        if (isAuth) authIds.add(modelId);
        try {
            CachedModelMetadata metadata = createCachedMetadata(modelId, raw, source, cacheDir, isAuth);
            nextCatalog.put(key, metadata);
        } catch (IOException e) {
            YesSteveModel.LOGGER.warn("Failed to cache model metadata: " + modelId, e);
        }
    }

    private static CachedModelMetadata createCachedMetadata(String modelId, RawYsmModel raw, SourceSnapshot source, Path cacheDir, boolean isAuth) throws IOException {
        CachedModelMetadata cached = new CachedModelMetadata();
        cached.source = source;
        cached.auth = isAuth;
        cached.customSkinModel = "misc/2_steve".equals(modelId) || "misc/1_alex".equals(modelId);
        cached.metadata = copyMetadata(raw.metadata);
        cached.properties = copyProperties(raw.properties);
        cached.footer = copyFooter(raw.footer);

        if (raw.mainEntity.mainModel != null) {
            cached.bones = raw.mainEntity.mainModel.bones.size();
            for (RawYsmModel.RawBone bone : raw.mainEntity.mainModel.bones) {
                cached.cubes += bone.cubes.size();
                for (RawYsmModel.RawCube cube : bone.cubes) cached.faces += cube.faces.size();
            }
        }
        cached.animations = new LinkedHashMap<>();
        for (Map.Entry<String, RawYsmModel.RawAnimationFile> entry : raw.mainEntity.animationFiles.entrySet()) {
            cached.animations.put(entry.getKey(), entry.getValue().animations.keySet().toArray(new String[0]));
        }
        cached.translations = new LinkedHashMap<>();
        for (Map.Entry<String, RawYsmModel.RawLanguageFile> entry : raw.languageFiles.entrySet()) {
            cached.translations.put(entry.getKey(), new LinkedHashMap<>(entry.getValue().data));
        }
        cached.textures = raw.mainEntity.textures.keySet().toArray(new String[0]);
        cached.projectiles = raw.projectiles.stream().map(value -> value.matchIds != null ? value.matchIds : new String[0]).toArray(String[][]::new);
        cached.vehicles = raw.vehicles.stream().map(value -> value.matchIds != null ? value.matchIds : new String[0]).toArray(String[][]::new);

        long[] hashes = YsmCrypt.calculateModelHashes(raw.properties.sha256, serverKey);
        Path cacheFile = cacheDir.resolve(String.format("%016x%016x", hashes[0], hashes[1]));
        BasicFileAttributes attributes = Files.readAttributes(cacheFile, BasicFileAttributes.class);
        cached.cacheSize = attributes.size();
        cached.cacheModified = attributes.lastModifiedTime().toMillis();
        return cached;
    }

    private static RawYsmModel.RawMetadata copyMetadata(RawYsmModel.RawMetadata source) {
        RawYsmModel.RawMetadata copy = new RawYsmModel.RawMetadata();
        copy.name = source.name;
        copy.tips = source.tips;
        copy.licenseType = source.licenseType;
        copy.licenseDescription = source.licenseDescription;
        copy.links = new LinkedHashMap<>(source.links);
        for (RawYsmModel.RawMetadata.Author author : source.authors) {
            RawYsmModel.RawMetadata.Author item = new RawYsmModel.RawMetadata.Author();
            item.name = author.name;
            item.role = author.role;
            item.comment = author.comment;
            item.contacts = new LinkedHashMap<>(author.contacts);
            item.avatar = author.avatar;
            copy.authors.add(item);
        }
        return copy;
    }

    private static RawYsmModel.RawProperties copyProperties(RawYsmModel.RawProperties source) {
        RawYsmModel.RawProperties copy = new RawYsmModel.RawProperties();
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
        copy.extraAnimations = new LinkedHashMap<>(source.extraAnimations);
        copy.extraAnimationClassifies = new ArrayList<>(source.extraAnimationClassifies);
        copy.extraAnimationButtons = new ArrayList<>(source.extraAnimationButtons);
        return copy;
    }

    private static RawYsmModel.RawFooter copyFooter(RawYsmModel.RawFooter source) {
        RawYsmModel.RawFooter copy = new RawYsmModel.RawFooter();
        copy.version = source.version;
        copy.unkInt1 = source.unkInt1;
        copy.rand = source.rand;
        copy.time = source.time;
        copy.extra = source.extra;
        copy.unkInt2 = source.unkInt2;
        return copy;
    }

    private static void scanDirectoryPacks(Path searchRoot, String prefix, ConcurrentMap<String, SourceSnapshot> snapshots) {
        if (searchRoot == null) return;
        try {
            inventory(searchRoot, snapshots).packDirectories().forEach(path -> {
                Path packJson = path.resolve("ysm-pack.json");
                if (Files.exists(packJson)) {
                    try {
                        ServerPackData packData = new ServerPackData();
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

    private static ServerModelData processAndCacheModel(String modelId, RawYsmModel model, Path serverCacheDir, boolean isAuth, Set<String> validCacheFiles) {
        String sha256 = model.properties.sha256;
        if (sha256 == null || sha256.isEmpty()) return null;

        try {
            long[] hashes = YsmCrypt.calculateModelHashes(sha256, serverKey);
            String cacheFileName = String.format("%016x%016x", hashes[0], hashes[1]);
            Path cacheFile = serverCacheDir.resolve(cacheFileName);
            if (!serverCacheDir.toFile().isDirectory()) {
                Files.createDirectories(serverCacheDir);
            }
            boolean needsUpdate = true;
            if (Files.exists(cacheFile)) {
                byte[] existingData = Files.readAllBytes(cacheFile);
                if (YsmCrypt.verifyServerCache(existingData, hashes[0], hashes[1])) {
                    needsUpdate = false;
                }
            }
            if (needsUpdate) {
                byte[] encryptedCache;
                try (YSMByteBuf serialized = YSMBinarySerializer.serialize(model, 32, true)) {
                    io.netty.buffer.ByteBuf raw = serialized.getRawBuf();
                    if (raw.hasArray()) {
                        int off = raw.arrayOffset() + raw.readerIndex();
                        int len = raw.readableBytes();
                        encryptedCache = YsmCrypt.encryptServerCache(raw.array(), off, len, serverKey, hashes[0], hashes[1]);
                    } else {
                        encryptedCache = YsmCrypt.encryptServerCache(serialized.toArray(), serverKey, hashes[0], hashes[1]);
                    }
                }
                Files.write(cacheFile, encryptedCache);
            }
            validCacheFiles.add(cacheFileName);

            boolean isCustomSkinModel = "misc/2_steve".equals(modelId) || "misc/1_alex".equals(modelId); // 对没错就是写死的

            return mapToDataClass(modelId, model, isAuth, isCustomSkinModel);
        } catch (Exception e) {
            YesSteveModel.LOGGER.error("Failed to process and cache model: " + modelId, e);
            return null;
        }
    }


    private static ServerModelData mapToDataClass(String modelId, RawYsmModel raw, boolean isAuth, boolean isCustomSkinModel) {
        return ModelCatalogMetadata.fromModel(modelId, raw, isAuth, isCustomSkinModel);
    }

    private static void beginSynchronization(Collection<ServerPlayer> players) {
        // Called on the server thread: retain this exact connection across queued work and reconnects.
        for (ServerPlayer player : players) {
            if (!NetworkHandler.isPlayerConnected(player)) continue;
            UUID uuid = player.getUUID();
            PlayerSyncState state = new PlayerSyncState(uuid);
            state.connection = ((ServerCommonPacketListenerImplAccessor) player.connection).ysm$getConnection();
            if (!shouldHideModelsFrom(uuid)) state.allowedModels.addAll(CACHE_NAME_INFO.values());
            syncStates.put(uuid, state);
            YSMThreadPool.submitSync(() -> {
                if (syncStates.get(uuid) != state || !NetworkHandler.isConnectionValid(state.connection)) return;
                try (YSMByteBuf outBuf = new YSMByteBuf(Unpooled.buffer())) {
                    int garbageLen = 16 + theRandom.nextInt(48);
                    byte[] garbage = new byte[garbageLen];
                    theRandom.nextBytes(garbage);
                    outBuf.writeGarbageHeader(garbageLen, garbage);
                    outBuf.writeByte((byte) 0x01);
                    YsmCrypt.EncryptedPacket result = YsmCrypt.encrypt(outBuf.toArray(), YsmCrypt.publicKey, true);
                    state.key1 = result.nextKey();
                    state.step = 1;
                    sendModelData(uuid, state, result.data());
                } catch (Exception e) {
                    syncStates.remove(uuid, state);
                    YesSteveModel.LOGGER.warn("[YSM] Sync initiation failed for {}: {}", uuid, e.toString());
                }
            });
        }
    }

    public static boolean isClientOnlyHost() {
        if (PlatformAPI.isServer()) {
            return false;
        }
        return ClientOnlyHostBridge.isActive();
    }

    private static boolean shouldHideModelsFrom(UUID uuid) {
        return isClientOnlyHost() && !ClientOnlyHostBridge.isLocalHost(uuid);
    }

    private static void sendPacket03(UUID uuid, PlayerSyncState state) {
        int garbageLen = 16 + theRandom.nextInt(48);
        byte[] garbage = new byte[garbageLen];
        theRandom.nextBytes(garbage);

        try (YSMByteBuf outBuf = new YSMByteBuf(Unpooled.buffer())) {
            outBuf.writeGarbageHeader(garbageLen, garbage);

            outBuf.writeVarInt(3); // Type
            outBuf.writeVarLong(0L); // 這個決定了cache資料夾的名稱

            outBuf.getRawBuf().writeBytes(serverKey);
            outBuf.getRawBuf().writeBytes(state.clientKey);

            outBuf.writeVarInt(state.allowedModels.size());
            for (ServerModelData model : state.allowedModels) {
                String sha256 = model.getLoadedModelData().getModelHash();
                long[] hashes = YsmCrypt.calculateModelHashes(sha256, serverKey);
                outBuf.writeVarLong(hashes[0]);
                outBuf.writeVarLong(hashes[1]);
                outBuf.writeString(model.getModelId());
                outBuf.writeVarInt(model.isAuth() ? 1 : 0);
                outBuf.writeVarInt(model.isCustomSkinModel() ? 1 : 0);
                outBuf.writeVarInt(32); // format
            }

            Collection<ServerPackData> visiblePacks = shouldHideModelsFrom(uuid) ? List.of() : packs.values();
            outBuf.writeVarInt(visiblePacks.size());
            for (ServerPackData pack : visiblePacks) {
                outBuf.writeString(pack.folderPath);

                // 寫入圖標資訊
                if (pack.iconData != null) {
                    outBuf.writeVarInt(1);
                    outBuf.writeByteArray(pack.iconData);
                    outBuf.writeVarInt(pack.iconWidth);
                    outBuf.writeVarInt(pack.iconHeight);
                    outBuf.writeVarInt(pack.iconFormat);
                    outBuf.writeVarInt(1); // unkImageData
                } else {
                    outBuf.writeVarInt(0);
                }

                // 寫入基礎資訊
                if (pack.name != null || pack.description != null) {
                    outBuf.writeVarInt(1);
                    outBuf.writeString(pack.name != null ? pack.name : "");
                    outBuf.writeString(pack.description != null ? pack.description : "");
                } else {
                    outBuf.writeVarInt(0);
                }

                // 寫入語言本地化
                if (pack.lang != null && !pack.lang.isEmpty()) {
                    outBuf.writeVarInt(pack.lang.size());
                    for (Map.Entry<String, Map<String, String>> langEntry : pack.lang.entrySet()) {
                        outBuf.writeString(langEntry.getKey());
                        outBuf.writeVarInt(langEntry.getValue().size());
                        for (Map.Entry<String, String> kv : langEntry.getValue().entrySet()) {
                            outBuf.writeString(kv.getKey());
                            outBuf.writeString(kv.getValue());
                        }
                    }
                } else {
                    outBuf.writeVarInt(0);
                }
            }

            outBuf.writeVarInt(0);  // \0

            YsmCrypt.EncryptedPacket result = YsmCrypt.encrypt(outBuf.toArray(), state.clientNextKey, false);
            sendModelData(uuid, state, result.data());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private static void sendPacket05(UUID uuid, PlayerSyncState state, List<long[]> requestedHashes) {
        if (shouldHideModelsFrom(uuid)) return;
        Set<String> allowedHashes = new HashSet<>();
        for (ServerModelData model : state.allowedModels) {
            long[] hash = YsmCrypt.calculateModelHashes(model.getLoadedModelData().getModelHash(), serverKey);
            allowedHashes.add(String.format("%016x%016x", hash[0], hash[1]));
        }
        List<long[]> requested = new ArrayList<>();
        for (long[] hash : requestedHashes) {
            if (allowedHashes.remove(String.format("%016x%016x", hash[0], hash[1]))) requested.add(hash);
        }
        if (requested.isEmpty()) return;
        state.downloading = true;
        DOWNLOADS.submit(new ModelDownloadScheduler.Transfer() {
            int modelIndex;
            int totalSize;
            int offset;
            int chunkSize;
            Path file;

            @Override
            public boolean isValid() {
                return syncStates.get(uuid) == state && NetworkHandler.isConnectionValid(state.connection);
            }

            @Override
            public byte[] prepareNext() throws Exception {
                while (file == null || offset == totalSize) {
                    if (file != null) modelIndex++;
                    file = null;
                    if (modelIndex >= requested.size()) {
                        state.downloading = false;
                        return null;
                    }
                    long[] hash = requested.get(modelIndex);
                    Path next = CACHE_SERVER.resolve(String.format("%016x%016x", hash[0], hash[1]));
                    if (!Files.isRegularFile(next)) { modelIndex++; continue; }
                    long size = Files.size(next);
                    if (size <= 0 || size > Integer.MAX_VALUE) throw new IOException("Model cache size outside wire limits: " + size);
                    totalSize = (int) size;
                    long chunkCount = (size + 30719L) / 30720L;
                    chunkSize = (int) ((size + chunkCount - 1L) / chunkCount);
                    offset = 0;
                    file = next;
                }
                int length = Math.min(chunkSize, totalSize - offset);
                byte[] chunk = new byte[length];
                try (FileChannel input = FileChannel.open(file, StandardOpenOption.READ)) {
                    if (input.size() != totalSize) throw new IOException("Model cache changed during transfer");
                    ByteBuffer target = ByteBuffer.wrap(chunk);
                    while (target.hasRemaining()) {
                        int read = input.read(target, offset + target.position());
                        if (read < 0) throw new IOException("Truncated model cache");
                    }
                }
                long[] hash = requested.get(modelIndex);
                int garbageLen = 16 + theRandom.nextInt(48);
                byte[] garbage = new byte[garbageLen];
                theRandom.nextBytes(garbage);
                try (YSMByteBuf outBuf = new YSMByteBuf(Unpooled.buffer())) {
                    outBuf.writeGarbageHeader(garbageLen, garbage);
                    outBuf.writeVarInt(5);
                    outBuf.writeVarLong(hash[0]);
                    outBuf.writeVarLong(hash[1]);
                    outBuf.writeVarInt(totalSize);
                    outBuf.writeVarInt(offset);
                    outBuf.writeVarInt(length);
                    outBuf.getRawBuf().writeBytes(chunk);
                    byte[] packet = YsmCrypt.encrypt(outBuf.toArray(), state.key1, false).data();
                    offset += length;
                    return packet;
                }
            }

            @Override
            public boolean send(byte[] packet) {
                return sendModelData(uuid, state, packet);
            }

            @Override
            public void failed(Exception error) {
                state.downloading = false;
                syncStates.remove(uuid, state);
                YesSteveModel.LOGGER.warn("Failed to send model chunks to {}: {}", uuid, error.toString());
            }
        });
    }

    public static void exportModel(String modelID, @Nullable String extra, @Nullable Consumer<ExportResult> callback) {
        YSMThreadPool.submit(() -> {
            try {
                ServerModelData modelData = CACHE_NAME_INFO.get(modelID);
                if (modelData == null) {
                    if (callback != null) {
                        callback.accept(new ExportResult(false, Component.translatable("commands.yes_steve_model.export.failure", ": " + modelID + "\n Model not found"), "", "", 0));
                    }
                    return;
                }

                String sha256 = modelData.getLoadedModelData().getModelHash();
                long[] hashes = YsmCrypt.calculateModelHashes(sha256, serverKey);
                String cacheFileName = String.format("%016x%016x", hashes[0], hashes[1]);
                Path cacheFile = CACHE_SERVER.resolve(cacheFileName);

                if (!Files.exists(cacheFile)) {
                    if (callback != null) {
                        callback.accept(new ExportResult(false, Component.literal("Cache file missing for: " + modelID), "", "", 0));
                    }
                    return;
                }

                byte[] cacheData = Files.readAllBytes(cacheFile);
                try (CachePayload cachePayload = YsmCrypt.readInPlace(cacheData, serverKey)) {

                int coreDataLength;
                try (YSMBinaryDeserializer deserializer = new YSMBinaryDeserializer(cachePayload.data(), cachePayload.formatVersion())) {
                    deserializer.deserializeKeepOpen();
                    coreDataLength = deserializer.getReader().getOffset();
                }

                try (YSMByteBuf outBuf = new YSMByteBuf(Unpooled.buffer())) {
                    outBuf.writeDword(cachePayload.formatVersion());
                    outBuf.getRawBuf().writeBytes(cachePayload.data(), 0, coreDataLength);
                    outBuf.writeVarInt(cachePayload.formatVersion()); // version
                    outBuf.writeVarInt(1);
                    byte[] randBytes = new byte[8];
                    theRandom.nextBytes(randBytes);
                    StringBuilder sb = new StringBuilder(16);
                    for (byte b : randBytes) {
                        sb.append(String.format("%02x", b));
                    }
                    outBuf.writeString(sb.toString());
                    outBuf.writeVarLong(java.time.Instant.now().getEpochSecond());
                    outBuf.writeString(extra != null ? extra : "");
                    outBuf.writeVarInt(0);
                    byte[] rawBytes = new byte[outBuf.getRawBuf().readableBytes()];
                    outBuf.getRawBuf().readBytes(rawBytes);
                    byte[] finalEncrypted = YsmCrypt.encryptYsmFile(rawBytes);
                    Path exportPath = EXPORT.resolve(modelID + ".ysm");
                    Files.createDirectories(exportPath.getParent());
                    Files.write(exportPath, finalEncrypted);
                    if (callback != null) {
                        String displayPath = Paths.get("export", modelID + ".ysm").toString();
                        callback.accept(new ExportResult(true, null, displayPath, "", 0));
                    }
                }
                }
            } catch (Exception e) {
                if (callback != null) {
                    callback.accept(new ExportResult(false, Component.literal("Export failed: " + e.getMessage()), "", "", 0));
                }
            }
        });
    }

    public static Optional<ServerModelData> getModelDefinition(String str) {
        return Optional.ofNullable(CACHE_NAME_INFO.get(str));
    }

    public static Map<String, ServerModelData> getServerModelInfo() {
        return CACHE_NAME_INFO;
    }

    public static Set<String> getAuthModels() {
        return AUTH_MODELS;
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
        snapshots.addState(AUTH, "auth", digest);
        return snapshots.complete() && builtin.scan().complete() ? HexFormat.of().formatHex(digest.digest()) : null;
    }

    public static void requestPlayerAuth(ServerPlayer serverPlayer, @Nullable Consumer<UUIDComponentData> consumer) {
        MinecraftServer currentServer = GameInstance.getServer();
        if (currentServer == null || !NetworkHandler.isPlayerConnected(serverPlayer)) return;
        currentServer.execute(() -> {
            beginSynchronization(List.of(serverPlayer));
        });
    }

    public static boolean loadModels(@Nullable Consumer<ModelLoadResult> consumer, @Nullable Consumer<UUIDComponentData> consumer2) {
        Consumer<ModelLoadResult> action = modelLoadResult -> {
            if (consumer != null) {
                consumer.accept(modelLoadResult);
            }
            if (!modelLoadResult.isSuccess()) return;
            MinecraftServer currentServer = GameInstance.getServer();
            if (currentServer == null || currentServer.getPlayerList() == null) {
                return;
            }
            currentServer.execute(() -> {
                if (currentServer.getPlayerList() == null) return;
                List<ServerPlayer> players = currentServer.getPlayerList().getPlayers();
                for (ServerPlayer value : players) {
                    validatePlayerModel(value);
                }
                beginSynchronization(players);
            });
        };
        return loadModelCatalog(action);
    }

    private static void onModelLoadComplete(ModelLoadResult result, @Nullable Consumer<ModelLoadResult> callback) {
        if (result.isSuccess()) {
            IntOpenHashSet hashes = new IntOpenHashSet(result.getModelDefinitions().size());
            result.getModelDefinitions().values().forEach(data -> hashes.add(data.getLoadedModelData().getHashId()));
            modelHashSet = hashes;
            CACHE_NAME_INFO = result.getModelDefinitions();
            AUTH_MODELS = result.getAuthModelIds();
        }
        initialized = result.isSuccess();
        if (callback != null) {
            try {
                callback.accept(result);
            } catch (RuntimeException e) {
                YesSteveModel.LOGGER.error("[YSM] Model load completion callback failed", e);
            }
        }
    }

    public static void syncModelToPlayer(UUID uuid) {
        syncStates.remove(uuid);
    }

    private static boolean sendModelData(UUID uuid, PlayerSyncState state, byte[] data) {
        MinecraftServer server = GameInstance.getServer();
        if (server == null || server.getPlayerList() == null || syncStates.get(uuid) != state) return false;
        ServerPlayer player = server.getPlayerList().getPlayer(uuid);
        if (player == null || !NetworkHandler.isPlayerConnected(player)
                || ((ServerCommonPacketListenerImplAccessor) player.connection).ysm$getConnection() != state.connection) return false;
        NetworkHandler.sendToClientPlayer(new S2CModelSyncPayload(data), player);
        state.lastActivity = System.nanoTime();
        return true;
    }

    public static void expireSyncStates() {
        int configured = ServerConfig.PLAYER_SYNC_TIMEOUT.get();
        long timeout = TimeUnit.SECONDS.toNanos(configured > 10 ? configured : 120);
        long now = System.nanoTime();
        syncStates.entrySet().removeIf(entry -> !NetworkHandler.isConnectionValid(entry.getValue().connection)
                || (!entry.getValue().downloading && now - entry.getValue().lastActivity > timeout));
    }

    public static void clearSyncState() {
        syncStates.clear();
        DOWNLOADS.clear();
    }

    public static Pair<String, String> getDefaultModelConfig() {
        String defaultModelId = ServerConfig.DEFAULT_MODEL_ID.get();
        String defaultTexture = ServerConfig.DEFAULT_MODEL_TEXTURE.get();
        if (defaultTexture.toLowerCase().endsWith(".png") && defaultTexture.length() > 4) {
            defaultTexture = defaultTexture.substring(0, defaultTexture.length() - 4);
        }
        if (!initialized) {
            return Pair.of(defaultModelId, defaultTexture);
        }
        ServerModelData modelData = CACHE_NAME_INFO.get(defaultModelId);
        if (modelData == null || modelData.getModelInfo().getTextures().isEmpty()) {
            return Pair.of("default", "default");
        }
        if (!modelData.getModelInfo().getTextures().contains(defaultTexture)) {
            if (modelData.getModelInfo().getTextures().contains(modelData.getLoadedModelData().getModelProperties().getDefaultTexture())) {
                defaultTexture = modelData.getLoadedModelData().getModelProperties().getDefaultTexture();
            } else {
                defaultTexture = modelData.getModelInfo().getTextures().get(0);
            }
        }
        return Pair.of(defaultModelId, defaultTexture);
    }

    public static void validatePlayerModel(ServerPlayer serverPlayer) {
        if (!CACHE_NAME_INFO.isEmpty()) {
            ModelInfoCapability.get(serverPlayer).ifPresent(modelInfoCap -> {
                AuthModelsCapability.get(serverPlayer).ifPresent(authModelsCap -> {
                    if (authModelsCap.getAuthModels().removeIf(str -> !CACHE_NAME_INFO.containsKey(str))) {
                        NetworkHandler.sendToClientPlayer(new S2CSyncAuthModelsPacket(authModelsCap.getAuthModels()), serverPlayer);
                    }
                    String modelId = modelInfoCap.getModelId();
                    if (!getServerModelInfo().containsKey(modelId) || ((AUTH_MODELS.contains(modelId) && !authModelsCap.containsModel(modelInfoCap.getModelId())) || !CACHE_NAME_INFO.get(modelId).getModelInfo().getTextures().contains(modelInfoCap.getSelectTexture()))) {
                        modelInfoCap.resetToDefault();
                    }
                    modelInfoCap.retainAnimationKeys(modelHashSet);
                });
            });
        }
    }

    public static Map<String, ServerPackData> getPacks() {
        return packs;
    }

}
