package com.elfmcys.yesstevemodel.model;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.api.PlatformAPI;
import com.elfmcys.yesstevemodel.config.ServerConfig;
import com.elfmcys.yesstevemodel.mixin.ServerCommonPacketListenerImplAccessor;
import com.elfmcys.yesstevemodel.model.ServerModelManager.ServerPackData;
import com.elfmcys.yesstevemodel.model.format.ServerModelData;
import com.elfmcys.yesstevemodel.network.ModelCatalogEntry;
import com.elfmcys.yesstevemodel.network.ModelSyncProtocol;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.network.message.S2CModelSyncPayload;
import com.elfmcys.yesstevemodel.security.YSMByteBuf;
import com.elfmcys.yesstevemodel.security.YsmCrypt;
import com.elfmcys.yesstevemodel.util.ModelDownloadScheduler;
import com.elfmcys.yesstevemodel.util.YSMThreadPool;
import dev.architectury.utils.GameInstance;
import io.netty.buffer.Unpooled;
import net.minecraft.network.Connection;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.TimeUnit;

/** Owns the connection-bound handshake and downloads, not the model repository. */
final class ServerModelSynchronizer {
    private static final int CHUNK_BYTES = 30_720;
    private final Map<UUID, PlayerSyncState> syncStates = new ConcurrentHashMap<>();
    private volatile Catalog latestCatalog;
    private static final AtomicLong catalogVersions = new AtomicLong();
    private final AtomicBoolean retiredCatalog = new AtomicBoolean();
    private final SecureRandom theRandom = new SecureRandom();
    private final ModelDownloadScheduler downloads = YSMThreadPool.downloads(
            () -> {
                int configured = ServerConfig.THREAD_COUNT.get();
                return configured > 0 ? configured : Math.max(2, Runtime.getRuntime().availableProcessors() - 1);
            }, () -> Math.max(1L, ServerConfig.BANDWIDTH_LIMIT.get()) * 131072L);

    record Catalog(long version, byte[] serverKey, Path cacheDirectory, List<ServerModelData> models,
                   List<ServerPackData> packs, Set<String> cacheNames) {
        Catalog(byte[] serverKey, Path cacheDirectory, Collection<ServerModelData> models, Collection<ServerPackData> packs) {
            this(catalogVersions.incrementAndGet(), serverKey.clone(), cacheDirectory, List.copyOf(models), List.copyOf(packs),
                    models.stream().map(model -> cacheName(model.getLoadedModelData().getModelHash(), serverKey))
                            .collect(java.util.stream.Collectors.toUnmodifiableSet()));
        }
    }

    static String cacheName(String modelHash, byte[] key) {
        long[] hash = YsmCrypt.calculateModelHashes(modelHash, key);
        return cacheName(hash);
    }

    private static String cacheName(long[] hash) { return "%016x%016x".formatted(hash[0], hash[1]); }

    private static final class PlayerSyncState {
        final Object sendLock = new Object();
        final Connection connection;
        boolean canSwitchCatalog;
        volatile Catalog catalog;
        volatile Catalog offered;
        final byte[] clientKey;
        byte[] key1;
        byte[] clientNextKey;
        int step;
        final long handshakeDeadline = System.nanoTime() + syncTimeout();
        Set<String> requestedHashes = ConcurrentHashMap.newKeySet();

