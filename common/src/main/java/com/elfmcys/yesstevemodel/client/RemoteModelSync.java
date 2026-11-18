package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.model.LocalModelRepository;
import com.elfmcys.yesstevemodel.model.cache.*;
import com.elfmcys.yesstevemodel.model.format.ServerModelInfo;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.network.message.C2SModelSyncPayload;
import com.elfmcys.yesstevemodel.resource.YSMClientMapper;
import com.elfmcys.yesstevemodel.resource.models.ModelPackData;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import com.elfmcys.yesstevemodel.security.YSMByteBuf;
import com.elfmcys.yesstevemodel.security.YSMClientCache;
import com.elfmcys.yesstevemodel.security.YsmCrypt;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.*;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicBoolean;

/** Ordered protocol/file work; only catalog installation and UI work run on the client thread. */
final class RemoteModelSync {
    private static final long TIMEOUT = TimeUnit.SECONDS.toNanos(60);
    private static final long INSTALL_INTERVAL = TimeUnit.MILLISECONDS.toNanos(200);
    private static final long INDEX_INTERVAL = TimeUnit.SECONDS.toNanos(2);
    private static final int BATCH_SIZE = 32;
    private static final long QUEUE_LIMIT = Math.min(64L << 20, Runtime.getRuntime().maxMemory() / 16);
    private static final AtomicLong queuedBytes = new AtomicLong();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final ThreadPoolExecutor IO = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
            new LinkedBlockingQueue<>(), task -> {
        Thread thread = new Thread(task, "YSM-Remote-IO"); thread.setDaemon(true); return thread;
    });
    private static volatile Job active;
    private RemoteModelSync() { }

    static void reset() {
        Job previous = active; active = null;
        if (previous != null) previous.cancel();
    }
    static void awaitServerSync(Connection source) { reset(); active = new Job(source); }
    static void onModelsDisabled() {
        Job job = active;
        if (job == null) return;
        IO.execute(() -> {
            if (!job.current()) return;
            for (RemoteModel model : job.models.values()) {
                job.recordDisabledModels(model);
                if (!model.finished && !model.hasEnabledId()) {
                    model.discarded = true;
                    deleteTemporary(model.download);
                    model.download = null;
                }
            }
        });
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
        if (job == null || job.cancelled || job.completed || ClientOnlyMode.isActive()) return;
        var listener = Minecraft.getInstance().getConnection();
        if (listener == null || listener.getConnection() != job.connection || !job.connection.isConnected()) { reset(); return; }
        if (!job.localWork && System.nanoTime() - job.lastNetworkProgress > TIMEOUT)
            fail(job, new TimeoutException("Server model synchronization timed out"));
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
        final Map<UUID, RemoteModel> models = new LinkedHashMap<>();
        final List<ClientModelManager.RemoteInstallation> pendingInstallations = new ArrayList<>();
        final AtomicBoolean failed = new AtomicBoolean();
        volatile boolean cancelled, localWork, completed;
        volatile long lastNetworkProgress = System.nanoTime();
        volatile Thread runner;
        long session; int step = 1, pending;
        int unsavedModels;
        long lastInstallation, lastIndexSave;
        byte[] key, responseKey, serverKey, clientKey;
        List<Path> legacyDirectories; String namespace; RemoteModelIndex index;
        Job(Connection connection) { this.connection = connection; session = ClientModelManager.currentSession(); }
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
            if (completed) { completed = false; step = 1; }
            byte[] decrypted = YsmCrypt.decrypt(packet, step == 1 ? YsmCrypt.publicKey : step == 2 ? responseKey : key);
            if (step == 1) { begin(decrypted); return; }
            try (YSMByteBuf buffer = new YSMByteBuf(Unpooled.wrappedBuffer(decrypted))) {
                if (step == 2) readCatalog(buffer); else readChunk(buffer);
            }
        }
        void begin(byte[] packet) throws Exception {
            byte[] nextKey = new byte[56];
            try (YSMByteBuf buffer = new YSMByteBuf(Unpooled.wrappedBuffer(packet))) {
                buffer.skipGarbageHeader();
                if (buffer.getRawBuf().readUnsignedByte() != 1 || buffer.getRawBuf().readableBytes() != nextKey.length)
                    throw new IllegalArgumentException("Invalid synchronization handshake");
                buffer.getRawBuf().readBytes(nextKey);
            }
            CompletableFuture<Long> started = new CompletableFuture<>();
            Minecraft.getInstance().execute(() -> {
                if (current()) started.complete(ClientModelManager.beginRemoteSync()); else started.cancel(false);
            });
            session = started.get(); check();
            key = nextKey; step = 2;
            try (YSMByteBuf output = new YSMByteBuf(Unpooled.buffer())) {
                writeHeader(output); output.getRawBuf().writeByte(2).writeByte(0);
                var encrypted = YsmCrypt.encrypt(output.toArray(), key, true);
                responseKey = encrypted.nextKey(); send(encrypted.data());
            }
        }
        void readCatalog(YSMByteBuf buffer) throws Exception {
            buffer.skipGarbageHeader();
            if (buffer.readVarInt() != 3) throw new IllegalArgumentException("Expected model catalog");
            long directoryId = buffer.readVarLong();
            String originalFolder = HexFormat.of().formatHex(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(directoryId).array());
            Set<Path> directories = new LinkedHashSet<>();
            for (String folder : List.of(originalFolder, Long.toHexString(directoryId))) {
                directories.add(LocalModelRepository.CACHE.resolve("client").resolve(folder));
                directories.add(LocalModelRepository.CACHE.resolve(folder));
            }
            legacyDirectories = List.copyOf(directories);
            serverKey = new byte[56]; clientKey = new byte[56];
            buffer.getRawBuf().readBytes(serverKey).readBytes(clientKey);
            var server = Minecraft.getInstance().getCurrentServer();
            String address = server == null ? String.valueOf(connection.getRemoteAddress()) : server.ip;
            namespace = RemoteModelIndex.namespace(address, directoryId, serverKey);
            index = new RemoteModelIndex(LocalModelRepository.CACHE_INTERNAL, namespace);
            int count = boundedCount(buffer, "model"); pending = count; models.clear();
            pendingInstallations.clear(); unsavedModels = 0;
            lastInstallation = lastIndexSave = System.nanoTime();
            int defaults = 0; Set<String> ids = new HashSet<>();
            for (int i = 0; i < count; i++) {
                UUID hash = new UUID(buffer.readVarLong(), buffer.readVarLong()); String id = buffer.readString();
                boolean authorized = buffer.readVarInt() == 1; buffer.readVarInt(); int format = buffer.readVarInt();
                if (!ids.add(id)) throw new IllegalArgumentException("Duplicate remote model ID");
                if ("default".equals(id)) { pending--; defaults++; continue; }
                RemoteModel model = new RemoteModel(hash, id, authorized, format);
                RemoteModel existing = models.putIfAbsent(hash, model);
                if (existing != null) {
                    if (existing.format != format) throw new IllegalArgumentException("Conflicting model formats");
                    existing.aliases.add(model);
                }
            }
            Map<UUID, Integer> currentModels = new LinkedHashMap<>();
            Set<String> disabledIds = Set.copyOf(ClientModelBlacklist.disabledModels());
            models.forEach((hash, model) -> {
                currentModels.put(hash, model.format);
                model.cacheIds = index.rememberModelIds(hash, model.format, model.ids(), disabledIds);
            });
            index.retain(currentModels, disabledIds);
            List<ModelPackData> packs = readPacks(buffer); long catalogSession = session; int defaultCount = defaults;
            Minecraft.getInstance().execute(() -> {
                if (!current() || !ClientModelManager.isRemoteSession(catalogSession)) {
                    for (ModelPackData pack : packs) if (pack.getTexture() != null) pack.getTexture().discardPreparedImage();
                    return;
                }
                ClientModelManager.remoteSyncProgress(catalogSession, count);
                for (int i = 0; i < defaultCount; i++) ClientModelManager.remoteDefaultAvailable(catalogSession);
                ClientModelManager.receiveRemotePacks(catalogSession, packs.toArray(ModelPackData[]::new));
            });
            Map<UUID, List<Path>> legacy = null; List<RemoteModel> requested = new ArrayList<>();
            List<ClientModelManager.RemoteInstallation> ready = new ArrayList<>();
            List<RemoteModel> candidates = new ArrayList<>(models.values());
            candidates.sort(Comparator.comparingInt(model -> isPreferred(model) ? 0 : 1));
            for (RemoteModel model : candidates) {
                check();
                if (!model.hasEnabledId()) { finishModel(model); continue; }
                recordDisabledModels(model);
                boolean hit = false; var entry = index.get(model.hash, model.format);
                if (entry != null) {
                    try {
                        var source = LocalModelRepository.CACHE_STORE.object(entry.object);
                        if (LocalModelRepository.CACHE_STORE.verify(source) != entry.format)
                            throw new IllegalArgumentException("Cached model format mismatch");
                        if (model.hasEnabledId()) appendInstallations(ready, model, entry.metadata.restore(), source);
                        hit = true;
                    } catch (Exception error) { index.remove(model.hash, model.format); }
                }
                if (!hit) {
                    if (legacy == null) legacy = legacyCandidates();
                    for (Path file : legacy.getOrDefault(model.hash, List.of())) {
                        check();
                        if (!model.hasEnabledId()) { hit = true; break; }
                        try (var nativeLoading = com.elfmcys.yesstevemodel.client.nativecpu.NativeModelLoader.open();
                             var payload = LocalModelRepository.CACHE_STORE.read(new ModelCacheStore.Reference(file, clientKey, model.hash))) {
                            var metadata = metadata(payload);
                            if (!model.hasEnabledId()) { hit = true; break; }
                            var source = LocalModelRepository.CACHE_STORE.write(payload); check();
                            index.put(model.hash, model.format, new RemoteModelIndex.Entry(LocalModelRepository.CACHE_STORE.objectName(source), payload.formatVersion(), metadata, model.cacheIds));
                            appendInstallations(ready, model, metadata.restore(), source); hit = true; break;
                        } catch (InterruptedException error) { throw error; }
                        catch (Exception error) { YesSteveModel.LOGGER.debug("[YSM] Cached model requires download: {}", model.id, error); }
                    }
                }
                if (hit || !model.hasEnabledId()) {
                    finishModel(model);
                    if (isPreferred(model)) { install(ready); ready.clear(); flushInstallations(); }
                } else requested.add(model);
            }
            check(); saveIndex(true); install(ready); flushInstallations(); step = 3;
            // Original YSM accepts this request only once; corrupt candidates are included now.
            try (YSMByteBuf output = new YSMByteBuf(Unpooled.buffer())) {
                writeHeader(output); output.getRawBuf().writeByte(4); output.writeVarInt(requested.size());
                for (RemoteModel model : requested) {
                    output.writeVarLong(model.hash.getMostSignificantBits()); output.writeVarLong(model.hash.getLeastSignificantBits());
                }
                send(YsmCrypt.encrypt(output.toArray(), key, false).data());
            }
            if (pending == 0) complete();
        }
        void readChunk(YSMByteBuf buffer) throws Exception {
            buffer.skipGarbageHeader();
            if (buffer.readVarInt() != 5) throw new IllegalArgumentException("Expected model data");
            UUID hash = new UUID(buffer.readVarLong(), buffer.readVarLong()); RemoteModel model = models.get(hash);
            if (model == null || model.finished) throw new IllegalArgumentException("Unexpected model chunk");
            int size = buffer.readVarInt(), offset = buffer.readVarInt(), length = buffer.readVarInt();
            long limit = DecompressionBudget.shared().limits().modelBytes() + (16L << 20);
            if (size <= 0 || (long) size > limit || offset != model.received || length <= 0
                    || (long) offset + length > size || length != buffer.getRawBuf().readableBytes())
                throw new IllegalArgumentException("Invalid model chunk bounds");
            if (model.size == 0) model.size = size;
            else if (model.size != size) throw new IllegalArgumentException("Model transfer size changed");
            if (model.discarded || !model.hasEnabledId()) {
                model.discarded = true;
                deleteTemporary(model.download); model.download = null;
                buffer.getRawBuf().skipBytes(length); model.received += length;
                if (model.received == size) { finishModel(model); if (pending == 0) complete(); }
                return;
            }
            if (model.download == null) {
                Files.createDirectories(LocalModelRepository.CACHE_INTERNAL);
                model.download = Files.createTempFile(LocalModelRepository.CACHE_INTERNAL, ".ysm-download-", ".part");
            }
            byte[] bytes = new byte[length]; buffer.getRawBuf().readBytes(bytes);
            Files.write(model.download, bytes, StandardOpenOption.APPEND); model.received += length;
            if (model.received < size) return;
            try {
                byte[] encrypted = ModelCacheStore.readBounded(model.download);
                if (!YsmCrypt.verifyServerCache(encrypted, hash.getMostSignificantBits(), hash.getLeastSignificantBits()))
                    throw new IllegalArgumentException("Downloaded model checksum mismatch");
                if (model.hasEnabledId()) try (var nativeLoading = com.elfmcys.yesstevemodel.client.nativecpu.NativeModelLoader.open();
                     var payload = YsmCrypt.readInPlace(encrypted, serverKey)) {
                    if (model.hasEnabledId()) {
                        var metadata = metadata(payload); check();
                        if (model.hasEnabledId()) {
                            var source = LocalModelRepository.CACHE_STORE.write(payload); check();
                            index.put(hash, model.format, new RemoteModelIndex.Entry(LocalModelRepository.CACHE_STORE.objectName(source), payload.formatVersion(), metadata, model.cacheIds));
                            unsavedModels++; saveIndex(false);
                            List<ClientModelManager.RemoteInstallation> ready = new ArrayList<>();
                            appendInstallations(ready, model, metadata.restore(), source); install(ready);
                        }
                    }
                }
            } catch (InterruptedException error) { throw error; }
            catch (Exception error) {
                if (model.hasEnabledId()) {
                    index.remove(hash, model.format); unsavedModels++; saveIndex(false);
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
            finishModel(model); if (pending == 0) complete();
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
            String revision = "remote:" + namespace + ':' + LocalModelRepository.CACHE_STORE.objectName(source);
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
                recordDisabledModels(model);
                model.finished = true; pending -= 1 + model.aliases.size();
            }
        }
        void complete() {
            boolean saved = saveIndex(true);
            flushInstallations();
            completed = true; long capturedSession = session;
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
        if (payload.preprocessed() != null) return ModelMetadataSnapshot.capture(payload.preprocessed().catalog());
        return ModelMetadataSnapshot.capture(CachedModelReader.read(payload));
    }
    private static List<ModelPackData> readPacks(YSMByteBuf buffer) throws Exception {
        int count = boundedCount(buffer, "pack"); List<ModelPackData> packs = new ArrayList<>();
        List<OuterFileTexture> textures = new ArrayList<>();
        boolean accepted = false;
        try {
          for (int i = 0; i < count; i++) {
            if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
            String path = buffer.readString(); OuterFileTexture texture = null;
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
        final UUID hash; final String id; final boolean authorized; final int format;
        final List<RemoteModel> aliases = new ArrayList<>();
        final Set<String> accountedIds = new HashSet<>();
        List<String> cacheIds;
        Path download; int size, received; boolean finished, discarded;
        RemoteModel(UUID hash, String id, boolean authorized, int format) { this.hash = hash; this.id = id; this.authorized = authorized; this.format = format; }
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
