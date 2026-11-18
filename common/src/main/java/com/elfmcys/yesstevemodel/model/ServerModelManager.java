package com.elfmcys.yesstevemodel.model;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.api.PlatformAPI;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.model.cache.BuiltinModelSource;
import com.elfmcys.yesstevemodel.model.cache.ModelCatalogStore;
import com.elfmcys.yesstevemodel.model.cache.ModelPackMetadata;
import com.elfmcys.yesstevemodel.model.cache.ModelSourceTraversal;
import com.elfmcys.yesstevemodel.model.cache.ModelSourceTraversal.ModelSource;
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
import com.elfmcys.yesstevemodel.network.message.S2CSyncAuthModelsPacket;
import com.elfmcys.yesstevemodel.resource.YSMBinaryDeserializer;
import com.elfmcys.yesstevemodel.resource.YSMBinarySerializer;
import com.elfmcys.yesstevemodel.resource.YSMServerMapper;
import com.elfmcys.yesstevemodel.resource.YSMFolderDeserializer;
import com.elfmcys.yesstevemodel.resource.models.MainModelInfo;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.elfmcys.yesstevemodel.util.YSMThreadPool;
import net.minecraft.network.Connection;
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
import org.jetbrains.annotations.Nullable;
import com.elfmcys.yesstevemodel.legacy.YesModelUtils;
import com.elfmcys.yesstevemodel.security.YSMByteBuf;
import com.elfmcys.yesstevemodel.security.YsmCrypt;
import com.elfmcys.yesstevemodel.security.YsmCrypt.CachePayload;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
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

    private static final ServerModelSynchronizer synchronizer = new ServerModelSynchronizer();
    private static final Map<String, ServerPackData> packs = new ConcurrentHashMap<>();
    private static final SecureRandom theRandom = new SecureRandom();
    public static byte[] serverKey;
    private static volatile boolean initialized = false;
    private static volatile String loadedSourceState;
    private static final int CATALOG_VERSION = 2;
    private static final ModelCatalogStore<CatalogFile> catalogStore =
            new ModelCatalogStore<>(CACHE_SERVER_CATALOG_FILE, CATALOG_VERSION, CatalogFile.class);

    public static class ServerPackData extends ModelPackMetadata {}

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
        synchronizer.clearSyncState();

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

    public static void receiveSyncPacket(UUID uuid, Connection connection, byte[] packetBytes) {
        synchronizer.receiveSyncPacket(uuid, connection, packetBytes);
    }

    private static boolean loadModelCatalog(@Nullable Consumer<ModelLoadResult> callback) {
        long begin = System.currentTimeMillis();
        ForkJoinPool pool = createLoadPool();
        try {
            CatalogFile previousCatalog = readCatalog();
            CatalogLoad load = new CatalogLoad(previousCatalog, disabledModels());
            CatalogFile nextCatalog = new CatalogFile();
            SourceScan snapshots = new SourceScan();
            BuiltinModelSource builtins = BuiltinModelSource.open(FOLDER, true);

            packs.clear();

            pool.submit(() -> {
                load.scanBuiltins(builtins);
                load.scan(CUSTOM, false, snapshots);
                load.scan(AUTH, true, snapshots);
                return null;
            }).get();

            nextCatalog.models.putAll(load.next);
            catalogStore.remember(nextCatalog);
            loadedSourceState = load.complete ? computeModelSourceState(snapshots, builtins, load.disabledIds) : null;

            Map<String, ServerModelData> orderedModels = new LinkedHashMap<>();
            load.loaded.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> orderedModels.put(entry.getKey(), entry.getValue()));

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
                    if (!load.validCaches.contains(file.getFileName().toString())) {
                        try { Files.deleteIfExists(file); } catch (Exception ignored) {}
                    }
                });
            } catch (Exception ignored) {}

            YesSteveModel.LOGGER.info("[YSM] Loaded {} models in {}ms", orderedModels.size(), System.currentTimeMillis() - begin);
            ModelLoadResult result = new ModelLoadResult(true, null, orderedModels, load.authIds.toArray(new String[0]));
            AUTH_MODELS = new HashSet<>(load.authIds);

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

    private static final class CatalogLoad {
        final CatalogFile previous;
        final Set<String> disabledIds;
        final Map<String, ServerModelData> loaded = new ConcurrentHashMap<>();
        final Map<String, CachedModelMetadata> next = new ConcurrentHashMap<>();
        final Set<String> validCaches = ConcurrentHashMap.newKeySet();
        final Set<String> authIds = ConcurrentHashMap.newKeySet();
        boolean complete = true;

        CatalogLoad(CatalogFile previous, Set<String> disabledIds) {
            this.previous = previous;
            this.disabledIds = disabledIds;
        }

        void scanBuiltins(BuiltinModelSource builtin) {
            complete &= ModelSourceTraversal.walkParallel(builtin.root(), builtin.scan(), builtin::allows,
                    new SourceLoad("built", false, previous, builtin.scan()));
        }

        void scan(Path root, boolean auth, SourceScan snapshots) {
            complete &= ModelSourceTraversal.walkParallel(root, snapshots, path -> true,
                    new SourceLoad(root.getFileName().toString(), auth, previous, snapshots));
        }

        private final class SourceLoad implements ModelSourceTraversal.Visitor {
            private final String group;
            private final boolean auth;
            private final CatalogFile previous;
            private final SourceScan snapshots;

            SourceLoad(String group, boolean auth, CatalogFile previous, SourceScan snapshots) {
                this.group = group;
                this.auth = auth;
                this.previous = previous;
                this.snapshots = snapshots;
            }

            @Override
            public void model(ModelSource source) {
                try {
                    String key = catalogKey(group, source.id());
                    CachedModelMetadata metadata = previous.models.get(key);
                    if (disabledIds.contains(source.id())) {
                        if (metadata != null) {
                            next.put(key, metadata);
                            if (metadata.properties != null && metadata.properties.sha256 != null) {
                                long[] hashes = YsmCrypt.calculateModelHashes(metadata.properties.sha256, serverKey);
                                validCaches.add("%016x%016x".formatted(hashes[0], hashes[1]));
                            }
                        }
                        return;
                    }
                    SourceSnapshot current = snapshot(source.sourceFile(), metadata == null ? null : metadata.source, snapshots);
                    ServerModelData cached = restoreCachedModel(source.id(), metadata, current, CACHE_SERVER, auth, validCaches);
                    if (cached != null) {
                        metadata.changed = metadata.source != current;
                        metadata.source = current;
                        loaded.put(source.id(), cached);
                        next.put(key, metadata);
                        if (auth) authIds.add(source.id());
                        return;
                    }
                    RawYsmModel raw = parseSource(source.path(), source.binary());
                    ServerModelData data = processAndCacheModel(source.id(), raw, CACHE_SERVER, auth, validCaches);
                    if (data == null) return;
                    loaded.put(source.id(), data);
                    if (auth) authIds.add(source.id());
                    try {
                        next.put(key, createCachedMetadata(source.id(), raw, current, CACHE_SERVER, auth));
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
                YesSteveModel.LOGGER.error("Failed to load model source: " + source, error);
            }
        }
    }

    private static RawYsmModel parseSource(Path path, boolean binary) throws Exception {
        if (!binary) try (YSMFolderDeserializer reader = new YSMFolderDeserializer(path)) { return reader.deserialize(); }
        byte[] bytes = Files.readAllBytes(path);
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

    private static CatalogFile readCatalog() {
        try {
            CatalogFile catalog = catalogStore.read();
            return catalog == null ? new CatalogFile() : catalog;
        } catch (IOException error) {
            YesSteveModel.LOGGER.warn("Failed to read server model catalog", error);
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

    private static void readPack(Path directory, String folderPath) {
        try {
            packs.put(folderPath, ModelPackMetadata.read(directory, folderPath, new ServerPackData()));
        } catch (Exception error) {
            YesSteveModel.LOGGER.error("Failed to load pack metadata: " + directory.resolve("ysm-pack.json"), error);
        }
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
        synchronizer.beginSynchronization(players, new ServerModelSynchronizer.Catalog(
                serverKey, CACHE_SERVER, CACHE_NAME_INFO.values(), packs.values()));
    }

    public static boolean isClientOnlyHost() {
        return ServerModelSynchronizer.isClientOnlyHost();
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
        return computeModelSourceState(new SourceScan(), BuiltinModelSource.open(FOLDER, false), disabledModels());
    }

    private static String computeModelSourceState(SourceScan snapshots, BuiltinModelSource builtin, Set<String> disabledIds) throws IOException {
        MessageDigest digest = newSha256();
        builtin.addState(digest);
        snapshots.addState(CUSTOM, "custom", digest);
        snapshots.addState(AUTH, "auth", digest);
        disabledIds.stream().sorted().forEach(id -> {
            digest.update(("disabled:" + id).getBytes(StandardCharsets.UTF_8));
            digest.update((byte) 0);
        });
        return snapshots.complete() && builtin.scan().complete() ? HexFormat.of().formatHex(digest.digest()) : null;
    }

    private static Set<String> disabledModels() {
        // A dedicated server has no client configuration or client model classes.
        return PlatformAPI.isServer() ? Set.of() : Set.copyOf(GeneralConfig.disabledModels());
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
        synchronizer.removePlayer(uuid);
    }

    public static void expireSyncStates() {
        synchronizer.expireSyncStates();
    }

    public static void clearSyncState() {
        synchronizer.clearSyncState();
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