        // Stable across reconnects so a player's downloaded cache can be reused.
        PlayerSyncState(UUID uuid, Connection connection, Catalog catalog) {
            this.catalog = catalog;
            this.connection = connection;
            try {
                MessageDigest digest = MessageDigest.getInstance("SHA-512");
                digest.update(catalog.serverKey());
                clientKey = Arrays.copyOf(digest.digest(uuid.toString().getBytes(StandardCharsets.US_ASCII)), 56);
            } catch (java.security.NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    void receiveSyncPacket(UUID uuid, Connection connection, byte[] packetBytes) {
        PlayerSyncState state = syncStates.get(uuid);
        if (state == null || state.connection != connection || !NetworkHandler.isConnectionValid(connection)) return;
        YSMThreadPool.submitSync(() -> {
            if (syncStates.get(uuid) == state && NetworkHandler.isConnectionValid(connection)) {
                processSyncPacket(uuid, state, packetBytes);
            }
        });
    }

    private void processSyncPacket(UUID uuid, PlayerSyncState state, byte[] packetBytes) {
        try {
            if (state.step == 0) return;
            byte[] decrypted = YsmCrypt.decrypt(packetBytes, state.key1);
            if (state.step == 1) {
                if (decrypted.length < 56) return;
                int keyOffset = decrypted.length - 56;
                try (YSMByteBuf buf = new YSMByteBuf(Unpooled.wrappedBuffer(decrypted, 0, keyOffset))) {
                    buf.skipGarbageHeader();
                    var inner = buf.getRawBuf();
                    if (inner.readUnsignedByte() != 2) return;
                    state.canSwitchCatalog = NetworkHandler.clientSupportsModelSyncFragments(uuid)
                            && inner.readableBytes() == 5 && inner.readByte() == 0
                            && inner.readInt() == ModelSyncProtocol.CATALOG_SWITCH_CAPABILITY;
                }
                state.clientNextKey = Arrays.copyOfRange(decrypted, keyOffset, decrypted.length);
                state.step = 2;
                sendCatalog(uuid, state, false);
            } else {
                try (YSMByteBuf buf = new YSMByteBuf(Unpooled.wrappedBuffer(decrypted))) {
                    buf.skipGarbageHeader();
                    int packetType = buf.getRawBuf().readUnsignedByte();
                    if (packetType == ModelSyncProtocol.CATALOG_ACCEPT) {
                        acceptCatalog(uuid, state, buf);
                    } else if (packetType == 4 && state.offered == null) {
                        int numRequests = buf.readVarInt();
                        int available = shouldHideModelsFrom(uuid) ? 0 : state.catalog.models().size();
                        if (numRequests < 0 || numRequests > available || numRequests > buf.getRawBuf().readableBytes() / 2) return;
                        List<long[]> requestedHashes = new ArrayList<>(numRequests);
                        for (int i = 0; i < numRequests; i++) {
                            requestedHashes.add(new long[]{buf.readVarLong(), buf.readVarLong()});
                        }
                        state.step = 3;
                        if (!offerLatestCatalog(uuid, state)) sendPacket05(uuid, state, requestedHashes);
                    }
                }
            }
        } catch (Exception e) {
            YesSteveModel.LOGGER.warn("[YSM] Rejected sync packet from {}: {}", uuid, e.toString());
        }
    }

    private boolean isValidState(UUID uuid, PlayerSyncState state) {
        return syncStates.get(uuid) == state && NetworkHandler.isConnectionValid(state.connection);
    }

    void beginSynchronization(Collection<ServerPlayer> players, Catalog catalog) {
        // Called on the server thread: retain this exact connection across queued work and reconnects.
        latestCatalog = catalog;
        for (ServerPlayer player : players) {
            if (!NetworkHandler.isPlayerConnected(player)) continue;
            UUID uuid = player.getUUID();
            Connection connection = ((ServerCommonPacketListenerImplAccessor) player.connection).ysm$getConnection();
            PlayerSyncState existing = syncStates.get(uuid);
            if (existing != null && existing.connection == connection) {
                YSMThreadPool.submitSync(() -> offerLatestCatalog(uuid, existing));
                continue;
            }
            PlayerSyncState state = new PlayerSyncState(uuid, connection, catalog);
            syncStates.put(uuid, state);
            if (existing != null) downloads.cancelInvalid();
            YSMThreadPool.submitSync(() -> {
                if (syncStates.get(uuid) != state || !NetworkHandler.isConnectionValid(state.connection)) return;
                try (YSMByteBuf outBuf = new YSMByteBuf(Unpooled.buffer())) {
                    writeHeader(outBuf);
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

    private boolean offerLatestCatalog(UUID uuid, PlayerSyncState state) {
        Catalog next = latestCatalog;
        if (!state.canSwitchCatalog || state.step != 3 || state.offered != null || next == null
                || next == state.catalog || !isValidState(uuid, state)) return false;
        try (YSMByteBuf output = new YSMByteBuf(Unpooled.buffer())) {
            writeHeader(output);
            output.writeVarInt(ModelSyncProtocol.CATALOG_OFFER);
            output.writeVarLong(next.version());
            byte[] packet = YsmCrypt.encrypt(output.toArray(), state.key1, false).data();
            // The offer is the last packet of the previous catalog. Download workers share this lock.
            boolean sent;
            synchronized (state.sendLock) {
                state.offered = next;
                sent = sendModelData(uuid, state, packet);
            }
            downloads.cancelInvalid();
            return sent;
        } catch (Exception error) {
            YesSteveModel.LOGGER.warn("[YSM] Could not offer a new catalog to {}", uuid, error);
            return false;
        }
    }

    private void acceptCatalog(UUID uuid, PlayerSyncState state, YSMByteBuf input) {
        Catalog next = state.offered;
        if (next == null || input.readVarLong() != next.version() || input.getRawBuf().isReadable()) return;
        synchronized (state.sendLock) {
            state.catalog = next;
            state.requestedHashes = ConcurrentHashMap.newKeySet();
            state.step = 2;
            state.offered = null;
        }
        retiredCatalog.set(true);
        sendCatalog(uuid, state, true);
    }

    boolean takeRetiredCatalog() { return retiredCatalog.getAndSet(false); }

    Set<String> activeCacheNames() {
        Set<Catalog> catalogs = Collections.newSetFromMap(new IdentityHashMap<>());
        for (PlayerSyncState state : syncStates.values()) {
            synchronized (state.sendLock) {
                catalogs.add(state.catalog);
                if (state.offered != null) catalogs.add(state.offered);
            }
        }
        Set<String> names = new HashSet<>();
        catalogs.forEach(catalog -> names.addAll(catalog.cacheNames()));
        return names;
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

    private void sendCatalog(UUID uuid, PlayerSyncState state, boolean update) {
        try (YSMByteBuf outBuf = new YSMByteBuf(Unpooled.buffer())) {
            writeHeader(outBuf);

            outBuf.writeVarInt(update ? ModelSyncProtocol.CATALOG_UPDATE : 3);
            if (update) outBuf.writeVarLong(state.catalog.version());
            outBuf.writeVarLong(0L); // 這個決定了cache資料夾的名稱

            outBuf.getRawBuf().writeBytes(state.catalog.serverKey());
            outBuf.getRawBuf().writeBytes(state.clientKey);

            boolean hidden = shouldHideModelsFrom(uuid);
            List<ServerModelData> allowed = hidden ? List.of() : state.catalog.models();
            outBuf.writeVarInt(allowed.size());
            for (ServerModelData model : allowed) {
                long[] hashes = YsmCrypt.calculateModelHashes(model.getLoadedModelData().getModelHash(), state.catalog.serverKey());
                ModelCatalogEntry.write(outBuf, hashes[0], hashes[1], model.getModelId(), model.isAuth(), model.isCustomSkinModel(), 32);
            }

            Collection<ServerPackData> visiblePacks = hidden ? List.of() : state.catalog.packs();
            outBuf.writeVarInt(visiblePacks.size());
            for (ServerPackData pack : visiblePacks) {
                outBuf.writeString(pack.folderPath);

                // 寫入圖標資訊
                outBuf.writeVarInt(0);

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

            YsmCrypt.EncryptedPacket result = YsmCrypt.encrypt(outBuf.toArray(), update ? state.key1 : state.clientNextKey, false);
            sendModelData(uuid, state, result.data());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void sendPacket05(UUID uuid, PlayerSyncState state, List<long[]> requestedHashes) {
        if (requestedHashes.isEmpty() || shouldHideModelsFrom(uuid)) return;
        Catalog catalog = state.catalog;
        Set<String> reservations = state.requestedHashes;
        List<long[]> requested = new ArrayList<>();
        for (long[] hash : requestedHashes) {
            String key = cacheName(hash);
            if (catalog.cacheNames().contains(key) && reservations.add(key)) requested.add(hash);
        }
        if (requested.isEmpty()) return;
        downloads.submit(new ModelDownloadScheduler.Transfer() {
            int modelIndex;
            int totalSize;
            int offset;
            int chunkSize;
            FileChannel input;
            YSMByteBuf outBuf;
            boolean lastChunk;
            long deadline = System.nanoTime() + syncTimeout();

            @Override
            public boolean bandwidthLimited() {
                return !state.connection.isMemoryConnection();
            }

            private void closeInput() {
                if (input == null) return;
                try {
                    input.close();
                } catch (IOException error) {
                    YesSteveModel.LOGGER.debug("[YSM] Could not close model cache for {}", uuid, error);
                }
                input = null;
            }

            private void releaseBuffers() {
                closeInput();
                if (outBuf != null) {
                    outBuf.close();
                    outBuf = null;
                }
            }

            @Override
            public void close() {
                releaseBuffers();
                while (modelIndex < requested.size()) reservations.remove(cacheName(requested.get(modelIndex++)));
            }

            @Override
            public boolean isValid() {
                return modelIndex < requested.size() && state.catalog == catalog && state.offered == null && isValidState(uuid, state);
            }

            @Override
            public boolean timedOut() { return System.nanoTime() - deadline >= 0; }

            @Override
            public byte[] prepareNext() throws Exception {
                if (modelIndex >= requested.size()) return null;
                long[] hash = requested.get(modelIndex);
                try {
                    if (input == null) {
                        input = FileChannel.open(catalog.cacheDirectory().resolve(cacheName(hash)), StandardOpenOption.READ);
                        long size = input.size();
                        if (size <= 0 || size > Integer.MAX_VALUE) throw new IOException("Model cache size outside wire limits: " + size);
                        totalSize = (int) size;
                        long chunkCount = Math.ceilDiv(size, CHUNK_BYTES);
                        chunkSize = (int) ((size + chunkCount - 1L) / chunkCount);
                        offset = 0;
                    } else if (input.size() != totalSize) throw new IOException("Model cache changed during transfer");
                    int length = Math.min(chunkSize, totalSize - offset);
                    if (outBuf == null) outBuf = new YSMByteBuf(Unpooled.buffer(CHUNK_BYTES + 128));
                    outBuf.getRawBuf().clear();
                    writeHeader(outBuf);
                    outBuf.writeVarInt(5);
                    outBuf.writeVarLong(hash[0]);
                    outBuf.writeVarLong(hash[1]);
                    outBuf.writeVarInt(totalSize);
                    outBuf.writeVarInt(offset);
                    outBuf.writeVarInt(length);
                    for (int remaining = length; remaining > 0;) {
                        int read = outBuf.getRawBuf().writeBytes(input, offset, remaining);
                        if (read <= 0) throw new IOException("Truncated model cache");
                        offset += read;
                        remaining -= read;
                    }
                    lastChunk = offset == totalSize;
                    if (lastChunk) closeInput();
                    return YsmCrypt.encrypt(outBuf.toArray(), state.key1, false).data();
                } catch (IOException error) {
                    closeInput();
                    YesSteveModel.LOGGER.warn("[YSM] Model cache {} could not be sent to {}: {}", cacheName(hash), uuid, error.toString());
                    lastChunk = true;
                    return unavailableModelPacket(hash, state.key1);
                }
            }

            @Override
            public boolean send(@Nullable byte[] packet) throws Exception {
                synchronized (state.sendLock) {
                    if (!isValid()) return false;
                    if (packet == null || timedOut()) {
                        releaseBuffers();
                        packet = unavailableModelPacket(requested.get(modelIndex), state.key1);
                        lastChunk = true;
                    }
                    if (!sendModelData(uuid, state, packet)) return false;
                    deadline = System.nanoTime() + syncTimeout();
                    if (lastChunk) {
                        reservations.remove(cacheName(requested.get(modelIndex++)));
                        closeInput();
                    }
                    return true;
                }
            }

            @Override
            public void failed(Exception error) {
                YesSteveModel.LOGGER.warn("Failed to send model chunks to {}: {}", uuid, error.toString());
            }
        });
    }

    private byte[] unavailableModelPacket(long[] hash, byte[] key) throws Exception {
        try (YSMByteBuf output = new YSMByteBuf(Unpooled.buffer())) {
            writeHeader(output);
            output.writeVarInt(9);
            output.writeVarLong(hash[0]);
            output.writeVarLong(hash[1]);
            return YsmCrypt.encrypt(output.toArray(), key, false).data();
        }
    }

    private void writeHeader(YSMByteBuf output) {
        byte[] garbage = new byte[16 + theRandom.nextInt(48)];
        theRandom.nextBytes(garbage);
        output.writeGarbageHeader(garbage.length, garbage);
    }

    private boolean sendModelData(UUID uuid, PlayerSyncState state, byte[] data) {
        MinecraftServer server = GameInstance.getServer();
        if (server == null || server.getPlayerList() == null || syncStates.get(uuid) != state) return false;
        ServerPlayer player = server.getPlayerList().getPlayer(uuid);
        if (player == null || !NetworkHandler.isPlayerConnected(player)
                || ((ServerCommonPacketListenerImplAccessor) player.connection).ysm$getConnection() != state.connection) return false;
        NetworkHandler.sendToClientPlayer(new S2CModelSyncPayload(data), player);
        return true;
    }

    private static long syncTimeout() {
        int configured = ServerConfig.PLAYER_SYNC_TIMEOUT.get();
        return TimeUnit.SECONDS.toNanos(configured > 10 ? configured : 120);
    }

    void expireSyncStates() {
        YSMThreadPool.submitSync(() -> {
            long now = System.nanoTime();
            boolean removed = syncStates.entrySet().removeIf(entry -> {
                PlayerSyncState state = entry.getValue();
                boolean expired = !NetworkHandler.isConnectionValid(state.connection)
                        || state.step < 2 && now - state.handshakeDeadline >= 0;
                if (expired && state.catalog != latestCatalog) retiredCatalog.set(true);
                return expired;
            });
            if (removed) downloads.cancelInvalid();
            downloads.expire();
        });
    }

    void clearSyncState() {
        latestCatalog = null;
        retiredCatalog.set(false);
        syncStates.clear();
        downloads.clear();
    }

    void removePlayer(UUID uuid) {
        PlayerSyncState removed = syncStates.remove(uuid);
        if (removed != null) downloads.cancelInvalid();
        if (removed != null && removed.catalog != latestCatalog) retiredCatalog.set(true);
    }
}
