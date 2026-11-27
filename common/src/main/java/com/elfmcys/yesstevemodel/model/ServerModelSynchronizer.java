package com.elfmcys.yesstevemodel.model;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.api.PlatformAPI;
import com.elfmcys.yesstevemodel.config.ServerConfig;
import com.elfmcys.yesstevemodel.mixin.ServerCommonPacketListenerImplAccessor;
import com.elfmcys.yesstevemodel.model.ServerModelManager.ServerPackData;
import com.elfmcys.yesstevemodel.model.format.ServerModelData;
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

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.TimeUnit;

/** Owns the connection-bound handshake and downloads, not the model repository. */
final class ServerModelSynchronizer {
    private final Map<UUID, PlayerSyncState> syncStates = new ConcurrentHashMap<>();
    private final SecureRandom theRandom = new SecureRandom();
    private final ModelDownloadScheduler downloads = YSMThreadPool.downloads(
            () -> {
                int configured = ServerConfig.THREAD_COUNT.get();
                return configured > 0 ? configured : Math.max(2, Runtime.getRuntime().availableProcessors() - 1);
            }, () -> Math.max(1L, ServerConfig.BANDWIDTH_LIMIT.get()) * 131072L);

    record Catalog(byte[] serverKey, Path cacheDirectory, Collection<ServerModelData> models,
                   Collection<ServerPackData> packs) {
        Catalog {
            serverKey = serverKey.clone();
            models = List.copyOf(models);
            packs = List.copyOf(packs);
        }
    }

    static final class PlayerSyncState {
        final Catalog catalog;
        final byte[] clientKey;
        byte[] key1;
        byte[] clientNextKey;
        int step;
        Connection connection;
        volatile boolean downloading;
        final AtomicInteger activeDownloads = new AtomicInteger();
        volatile long lastActivity = System.nanoTime();
        List<ServerModelData> allowedModels = new ArrayList<>();
        final Set<String> requestedHashes = ConcurrentHashMap.newKeySet();

        // Stable across reconnects so a player's downloaded cache can be reused.
        PlayerSyncState(UUID uuid, Catalog catalog) {
            this.catalog = catalog;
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
                } else if (state.step >= 2) {
                    byte[] decrypted = YsmCrypt.decrypt(packetBytes, state.key1);
                    if (decrypted == null) return;

                    try (YSMByteBuf buf = new YSMByteBuf(Unpooled.wrappedBuffer(decrypted))) {
                        buf.skipGarbageHeader();
                        int packetType = buf.getRawBuf().readUnsignedByte();
                        if (packetType == 0x04) {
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
                }
            } catch (Exception e) {
                syncStates.remove(uuid, state);
                YesSteveModel.LOGGER.warn("[YSM] Rejected sync packet from {}: {}", uuid, e.toString());
            }
        }
    }

    private boolean isValidState(UUID uuid, PlayerSyncState state) {
        return syncStates.get(uuid) == state && NetworkHandler.isConnectionValid(state.connection);
    }

