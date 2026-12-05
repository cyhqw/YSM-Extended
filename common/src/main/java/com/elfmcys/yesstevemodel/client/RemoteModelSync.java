package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.ClientModelManager.RemoteSyncProgress;
import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.model.LocalModelRepository;
import com.elfmcys.yesstevemodel.model.ServerModelManager;
import com.elfmcys.yesstevemodel.model.cache.*;
import com.elfmcys.yesstevemodel.model.format.ServerModelInfo;
import com.elfmcys.yesstevemodel.network.ModelCatalogEntry;
import com.elfmcys.yesstevemodel.network.ModelSyncProtocol;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.network.message.C2SModelSyncPayload;
import com.elfmcys.yesstevemodel.resource.YSMClientMapper;
import com.elfmcys.yesstevemodel.resource.models.ModelPackData;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelResource;
import com.elfmcys.yesstevemodel.security.YSMByteBuf;
import com.elfmcys.yesstevemodel.security.YSMClientCache;
import com.elfmcys.yesstevemodel.security.YsmCrypt;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicBoolean;

/** Ordered protocol/file work; only catalog installation and UI work run on the client thread. */
final class RemoteModelSync {
    private static final long HANDSHAKE_TIMEOUT = TimeUnit.SECONDS.toNanos(60);
    private static final long DOWNLOAD_TIMEOUT = TimeUnit.SECONDS.toNanos(60);
    private static final int MAX_ACTIVE_DOWNLOADS = 4;
    private static final long INSTALL_INTERVAL = TimeUnit.MILLISECONDS.toNanos(200);
    private static final long INDEX_INTERVAL = TimeUnit.SECONDS.toNanos(2);
    private static final int BATCH_SIZE = 32;
    private static final long QUEUE_LIMIT = Math.min(64L << 20, Runtime.getRuntime().maxMemory() / 16);
    private static final RemoteSyncProgress EMPTY_PROGRESS = new RemoteSyncProgress(-1L, 0, 0, 0.0);
    private static final AtomicLong queuedBytes = new AtomicLong();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final ThreadPoolExecutor IO = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
            new LinkedBlockingQueue<>(), task -> {
        Thread thread = new Thread(task, "YSM-Remote-IO"); thread.setDaemon(true); return thread;
    });
    private static volatile Job active;
    private static volatile String progressStatus = "";
    private RemoteModelSync() { }

    static String progressStatus() { return progressStatus; }
    static @Nullable ModelTransferProgress transferFor(String id) {
        Job job = active;
        if (job == null || !job.current()) return null;
        RemoteModel model = job.modelsById.get(id);
        return model == null ? null : model.transfer;
    }
    static @Nullable ModelTransferProgress currentTransfer() {
        Job job = active;
        if (job == null || !job.current()) return null;
        ModelTransferProgress first = null;
        for (RemoteModel model : job.transfers) {
            ModelTransferProgress transfer = model.transfer;
            if (transfer == null || transfer.stage() == ModelTransferProgress.Stage.UNAVAILABLE) continue;
            if (transfer.stage() == ModelTransferProgress.Stage.RECEIVING) return transfer;
            if (first == null || transfer.stage() == ModelTransferProgress.Stage.PROCESSING) first = transfer;
        }
        return first;
    }
    static RemoteSyncProgress syncProgress() {
        Job job = active;
        return job != null && job.current() ? job.catalogProgress : EMPTY_PROGRESS;
    }
    static void requestModel(String id) {
        Job job = active;
        if (job != null && job.current()) IO.execute(() -> job.requestModel(id));
    }
    private static void setProgress(String stage) { progressStatus = stage; }
    private static void setProgress(String stage, String model, String engine) {
        progressStatus = stage + " | " + model + " | " + engine;
    }

    static void reset() {
        Job previous = active; active = null;
        if (previous != null) previous.cancel();
        progressStatus = "";
    }
    static void awaitServerSync(Connection source) {
        reset(); active = new Job(source);
        setProgress("Handshake: waiting for server packet");
    }
    static void onModelsDisabled() {
        Job job = active;
        if (job == null) return;
        IO.execute(() -> {
            if (!job.current()) return;
            for (RemoteModel model : job.models.values()) {
                job.recordDisabledModels(model);
                if (!model.finished && !model.hasEnabledId()) {
                    model.discarded = true;
                    model.transfer = null;
                    deleteTemporary(model.download);
                    model.download = null;
                }
            }
        });
    }
    static void onModelsEnabled(Set<String> ids) {
        Job job = active;
        if (job != null) IO.execute(() -> job.restoreEnabled(ids));
    }
    static void invalidateModel(long session, String id) {
        Job job = active;
        if (job == null) return;
        IO.execute(() -> {
            if (!job.current() || job.session != session || job.index == null) return;
            for (RemoteModel model : job.models.values()) {
                if (model.id.equals(id) || model.aliases.stream().anyMatch(alias -> alias.id.equals(id))) {
                    job.index.remove(model.hash, model.format);
                    job.unsavedModels++;
                    job.saveIndex(true);
                    return;
                }
            }
        });
    }
    static void tick() {
        Job job = active;
        if (job == null || !job.current() || ClientOnlyMode.isActive()) return;
        var listener = Minecraft.getInstance().getConnection();
        if (listener == null || listener.getConnection() != job.connection || !job.connection.isConnected()) { reset(); return; }
        if (job.localWork) return;
        long now = System.nanoTime();
        if ((job.step < 3 || job.offeredVersion != 0) && now - job.lastNetworkProgress >= HANDSHAKE_TIMEOUT) {
            fail(job, new TimeoutException("Server model catalog handshake timed out"));
        } else if (job.transfers.stream().anyMatch(model -> model.hasExpired(now))
                && job.expiryQueued.compareAndSet(false, true)) {
            IO.execute(() -> {
                try { if (job.current()) job.expireDownloads(); }
                catch (Exception error) { fail(job, error); }
                finally { job.expiryQueued.set(false); }
            });
        }
    }
    static void receive(Connection source, ByteBuffer data) {
        ByteBuffer copy = data.duplicate();
        if (!copy.hasRemaining() && copy.position() > 0) copy.flip();
        byte[] bytes = new byte[copy.remaining()]; copy.get(bytes); receive(source, bytes);
    }
    static void receive(Connection source, byte[] packet) {
        if (packet.length == 0 || !NetworkHandler.isConnectionValid(source) || ClientOnlyMode.isActive()) return;
        Job job = active;
        if (job == null || job.connection != source || job.cancelled) return;
        job.lastNetworkProgress = System.nanoTime();
        if (queuedBytes.addAndGet(packet.length) > QUEUE_LIMIT) {
            queuedBytes.addAndGet(-packet.length);
            fail(job, new IllegalStateException("Server model packet queue exceeds memory budget")); return;
        }
        IO.execute(new PacketTask(job, packet));
    }
    private static final class PacketTask implements Runnable {
        final Job job; byte[] packet;
        PacketTask(Job job, byte[] packet) { this.job = job; this.packet = packet; }
        synchronized byte[] take() {
            byte[] result = packet;
            if (result != null) { packet = null; queuedBytes.addAndGet(-result.length); }
            return result;
        }
        @Override public void run() {
            byte[] bytes = take();
            if (bytes == null || !job.current()) return;
            job.runner = Thread.currentThread(); job.localWork = true;
            try { job.receive(bytes); }
            catch (InterruptedException error) { Thread.currentThread().interrupt(); }
            catch (Exception error) { fail(job, error); }
            finally {
                job.lastNetworkProgress = System.nanoTime();
                job.localWork = false; job.runner = null;
                if (job.cancelled) job.deleteDownloads();
                Thread.interrupted();
            }
        }
    }
    private static final class Job {
        final Connection connection;
        final @Nullable String integratedWorld;
        final boolean onDemandTransfer = GeneralConfig.ON_DEMAND_MODEL_TRANSFER.get();
        final boolean extendedSync = NetworkHandler.serverSupportsModelSyncFragments();
        final Map<UUID, RemoteModel> models = new LinkedHashMap<>();
        volatile Map<String, RemoteModel> modelsById = Map.of();
        final Queue<RemoteModel> transfers = new ConcurrentLinkedQueue<>();
        final Deque<RemoteModel> downloadQueue = new ArrayDeque<>();
        final List<ClientModelManager.RemoteInstallation> pendingInstallations = new ArrayList<>();
        final AtomicBoolean failed = new AtomicBoolean();
        final AtomicBoolean expiryQueued = new AtomicBoolean();
        volatile boolean cancelled, localWork;
        volatile long lastNetworkProgress = System.nanoTime();
        volatile long offeredVersion;
        volatile Thread runner;
        long session, catalogVersion;
        volatile int step = 1;
        volatile RemoteSyncProgress catalogProgress = EMPTY_PROGRESS;
        int unsavedModels;
        long lastInstallation, lastIndexSave;
        byte[] key, responseKey, serverKey, clientKey;
        List<Path> legacyDirectories; Map<UUID, List<Path>> legacyCacheCandidates; String namespace; RemoteModelIndex index;
        Job(Connection connection) {
            this.connection = connection;
            session = ClientModelManager.currentSession();
            var server = Minecraft.getInstance().getSingleplayerServer();
            integratedWorld = connection.isMemoryConnection() && server != null
                    ? ClientOnlySelection.worldKey(server.getWorldPath(LevelResource.ROOT)) : null;
        }
        boolean current() { return active == this && !cancelled && !failed.get(); }
        void check() throws InterruptedException {
            if (!current() || Thread.currentThread().isInterrupted()) throw new InterruptedException();
        }
        void cancel() {
            cancelled = true;
            IO.getQueue().removeIf(task -> {
                if (task instanceof PacketTask packet && packet.job == this) { packet.take(); return true; }
                return false;
            });
            Thread running = runner; if (running != null) running.interrupt();
            IO.execute(this::deleteDownloads);
        }
        void deleteDownloads() { models.values().forEach(model -> deleteTemporary(model.download)); }
        void receive(byte[] packet) throws Exception {
            check();
            setProgress(step == 1 ? "Handshake: decrypting packet" : step == 2 ? "Catalog: decrypting packet" : "Model data: decrypting packet");
            byte[] decrypted = YsmCrypt.decrypt(packet, step == 1 ? YsmCrypt.publicKey : step == 2 ? responseKey : key);
            if (step == 1) { begin(decrypted); return; }
            try (YSMByteBuf buffer = new YSMByteBuf(Unpooled.wrappedBuffer(decrypted))) {
                buffer.skipGarbageHeader();
                int type = buffer.readVarInt();
                if (step == 2 && type == 3) {
                    readCatalog(buffer);
                } else if (step == 3 && type == ModelSyncProtocol.CATALOG_OFFER && extendedSync) {
                    acceptCatalogOffer(buffer);
                } else if (step == 3 && type == ModelSyncProtocol.CATALOG_UPDATE && extendedSync) {
                    long version = buffer.readVarLong();
                    if (version == 0 || version != offeredVersion) throw new IllegalArgumentException("Unexpected model catalog version");
                    startCatalogSession();
                    readCatalog(buffer);
                    catalogVersion = version;
                    offeredVersion = 0;
                } else if (step == 3 && offeredVersion == 0 && type == 5) {
                    readChunkBody(buffer);
                } else if (step == 3 && offeredVersion == 0 && type == 9) {
                    readUnavailableModel(buffer);
                } else {
                    throw new IllegalArgumentException("Unexpected remote model packet type " + type);
                }
            }
        }

        void acceptCatalogOffer(YSMByteBuf input) throws Exception {
            long version = input.readVarLong();
            if (version <= catalogVersion || offeredVersion != 0 || input.getRawBuf().isReadable())
                throw new IllegalArgumentException("Invalid model catalog offer");
            offeredVersion = version;
            saveIndex(true);
            flushInstallations();
            deleteDownloads();
            transfers.clear();
            downloadQueue.clear();
            try (YSMByteBuf output = new YSMByteBuf(Unpooled.buffer())) {
                writeHeader(output);
                output.writeVarInt(ModelSyncProtocol.CATALOG_ACCEPT);
                output.writeVarLong(version);
                send(YsmCrypt.encrypt(output.toArray(), key, false).data());
            }
        }

        void begin(byte[] packet) throws Exception {
            setProgress("Handshake: validating header and 56-byte key");
            byte[] nextKey = new byte[56];
            try (YSMByteBuf buffer = new YSMByteBuf(Unpooled.wrappedBuffer(packet))) {
                buffer.skipGarbageHeader();
                if (buffer.getRawBuf().readUnsignedByte() != 1 || buffer.getRawBuf().readableBytes() != nextKey.length)
                    throw new IllegalArgumentException("Invalid synchronization handshake");
                buffer.getRawBuf().readBytes(nextKey);
            }
            startCatalogSession();
            key = nextKey; step = 2;
            setProgress("Handshake: response sent; waiting for catalog");
            try (YSMByteBuf output = new YSMByteBuf(Unpooled.buffer())) {
                writeHeader(output); output.getRawBuf().writeByte(2).writeByte(0);
                // Version checks reject trailing bytes. Extended peers already tolerate extra Pong fields.
                if (extendedSync) output.getRawBuf().writeInt(ModelSyncProtocol.CATALOG_SWITCH_CAPABILITY);
                var encrypted = YsmCrypt.encrypt(output.toArray(), key, true);
                responseKey = encrypted.nextKey(); send(encrypted.data());
            }
        }

        void startCatalogSession() throws Exception {
            CompletableFuture<Long> started = new CompletableFuture<>();
            Minecraft.getInstance().execute(() -> {
                if (current()) started.complete(ClientModelManager.beginRemoteSync()); else started.cancel(false);
            });
            session = started.get();
            check();
            catalogProgress = new RemoteSyncProgress(session, 0, 0, 0.0);
        }

        void readCatalog(YSMByteBuf buffer) throws Exception {
            setProgress("Catalog: validating header and cache namespace");
            long directoryId = buffer.readVarLong();
            String originalFolder = HexFormat.of().formatHex(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(directoryId).array());
            Set<Path> directories = new LinkedHashSet<>();
            for (String folder : List.of(originalFolder, Long.toHexString(directoryId))) {
                directories.add(LocalModelRepository.CACHE.resolve("client").resolve(folder));
                directories.add(LocalModelRepository.CACHE.resolve(folder));
            }
            legacyDirectories = List.copyOf(directories);
            legacyCacheCandidates = null;
            serverKey = new byte[56]; clientKey = new byte[56];
            buffer.getRawBuf().readBytes(serverKey).readBytes(clientKey);
            var server = Minecraft.getInstance().getCurrentServer();
            String address = integratedWorld != null ? integratedWorld : server == null ? String.valueOf(connection.getRemoteAddress()) : server.ip;
            namespace = RemoteModelIndex.namespace(address, directoryId, serverKey);
            index = new RemoteModelIndex(LocalModelRepository.CACHE_INTERNAL, namespace);
            int count = boundedCount(buffer, "model"); models.clear();
            setProgress("Catalog: reading model entries (" + count + ")");
            pendingInstallations.clear(); unsavedModels = 0;
            lastInstallation = lastIndexSave = System.nanoTime();
            int defaults = 0; Set<String> ids = new HashSet<>();
            for (int i = 0; i < count; i++) {
                ModelCatalogEntry entry = ModelCatalogEntry.read(buffer, NetworkHandler.serverSupportsModelSyncFragments());
                String id = entry.id();
                setProgress("Catalog: reading model entry " + (i + 1) + "/" + count, id, "Java");
                if (!ids.add(id)) throw new IllegalArgumentException("Duplicate remote model ID");
                if ("default".equals(id)) { defaults++; continue; }
                RemoteModel model = new RemoteModel(entry.hash(), entry.legacyFingerprint(), id, entry.authorized(), entry.format());
                RemoteModel existing = models.putIfAbsent(entry.hash(), model);
                if (existing != null) {
                    if (existing.format != model.format || !Objects.equals(existing.contentId, model.contentId)) throw new IllegalArgumentException("Conflicting model identity");
                    existing.aliases.add(model);
                }
            }
            Map<String, RemoteModel> byId = new HashMap<>();
            for (RemoteModel model : models.values()) model.ids().forEach(id -> byId.put(id, model));
            modelsById = Collections.unmodifiableMap(byId);
            Map<UUID, Integer> currentModels = new LinkedHashMap<>();
            Set<String> disabledIds = Set.copyOf(ClientModelBlacklist.disabledModels());
            models.forEach((hash, model) -> {
                currentModels.put(hash, model.format);
                model.cacheIds = index.rememberModelIds(hash, model.format, model.ids(), disabledIds);
            });
            index.retain(currentModels, disabledIds);
            setProgress("Catalog: reading pack resources");
            List<ModelPackData> packs = readPacks(this, buffer); long catalogSession = session; int defaultCount = defaults;
            catalogProgress = new RemoteSyncProgress(session, count, count - defaults, 0.0);
            Minecraft.getInstance().execute(() -> {
                if (!current() || !ClientModelManager.isRemoteSession(catalogSession)) {
                    for (ModelPackData pack : packs) if (pack.getTexture() != null) pack.getTexture().discardPreparedImage();
                    return;
                }
                ClientModelManager.remoteSyncProgress(catalogSession, count);
                for (int i = 0; i < defaultCount; i++) ClientModelManager.remoteDefaultAvailable(catalogSession);
                ClientModelManager.receiveRemoteInventory(catalogSession, ids, packs.toArray(ModelPackData[]::new));
            });
            Map<UUID, List<Path>> legacy = null; List<RemoteModel> requested = new ArrayList<>();
            List<ClientModelManager.RemoteInstallation> ready = new ArrayList<>();
            List<RemoteModel> candidates = new ArrayList<>(models.values());
            int sharedModels = 0;
            candidates.sort(Comparator.comparingInt(model -> isPreferred(model) ? 0 : 1));
            for (RemoteModel model : candidates) {
                check();
                setProgress("Cache index: validating", model.id, "Java");
                if (!model.hasEnabledId()) { finishModel(model); continue; }
                recordDisabledModels(model);
                boolean hit = restoreIntegrated(model, ready);
                if (hit) sharedModels++;
                else hit = restoreIndexed(model, ready);
                if (!hit) {
                    if (legacy == null && (!onDemandTransfer || isPreferred(model))) {
                        setProgress("Legacy cache: scanning", model.id, "Java");
                        legacy = legacyCandidates();
                    }
                    for (Path file : legacy == null ? List.<Path>of() : legacy.getOrDefault(model.hash, List.of())) {
                        check();
                        if (!model.hasEnabledId()) { hit = true; break; }
                        setProgress("Legacy cache: restoring", model.id, "Java");
                        try (var payload = LocalModelRepository.CACHE_STORE.read(new ModelCacheStore.Reference(file, clientKey, model.hash))) {
                            var metadata = metadata(payload);
                            if (!model.hasEnabledId()) { hit = true; break; }
                            var source = LocalModelRepository.CACHE_STORE.write(payload); check();
                            index.put(model.hash, model.format, new RemoteModelIndex.Entry(LocalModelRepository.CACHE_STORE.objectName(source), payload.formatVersion(), metadata, model.cacheIds));
                            model.cachedInfo = metadata.restore();
                            appendInstallations(ready, model, model.cachedInfo, source); hit = true; break;
                        } catch (InterruptedException error) { throw error; }
                        catch (Exception error) { YesSteveModel.LOGGER.debug("[YSM] Cached model requires download: {}", model.id, error); }
                    }
                }
                if (hit || !model.hasEnabledId()) {
                    finishModel(model);
                    if (isPreferred(model)) { install(ready); ready.clear(); flushInstallations(); }
                } else {
                    model.downloadable = true;
                    if (!onDemandTransfer || isPreferred(model)) requested.add(model);
                    else finishModel(model);
                }
            }
            check(); saveIndex(true); install(ready); flushInstallations(); step = 3;
            long modelCatalogSession = session;
            List<ClientModelManager.RemoteCatalogModel> catalog = new ArrayList<>();
            for (RemoteModel model : models.values()) {
                catalog.add(new ClientModelManager.RemoteCatalogModel(model.id, model.authorized, model.cachedInfo));
                for (RemoteModel alias : model.aliases)
                    catalog.add(new ClientModelManager.RemoteCatalogModel(alias.id, alias.authorized, model.cachedInfo));
            }
            Minecraft.getInstance().execute(() -> {
                if (current()) ClientModelManager.receiveRemoteCatalog(modelCatalogSession, catalog);
            });
            if (extendedSync && !requested.isEmpty()) {
                for (RemoteModel model : requested) queueDownload(model, false);
                pumpDownloads();
            } else {
                sendRequests(requested);
            }
            if (integratedWorld != null) YesSteveModel.LOGGER.info("[YSM] Integrated server catalog: {} shared model caches, {} model downloads requested", sharedModels, requested.size());
            if (catalogProgress.pendingModels() == 0) complete();
        }
        boolean restoreIntegrated(RemoteModel model, List<ClientModelManager.RemoteInstallation> ready) {
            if (integratedWorld == null || !Arrays.equals(serverKey, ServerModelManager.serverKey)) return false;
            var definition = ServerModelManager.getModelDefinition(model.id).orElse(null);
            if (definition == null) return false;
            var info = definition.getLoadedModelData();
            long[] hash = YsmCrypt.calculateModelHashes(info.getModelHash(), serverKey);
            if (hash[0] != model.hash.getMostSignificantBits() || hash[1] != model.hash.getLeastSignificantBits()) return false;
            String name = "%016x%016x".formatted(hash[0], hash[1]);
            Path file = ServerModelManager.CACHE_SERVER.resolve(name);
            try {
                var attributes = Files.readAttributes(file, BasicFileAttributes.class);
                if (!attributes.isRegularFile() || attributes.size() == 0) return false;
                var source = new ModelCacheStore.Reference(file, serverKey, model.hash);
                model.cachedInfo = info;
                appendInstallations(ready, model, info, source, name + ':' + attributes.size() + ':' + attributes.lastModifiedTime().toMillis());
                return true;
            } catch (IOException missing) {
                return false;
            }
        }
        boolean restoreIndexed(RemoteModel model, List<ClientModelManager.RemoteInstallation> ready) {
            var entry = index.get(model.hash, model.format);
            if (entry == null) return false;
            try {
                var source = LocalModelRepository.CACHE_STORE.object(entry.object);
                if (LocalModelRepository.CACHE_STORE.verify(source) != entry.format)
                    throw new IllegalArgumentException("Cached model format mismatch");
                if (model.hasEnabledId()) {
                    model.cachedInfo = entry.metadata.restore();
                    appendInstallations(ready, model, model.cachedInfo, source);
                }
                return true;
            } catch (Exception error) {
                index.remove(model.hash, model.format);
                return false;
            }
        }
        void restoreEnabled(Set<String> ids) {
            if (!current() || step != 3) return;
            List<ClientModelManager.RemoteInstallation> ready = new ArrayList<>();
            List<ClientModelManager.RemoteCatalogModel> catalog = new ArrayList<>();
            for (RemoteModel model : ids.stream().map(modelsById::get).filter(Objects::nonNull).distinct().toList()) {
                List<RemoteModel> enabled = new ArrayList<>(model.aliases);
                enabled.add(model);
                enabled.removeIf(entry -> !ids.contains(entry.id) || ClientModelBlacklist.isDisabled(entry.id));
                if (enabled.isEmpty()) continue;
                enabled.forEach(entry -> model.accountedIds.remove(entry.id));
                if (restoreIntegrated(model, ready) || restoreIndexed(model, ready)) continue;
                if (model.finished && !model.ignoreLatePackets) {
                    model.transfer = null;
                    model.requested = false;
                    model.downloadable = true;
                }
                for (RemoteModel entry : enabled)
                    catalog.add(new ClientModelManager.RemoteCatalogModel(entry.id, entry.authorized, null));
                if (!onDemandTransfer) requestModel(enabled.getFirst().id);
            }
            install(ready);
            flushInstallations();
            long enabledSession = session;
            Minecraft.getInstance().execute(() -> { if (current()) ClientModelManager.receiveRemoteCatalog(enabledSession, catalog); });
        }
        void requestModel(String id) {
            if (!current() || step != 3 || offeredVersion != 0 || ClientModelBlacklist.isDisabled(id)) return;
            RemoteModel model = modelsById.get(id);
            if (model == null || !model.downloadable || model.requested || model.ignoreLatePackets || !model.hasEnabledId()) return;
            if (model.queued) {
                downloadQueue.remove(model);
                downloadQueue.addFirst(model);
                return;
            }
            if (restoreLegacy(model)) {
                finishModel(model);
                saveIndex(true);
                flushInstallations();
                return;
            }
            if (model.finished) {
                model.finished = false;
                RemoteSyncProgress progress = catalogProgress;
                catalogProgress = new RemoteSyncProgress(session, progress.totalModels(),
                        progress.pendingModels() + model.catalogEntryCount(), progress.receivingModels());
            }
            try {
                if (extendedSync) {
                    queueDownload(model, true);
                    pumpDownloads();
                } else {
                    sendRequests(List.of(model));
                }
            }
            catch (Exception error) { fail(this, error); }
            setProgress("Model transfer: queued", id, "network");
        }

        void queueDownload(RemoteModel model, boolean foreground) {
            model.queued = true;
            model.transfer = ModelTransferProgress.queued(model.id);
            if (foreground) downloadQueue.addFirst(model); else downloadQueue.addLast(model);
        }

        void pumpDownloads() throws Exception {
            while (transfers.size() < MAX_ACTIVE_DOWNLOADS && !downloadQueue.isEmpty()) {
                RemoteModel model = downloadQueue.removeFirst();
                model.queued = false;
                if (model.hasEnabledId()) sendRequests(List.of(model));
                else {
                    model.transfer = null;
                    finishModel(model);
                }
            }
        }

        void expireDownloads() throws Exception {
            long now = System.nanoTime();
            for (RemoteModel model : transfers) {
                if (!model.hasExpired(now)) continue;
                YesSteveModel.LOGGER.warn("[YSM] Download timed out for {}", model.id);
                model.ignoreLatePackets = true;
                setDownloadUnavailable(model);
                finishDownload(model);
            }
        }

        void readUnavailableModel(YSMByteBuf buffer) throws Exception {
            UUID hash = new UUID(buffer.readVarLong(), buffer.readVarLong());
            RemoteModel model = models.get(hash);
            if (model != null && model.ignoreLatePackets) return;
            if (model == null || !model.requested || model.finished || buffer.getRawBuf().isReadable())
                throw new IllegalArgumentException("Unexpected unavailable model response");
            setDownloadUnavailable(model);
            index.remove(hash, model.format);
            YesSteveModel.LOGGER.warn("[YSM] Server model cache is unavailable for {}", model.id);
            finishDownload(model);
        }

        void setDownloadUnavailable(RemoteModel model) {
            model.downloadable = false;
            model.transfer = ModelTransferProgress.unavailable(model.id);
            deleteTemporary(model.download);
            model.download = null;
        }

        void finishDownload(RemoteModel model) throws Exception {
            model.requested = false;
            model.downloadDeadline = 0;
            RemoteModel next = model.nextInBatch;
            model.nextInBatch = null;
            if (next != null && next.requested && next.downloadDeadline == 0) next.touchDownload();
            finishModel(model);
            if (extendedSync) pumpDownloads();
            if (catalogProgress.pendingModels() == 0) complete();
        }

        boolean restoreLegacy(RemoteModel model) {
            try {
                if (legacyCacheCandidates == null) legacyCacheCandidates = legacyCandidates();
                for (Path file : legacyCacheCandidates.getOrDefault(model.hash, List.of())) {
                    check();
                    try (var payload = LocalModelRepository.CACHE_STORE.read(new ModelCacheStore.Reference(file, clientKey, model.hash))) {
                        var metadata = metadata(payload);
                        var source = LocalModelRepository.CACHE_STORE.write(payload);
                        model.cachedInfo = metadata.restore();
                        index.put(model.hash, model.format, new RemoteModelIndex.Entry(
                                LocalModelRepository.CACHE_STORE.objectName(source), payload.formatVersion(), metadata, model.cacheIds));
                        List<ClientModelManager.RemoteInstallation> ready = new ArrayList<>();
                        appendInstallations(ready, model, model.cachedInfo, source);
                        install(ready);
                        model.downloadable = false;
                        return true;
                    }
                }
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
            } catch (Exception error) {
                YesSteveModel.LOGGER.debug("[YSM] Legacy cache requires download: {}", model.id, error);
            }
            return false;
        }

        void sendRequests(List<RemoteModel> requested) throws Exception {
            try (YSMByteBuf output = new YSMByteBuf(Unpooled.buffer())) {
                writeHeader(output); output.getRawBuf().writeByte(4); output.writeVarInt(requested.size());
                RemoteModel previous = null;
                for (RemoteModel model : requested) {
                    model.requested = true;
                    model.size = 0;
                    model.received = 0;
                    model.discarded = false;
                    model.transfer = ModelTransferProgress.queued(model.id);
                    if (previous == null) model.touchDownload();
                    else previous.nextInBatch = model;
                    previous = model;
                    transfers.add(model);
                    output.writeVarLong(model.hash.getMostSignificantBits());
                    output.writeVarLong(model.hash.getLeastSignificantBits());
                }
                send(YsmCrypt.encrypt(output.toArray(), key, false).data());
            }
        }

        void readChunkBody(YSMByteBuf buffer) throws Exception {
            UUID hash = new UUID(buffer.readVarLong(), buffer.readVarLong()); RemoteModel model = models.get(hash);
            if (model != null && model.ignoreLatePackets) return;
            if (model == null || !model.requested || model.finished) throw new IllegalArgumentException("Unexpected model chunk");
            setProgress("Model transfer: receiving", model.id, "network");
            int size = buffer.readVarInt(), offset = buffer.readVarInt(), length = buffer.readVarInt();
            long limit = DecompressionBudget.shared().limits().modelBytes() + (16L << 20);
            if (size <= 0 || (long) size > limit || offset != model.received || length <= 0
                    || (long) offset + length > size || length != buffer.getRawBuf().readableBytes())
                throw new IllegalArgumentException("Invalid model chunk bounds");
            if (model.size == 0) model.size = size;
            else if (model.size != size) throw new IllegalArgumentException("Model transfer size changed");
            model.touchDownload();
            if (model.discarded || !model.hasEnabledId()) {
                model.discarded = true;
                model.transfer = null;
                deleteTemporary(model.download); model.download = null;
                buffer.getRawBuf().skipBytes(length);
                recordReceivedBytes(model, length);
                if (model.received == size) finishDownload(model);
                return;
            }
            try {
                if (model.download == null) {
                    Files.createDirectories(LocalModelRepository.CACHE_INTERNAL);
                    model.download = Files.createTempFile(LocalModelRepository.CACHE_INTERNAL, ".ysm-download-", ".part");
                }
                byte[] bytes = new byte[length]; buffer.getRawBuf().readBytes(bytes);
                Files.write(model.download, bytes, StandardOpenOption.APPEND);
            } catch (IOException error) {
                YesSteveModel.LOGGER.warn("[YSM] Could not store download for {}", model.id, error);
                model.ignoreLatePackets = true;
                setDownloadUnavailable(model);
                finishDownload(model);
                return;
            }
            recordReceivedBytes(model, length);
            model.transfer = ModelTransferProgress.received(model.id, offset, model.received, size);
            if (model.received < size) return;
            try {
                setProgress("Model transfer: verifying checksum", model.id, "Java");
                byte[] encrypted = ModelCacheStore.readBounded(model.download);
                if (!YsmCrypt.verifyServerCache(encrypted, hash.getMostSignificantBits(), hash.getLeastSignificantBits()))
                    throw new IllegalArgumentException("Downloaded model checksum mismatch");
                if (model.hasEnabledId()) {
                    setProgress("Model cache: decrypting and parsing", model.id, "Java");
                    try (var payload = YsmCrypt.readInPlace(encrypted, serverKey)) {
                        if (model.hasEnabledId()) {
                            setProgress("Model cache: extracting metadata", model.id, "Java");
                            var metadata = metadata(payload); check();
                            if (model.hasEnabledId()) {
                                setProgress("Model cache: persisting", model.id, "Java");
                                var source = LocalModelRepository.CACHE_STORE.write(payload); check();
                                index.put(hash, model.format, new RemoteModelIndex.Entry(LocalModelRepository.CACHE_STORE.objectName(source), payload.formatVersion(), metadata, model.cacheIds));
                                unsavedModels++; saveIndex(false);
                                List<ClientModelManager.RemoteInstallation> ready = new ArrayList<>();
                                model.cachedInfo = metadata.restore();
                                appendInstallations(ready, model, model.cachedInfo, source); install(ready);
                                model.downloadable = false;
                                model.transfer = null;
                            }
                        }
                    }
                }
            } catch (InterruptedException error) { throw error; }
            catch (Exception error) {
                if (model.hasEnabledId()) {
                    index.remove(hash, model.format); unsavedModels++; saveIndex(false);
                    setDownloadUnavailable(model);
                    YesSteveModel.LOGGER.error("[YSM] Failed to load server model {}", model.id, error); long failedSession = session;
                    recordDisabledModels(model);
                    int failedCount = 0;
                    if (!ClientModelBlacklist.isDisabled(model.id) && model.accountedIds.add(model.id)) failedCount++;
                    for (RemoteModel alias : model.aliases)
                        if (!ClientModelBlacklist.isDisabled(alias.id) && model.accountedIds.add(alias.id)) failedCount++;
                    int count = failedCount;
                    Minecraft.getInstance().execute(() -> { if (current()) ClientModelManager.remoteModelsFailed(failedSession, count,
                            Component.literal("YSM could not load server model: " + model.id + "; retry on the next synchronization.")); });
                }
            } finally { deleteTemporary(model.download); model.download = null; }
            finishDownload(model);
        }

        void recordReceivedBytes(RemoteModel model, int length) {
            model.received += length;
            double receivingEntries = (double) model.received * model.catalogEntryCount() / model.size;
            RemoteSyncProgress progress = catalogProgress;
            double receivingModels = progress.receivingModels() + (receivingEntries - model.receivingEntries);
            model.receivingEntries = receivingEntries;
            catalogProgress = new RemoteSyncProgress(session, progress.totalModels(), progress.pendingModels(), receivingModels);
        }

        Map<UUID, List<Path>> legacyCandidates() throws Exception {
            Map<UUID, List<Path>> result = new LinkedHashMap<>();
            for (Path directory : legacyDirectories) {
                if (!Files.isDirectory(directory)) continue;
                try (DirectoryStream<Path> files = Files.newDirectoryStream(directory)) {
                    for (Path file : files) {
                        check();
                        if (!Files.isRegularFile(file)) continue;
                        UUID hash = YSMClientCache.getModelUUIDFromFileName(file.getFileName().toString(), clientKey);
                        RemoteModel model = models.get(hash);
                        if (model != null && model.hasEnabledId()) result.computeIfAbsent(hash, ignored -> new ArrayList<>()).add(file);
                    }
                } catch (IOException error) {
                    YesSteveModel.LOGGER.debug("[YSM] Skipping unreadable legacy cache directory {}", directory, error);
                }
            }
            return result;
        }
        void appendInstallations(List<ClientModelManager.RemoteInstallation> result, RemoteModel model, ServerModelInfo info, ModelCacheStore.Reference source) {
            appendInstallations(result, model, info, source, LocalModelRepository.CACHE_STORE.objectName(source));
        }
        void appendInstallations(List<ClientModelManager.RemoteInstallation> result, RemoteModel model, ServerModelInfo info, ModelCacheStore.Reference source, String contentRevision) {
            String revision = "remote:" + namespace + ':' + contentRevision;
            recordDisabledModels(model);
            if (!ClientModelBlacklist.isDisabled(model.id) && model.accountedIds.add(model.id))
                result.add(new ClientModelManager.RemoteInstallation(model.id, info, source, model.authorized, revision));
            for (RemoteModel alias : model.aliases)
                if (!ClientModelBlacklist.isDisabled(alias.id) && model.accountedIds.add(alias.id))
                    result.add(new ClientModelManager.RemoteInstallation(alias.id, info, source, alias.authorized, revision));
        }
        boolean isPreferred(RemoteModel model) {
            String preferred = ClientModelManager.preferredModelId();
            return model.id.equals(preferred) || model.aliases.stream().anyMatch(alias -> alias.id.equals(preferred));
        }
        void install(List<ClientModelManager.RemoteInstallation> ready) {
            List<ClientModelManager.RemoteInstallation> foreground = ready.stream()
                    .filter(model -> model.id().equals(ClientModelManager.preferredModelId())).toList();
            if (!foreground.isEmpty()) {
                long capturedSession = session;
                Minecraft.getInstance().execute(() -> { if (current()) ClientModelManager.installRemoteModels(capturedSession, foreground); });
            }
            ready.stream().filter(model -> !foreground.contains(model)).forEach(pendingInstallations::add);
            if (pendingInstallations.size() >= BATCH_SIZE || System.nanoTime() - lastInstallation >= INSTALL_INTERVAL)
                flushInstallations();
        }
        void flushInstallations() {
            if (pendingInstallations.isEmpty()) return;
            List<ClientModelManager.RemoteInstallation> snapshot = List.copyOf(pendingInstallations); long capturedSession = session;
            pendingInstallations.clear(); lastInstallation = System.nanoTime();
            Minecraft.getInstance().execute(() -> { if (current()) ClientModelManager.installRemoteModels(capturedSession, snapshot); });
        }
        void recordDisabledModels(RemoteModel model) {
            int skipped = 0;
            if (ClientModelBlacklist.isDisabled(model.id) && model.accountedIds.add(model.id)) skipped++;
            for (RemoteModel alias : model.aliases)
                if (ClientModelBlacklist.isDisabled(alias.id) && model.accountedIds.add(alias.id)) skipped++;
            if (skipped > 0) {
                long capturedSession = session; int count = skipped;
                Minecraft.getInstance().execute(() -> { if (current()) ClientModelManager.remoteModelsSkipped(capturedSession, count); });
            }
        }
        void finishModel(RemoteModel model) {
            if (!model.finished) {
                transfers.remove(model);
                recordDisabledModels(model);
                model.finished = true;
                RemoteSyncProgress progress = catalogProgress;
                int pendingModels = progress.pendingModels() - model.catalogEntryCount();
                double receivingModels = pendingModels == 0 ? 0.0 : Math.max(0.0, progress.receivingModels() - model.receivingEntries);
                model.receivingEntries = 0.0;
                catalogProgress = new RemoteSyncProgress(session, progress.totalModels(), pendingModels, receivingModels);
            }
        }
        void complete() {
            boolean saved = saveIndex(true);
            flushInstallations();
            long capturedSession = session;
            Minecraft.getInstance().execute(() -> { if (current()) ClientModelManager.completeRemoteSync(capturedSession); });
            if (saved) {
                collectLegacyCaches();
                LocalModelRepository.collectUnusedCaches();
            }
        }
        boolean saveIndex(boolean force) {
            if (!current()) return false;
            if (!force && unsavedModels < BATCH_SIZE && System.nanoTime() - lastIndexSave < INDEX_INTERVAL) return false;
            try {
                index.save(); unsavedModels = 0; lastIndexSave = System.nanoTime();
                return true;
            } catch (Exception error) { YesSteveModel.LOGGER.warn("[YSM] Could not save remote metadata index", error); return false; }
        }
        void collectLegacyCaches() {
            Set<String> disabledIds = Set.copyOf(ClientModelBlacklist.disabledModels());
            for (Path directory : legacyDirectories) {
                try {
                    LocalModelRepository.CACHE_STORE.collectLegacyDirectory(LocalModelRepository.CACHE, directory, name -> {
                        UUID hash = YSMClientCache.getModelUUIDFromFileName(name, clientKey);
                        RemoteModel model = models.get(hash);
                        // Old cache names have no model IDs, so hidden disabled models cannot be identified here.
                        if (model == null) return !disabledIds.isEmpty();
                        return model.cacheIds.stream().anyMatch(disabledIds::contains) || index.get(hash, model.format) == null;
                    });
                } catch (IOException error) {
                    YesSteveModel.LOGGER.warn("[YSM] Could not collect legacy server caches in {}", directory, error);
                }
            }
        }
        void send(byte[] bytes) {
            Minecraft.getInstance().execute(() -> {
                if (current() && connection.isConnected() && NetworkHandler.isConnectionValid(connection))
                    NetworkHandler.sendToServer(new C2SModelSyncPayload(bytes));
            });
        }
    }
    private static ModelMetadataSnapshot metadata(YsmCrypt.CachePayload payload) throws Exception {
        return ModelMetadataSnapshot.capture(CachedModelReader.read(payload));
    }
    private static List<ModelPackData> readPacks(Job job, YSMByteBuf buffer) throws Exception {
        int count = boundedCount(buffer, "pack"); List<ModelPackData> packs = new ArrayList<>();
        List<OuterFileTexture> textures = new ArrayList<>();
        boolean accepted = false;
        try {
          for (int i = 0; i < count; i++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            String path = buffer.readString(); jobProgress(job, "Pack resources: reading", path, "Java"); OuterFileTexture texture = null;
            if (buffer.readVarInt() != 0) {
                byte[] bytes = buffer.readByteArray(); int width = buffer.readVarInt(), height = buffer.readVarInt(), format = buffer.readVarInt();
                buffer.readVarInt(); texture = YSMClientMapper.toTexture(bytes, format, width, height);
                textures.add(texture); texture.prepareAsync();
            }
            String name = "", description = "";
            if (buffer.readVarInt() != 0) { name = buffer.readString(); description = buffer.readString(); }
            Map<String, Map<String, String>> translations = new LinkedHashMap<>(); int languages = boundedCount(buffer, "language");
            for (int language = 0; language < languages; language++) {
                String locale = buffer.readString(); Map<String, String> entries = new LinkedHashMap<>(); int size = boundedCount(buffer, "translation");
                for (int entry = 0; entry < size; entry++) entries.put(buffer.readString(), buffer.readString()); translations.put(locale, entries);
            }
            packs.add(new ModelPackData(path, name, description, texture, translations));
          }
          if (buffer.readVarInt() != 0 || buffer.getRawBuf().isReadable())
              throw new IllegalArgumentException("Invalid model catalog terminator");
          accepted = true;
          return packs;
        } finally {
            if (!accepted) textures.forEach(OuterFileTexture::discardPreparedImage);
        }
    }

    private static void jobProgress(Job job, String stage, String target, String engine) {
        if (job.current()) setProgress(stage, target, engine);
    }
    private static int boundedCount(YSMByteBuf buffer, String what) {
        int count = buffer.readVarInt();
        if (count < 0 || count > buffer.getRawBuf().readableBytes()) throw new IllegalArgumentException("Invalid " + what + " count");
        return count;
    }
    private static void fail(Job job, Exception error) {
        if (!job.current() || !job.failed.compareAndSet(false, true)) return;
        YesSteveModel.LOGGER.error("[YSM] Server model synchronization failed", error);
        Minecraft.getInstance().execute(() -> {
            if (active != job || job.cancelled) return;
            NetworkHandler.disableConnection(job.connection); ClientOnlyMode.fallbackToLocal();
        });
    }
    private static void writeHeader(YSMByteBuf output) {
        byte[] garbage = new byte[16 + RANDOM.nextInt(48)]; RANDOM.nextBytes(garbage); output.writeGarbageHeader(garbage.length, garbage);
    }
    private static void deleteTemporary(Path path) {
        if (path != null) try { Files.deleteIfExists(path); } catch (Exception error) { YesSteveModel.LOGGER.debug("[YSM] Could not remove model temporary file", error); }
    }
    private static final class RemoteModel {
        final UUID hash; final String contentId; final String id; final boolean authorized; final int format;
        final List<RemoteModel> aliases = new ArrayList<>();
        final Set<String> accountedIds = new HashSet<>();
        List<String> cacheIds;
        Path download; int size, received; boolean finished, discarded, downloadable, requested, queued, ignoreLatePackets;
        double receivingEntries;
        RemoteModel nextInBatch;
        volatile long downloadDeadline;
        volatile ModelTransferProgress transfer;
        ServerModelInfo cachedInfo;
        RemoteModel(UUID hash, String contentId, String id, boolean authorized, int format) {
            this.hash = hash; this.contentId = contentId; this.id = id; this.authorized = authorized; this.format = format;
        }
        void touchDownload() { downloadDeadline = System.nanoTime() + DOWNLOAD_TIMEOUT; }
        boolean hasExpired(long now) { long deadline = downloadDeadline; return deadline != 0 && now - deadline >= 0; }
        int catalogEntryCount() { return 1 + aliases.size(); }
        boolean hasEnabledId() {
            return !ClientModelBlacklist.isDisabled(id) || aliases.stream().anyMatch(alias -> !ClientModelBlacklist.isDisabled(alias.id));
        }
        List<String> ids() {
            List<String> ids = new ArrayList<>(); ids.add(id);
            for (RemoteModel alias : aliases) ids.add(alias.id);
            return ids;
        }
    }
}