    void beginSynchronization(Collection<ServerPlayer> players, Catalog catalog) {
        // Called on the server thread: retain this exact connection across queued work and reconnects.
        for (ServerPlayer player : players) {
            if (!NetworkHandler.isPlayerConnected(player)) continue;
            UUID uuid = player.getUUID();
            PlayerSyncState state = new PlayerSyncState(uuid, catalog);
            state.connection = ((ServerCommonPacketListenerImplAccessor) player.connection).ysm$getConnection();
            if (!shouldHideModelsFrom(uuid)) state.allowedModels.addAll(catalog.models());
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

    private void sendPacket03(UUID uuid, PlayerSyncState state) {
        int garbageLen = 16 + theRandom.nextInt(48);
        byte[] garbage = new byte[garbageLen];
        theRandom.nextBytes(garbage);

        try (YSMByteBuf outBuf = new YSMByteBuf(Unpooled.buffer())) {
            outBuf.writeGarbageHeader(garbageLen, garbage);

            outBuf.writeVarInt(3); // Type
            outBuf.writeVarLong(0L); // 這個決定了cache資料夾的名稱

            outBuf.getRawBuf().writeBytes(state.catalog.serverKey());
            outBuf.getRawBuf().writeBytes(state.clientKey);

            outBuf.writeVarInt(state.allowedModels.size());
            for (ServerModelData model : state.allowedModels) {
                String sha256 = model.getLoadedModelData().getModelHash();
                long[] hashes = YsmCrypt.calculateModelHashes(sha256, state.catalog.serverKey());
                outBuf.writeVarLong(hashes[0]);
                outBuf.writeVarLong(hashes[1]);
                outBuf.writeString(model.getLoadedModelData().getModelHash());
                outBuf.writeString(model.getModelId());
                outBuf.writeVarInt(model.isAuth() ? 1 : 0);
                outBuf.writeVarInt(model.isCustomSkinModel() ? 1 : 0);
                outBuf.writeVarInt(32); // format
            }

            Collection<ServerPackData> visiblePacks = shouldHideModelsFrom(uuid) ? List.of() : state.catalog.packs();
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

            YsmCrypt.EncryptedPacket result = YsmCrypt.encrypt(outBuf.toArray(), state.clientNextKey, false);
            sendModelData(uuid, state, result.data());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private void sendPacket05(UUID uuid, PlayerSyncState state, List<long[]> requestedHashes) {
        if (shouldHideModelsFrom(uuid)) return;
        Set<String> allowedHashes = new HashSet<>();
        for (ServerModelData model : state.allowedModels) {
            long[] hash = YsmCrypt.calculateModelHashes(model.getLoadedModelData().getModelHash(), state.catalog.serverKey());
            allowedHashes.add(String.format("%016x%016x", hash[0], hash[1]));
        }
        List<long[]> requested = new ArrayList<>();
        for (long[] hash : requestedHashes) {
            String key = String.format("%016x%016x", hash[0], hash[1]);
            if (allowedHashes.contains(key) && state.requestedHashes.add(key)) requested.add(hash);
        }
        if (requested.isEmpty()) return;
        state.downloading = true;
        state.activeDownloads.incrementAndGet();
        downloads.submit(new ModelDownloadScheduler.Transfer() {
            int modelIndex;
            int totalSize;
            int offset;
            int chunkSize;
            Path file;
            boolean settled;

            void settle() {
                if (!settled) {
                    settled = true;
                    state.downloading = state.activeDownloads.decrementAndGet() > 0;
                }
            }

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
                        settle();
                        return null;
                    }
                    long[] hash = requested.get(modelIndex);
                    Path next = state.catalog.cacheDirectory().resolve(String.format("%016x%016x", hash[0], hash[1]));
                    if (!Files.isRegularFile(next)) {
                        modelIndex++;
                        return unavailableModelPacket(hash, state.key1);
                    }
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
                settle();
                syncStates.remove(uuid, state);
                YesSteveModel.LOGGER.warn("Failed to send model chunks to {}: {}", uuid, error.toString());
            }
        });
    }

    private byte[] unavailableModelPacket(long[] hash, byte[] key) throws Exception {
        int garbageLen = 16 + theRandom.nextInt(48);
        byte[] garbage = new byte[garbageLen];
        theRandom.nextBytes(garbage);
        try (YSMByteBuf output = new YSMByteBuf(Unpooled.buffer())) {
            output.writeGarbageHeader(garbageLen, garbage);
            output.writeVarInt(9);
            output.writeVarLong(hash[0]);
            output.writeVarLong(hash[1]);
            return YsmCrypt.encrypt(output.toArray(), key, false).data();
        }
    }

    private boolean sendModelData(UUID uuid, PlayerSyncState state, byte[] data) {
        MinecraftServer server = GameInstance.getServer();
        if (server == null || server.getPlayerList() == null || syncStates.get(uuid) != state) return false;
        ServerPlayer player = server.getPlayerList().getPlayer(uuid);
        if (player == null || !NetworkHandler.isPlayerConnected(player)
                || ((ServerCommonPacketListenerImplAccessor) player.connection).ysm$getConnection() != state.connection) return false;
        NetworkHandler.sendToClientPlayer(new S2CModelSyncPayload(data), player);
        state.lastActivity = System.nanoTime();
        return true;
    }

    void expireSyncStates() {
        int configured = ServerConfig.PLAYER_SYNC_TIMEOUT.get();
        long timeout = TimeUnit.SECONDS.toNanos(configured > 10 ? configured : 120);
        long now = System.nanoTime();
        syncStates.entrySet().removeIf(entry -> !NetworkHandler.isConnectionValid(entry.getValue().connection)
                || (!entry.getValue().downloading && now - entry.getValue().lastActivity > timeout));
    }

    void clearSyncState() {
        syncStates.clear();
        downloads.clear();
    }

    void removePlayer(UUID uuid) {
        syncStates.remove(uuid);
    }
}
