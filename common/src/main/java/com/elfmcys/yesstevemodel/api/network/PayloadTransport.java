package com.elfmcys.yesstevemodel.api.network;

import com.elfmcys.yesstevemodel.network.NetworkHandler;
import io.netty.buffer.Unpooled;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import com.elfmcys.yesstevemodel.YesSteveModel;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.Function;

/** Shared framing, direction checks and bounded model-transfer reassembly. */
public final class PayloadTransport {
    private static final int FRAGMENT_ID = 255;
    private static final int FRAGMENT_SIZE = 30_000;
    private static final int MAX_PACKET_SIZE = 2 * 1024 * 1024;
    private static final int MAX_FRAGMENT_COUNT = (MAX_PACKET_SIZE + FRAGMENT_SIZE - 1) / FRAGMENT_SIZE;
    private static final int MAX_TRANSFERS = 8;
    private static final long TIMEOUT_NANOS = 30_000_000_000L;
    // Registered during loader initialization, before either side starts handling connections.
    private static final Map<Integer, Codec<?>> codecs = new HashMap<>();
    private static final Map<Class<?>, Integer> ids = new HashMap<>();
    // Client and integrated-server threads share this map; all access holds the class monitor.
    private static final Map<Connection, Map<Integer, Transfer>> transfers = new WeakHashMap<>();
    private static final AtomicInteger nextTransfer = new AtomicInteger();

    private PayloadTransport() {}

    public static <T> void register(int id, Class<T> type, BiConsumer<T, FriendlyByteBuf> encoder,
                                    Function<FriendlyByteBuf, T> decoder, BiConsumer<T, PacketContext> handler,
                                    PacketDirection direction) {
        if (id < 0 || id >= FRAGMENT_ID || codecs.containsKey(id) || ids.containsKey(type)) {
            throw new IllegalArgumentException("Duplicate or invalid YSM packet: " + id);
        }
        codecs.put(id, new Codec<>(type, encoder, decoder, handler, direction));
        ids.put(type, id);
    }

    public static List<YSMPayload> encode(Object packet, PacketDirection direction) {
        return encode(packet, direction, false);
    }

    public static List<YSMPayload> encode(Object packet, PacketDirection direction, boolean allowFragments) {
        Integer id = ids.get(packet.getClass());
        Codec<?> codec = id == null ? null : codecs.get(id);
        if (codec == null || codec.direction != direction) {
            throw new IllegalArgumentException("Invalid YSM packet direction: " + packet.getClass());
        }
        byte[] data;
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buf.writeByte(id);
            codec.encode(packet, buf);
            if (buf.readableBytes() > MAX_PACKET_SIZE) {
                throw new IllegalArgumentException("YSM packet exceeds maximum size");
            }
            data = new byte[buf.readableBytes()];
            buf.readBytes(data);
        } finally {
            buf.release();
        }
        if (!allowFragments || data.length <= FRAGMENT_SIZE) {
            int limit = direction == PacketDirection.PLAY_TO_SERVER ? 32_767 : YSMPayload.MAX_PAYLOAD_SIZE;
            if (data.length > limit) throw new IllegalArgumentException("YSM peer does not support payloads of this size");
            return List.of(new YSMPayload(data));
        }
        return fragment(data);
    }

    /** A single server-thread broadcast. Connections can share bytes, but negotiate framing independently. */
    public static final class Broadcast {
        private final Object packet;
        private List<YSMPayload> plain;
        private List<YSMPayload> fragmented;

        public Broadcast(Object packet) {
            this.packet = packet;
        }

        public Object packet() { return packet; }

        public List<YSMPayload> payloads(UUID receiver) {
            if (plain == null) plain = encode(packet, PacketDirection.PLAY_TO_CLIENT);
            byte[] data = plain.getFirst().data();
            if (data.length <= FRAGMENT_SIZE || !NetworkHandler.clientSupportsModelSyncFragments(receiver)) return plain;
            if (fragmented == null) fragmented = fragment(data);
            return fragmented;
        }
    }

    private static List<YSMPayload> fragment(byte[] data) {
        int transferId = nextTransfer.incrementAndGet();
        int count = (data.length + FRAGMENT_SIZE - 1) / FRAGMENT_SIZE;
        List<YSMPayload> result = new ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            FriendlyByteBuf fragment = new FriendlyByteBuf(Unpooled.buffer());
            try {
                fragment.writeByte(FRAGMENT_ID);
                fragment.writeVarInt(transferId);
                fragment.writeVarInt(index);
                fragment.writeVarInt(count);
                int start = index * FRAGMENT_SIZE;
                int length = Math.min(FRAGMENT_SIZE, data.length - start);
                fragment.writeVarInt(length);
                fragment.writeBytes(data, start, length);
                byte[] bytes = new byte[fragment.readableBytes()];
                fragment.readBytes(bytes);
                result.add(new YSMPayload(bytes));
            } finally {
                fragment.release();
            }
        }
        return result;
    }

    public static void handle(YSMPayload payload, PacketContext context) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(payload.data()));
        try {
            int id = buf.readUnsignedByte();
            if (id == FRAGMENT_ID) {
                if (!NetworkHandler.isConnectionValid(context.getConnection())) return;
                byte[] complete = acceptFragment(buf, context.getConnection());
                if (complete != null) {
                    FriendlyByteBuf reassembled = new FriendlyByteBuf(Unpooled.wrappedBuffer(complete));
                    try {
                        dispatch(reassembled.readUnsignedByte(), reassembled, context);
                    } finally {
                        reassembled.release();
                    }
                }
            } else {
                dispatch(id, buf, context);
            }
        } finally {
            buf.release();
        }
    }

    public static void receive(YSMPayload payload, PacketContext context) {
        // Loader callbacks run on the game thread; malformed inner packets must not escape it.
        runSafely(context, () -> handle(payload, context));
    }

    public static void runSafely(PacketContext context, Runnable task) {
        if (!context.getConnection().isConnected() || NetworkHandler.isConnectionDisabled(context.getConnection())) return;
        try {
            task.run();
        } catch (RuntimeException exception) {
            NetworkHandler.disableConnection(context.getConnection());
            YesSteveModel.LOGGER.warn("[YSM] Disabling model synchronization for this connection; gameplay remains available", exception);
        }
    }

    private static void dispatch(int id, FriendlyByteBuf buf, PacketContext context) {
        Codec<?> codec = codecs.get(id);
        PacketDirection direction = context.isClientSide() ? PacketDirection.PLAY_TO_CLIENT : PacketDirection.PLAY_TO_SERVER;
        if (codec == null || codec.direction != direction) {
            throw new IllegalArgumentException("Invalid YSM packet discriminator: " + id);
        }
        // Version negotiation is the only operation available before the handshake.
        if (id != 51 && id != 52 && !NetworkHandler.isConnectionValid(context.getConnection())) return;
        codec.dispatch(buf, context);
    }

    private static synchronized byte[] acceptFragment(FriendlyByteBuf buf, Connection connection) {
        int transferId = buf.readVarInt();
        int index = buf.readVarInt();
        int count = buf.readVarInt();
        byte[] bytes = buf.readByteArray(FRAGMENT_SIZE);
        if (buf.isReadable() || count < 2 || count > MAX_FRAGMENT_COUNT || index < 0 || index >= count || bytes.length == 0) {
            throw new IllegalArgumentException("Invalid YSM fragment metadata");
        }
        long now = System.nanoTime();
        transfers.entrySet().removeIf(entry -> !entry.getKey().isConnected());
        Map<Integer, Transfer> incoming = transfers.computeIfAbsent(connection, ignored -> new HashMap<>());
        incoming.values().removeIf(transfer -> now - transfer.updated > TIMEOUT_NANOS);
        Transfer transfer = incoming.get(transferId);
        if (transfer == null) {
            if (incoming.size() >= MAX_TRANSFERS) throw new IllegalArgumentException("Too many YSM model transfers");
            transfer = new Transfer(count);
            incoming.put(transferId, transfer);
        }
        if (transfer.parts.length != count) throw new IllegalArgumentException("Inconsistent YSM fragment count");
        transfer.updated = now;
        if (transfer.parts[index] == null) {
            transfer.parts[index] = bytes;
            transfer.size += bytes.length;
            transfer.received++;
            if (transfer.size > MAX_PACKET_SIZE) {
                incoming.remove(transferId);
                throw new IllegalArgumentException("YSM model transfer exceeds maximum size");
            }
        }
        if (transfer.received < count) return null;
        incoming.remove(transferId);
        if (incoming.isEmpty()) transfers.remove(connection);
        byte[] output = new byte[transfer.size];
        int offset = 0;
        for (byte[] part : transfer.parts) {
            System.arraycopy(part, 0, output, offset, part.length);
            offset += part.length;
        }
        return output;
    }

    public static synchronized void clearClientTransfers() {
        transfers.entrySet().removeIf(entry -> !entry.getKey().isConnected()
                || entry.getKey().getReceiving() == net.minecraft.network.protocol.PacketFlow.CLIENTBOUND);
    }

    public static synchronized void clearTransfers(Connection connection) {
        transfers.remove(connection);
    }

    public static List<Packet<?>> toClientboundPackets(Object packet) {
        return toClientboundPackets(packet, false);
    }

    public static List<Packet<?>> toClientboundPackets(Object packet, boolean allowFragments) {
        List<Packet<?>> result = new ArrayList<>();
        for (YSMPayload payload : encode(packet, PacketDirection.PLAY_TO_CLIENT, allowFragments)) {
            result.add(new ClientboundCustomPayloadPacket(payload));
        }
        return result;
    }

    public static Packet<?> toClientboundPacket(Object packet) {
        return single(toClientboundPackets(packet));
    }

    public static Packet<?> toServerboundPacket(Object packet) {
        List<YSMPayload> payloads = encode(packet, PacketDirection.PLAY_TO_SERVER);
        if (payloads.size() != 1) throw new IllegalArgumentException("Use the fragmented YSM send API");
        return new ServerboundCustomPayloadPacket(payloads.getFirst());
    }

    private static Packet<?> single(List<Packet<?>> packets) {
        if (packets.size() != 1) throw new IllegalArgumentException("Use the fragmented YSM send API");
        return packets.getFirst();
    }

    private record Codec<T>(Class<T> type, BiConsumer<T, FriendlyByteBuf> encoder,
                             Function<FriendlyByteBuf, T> decoder, BiConsumer<T, PacketContext> handler,
                             PacketDirection direction) {
        void encode(Object packet, FriendlyByteBuf buf) { encoder.accept(type.cast(packet), buf); }
        void dispatch(FriendlyByteBuf buf, PacketContext context) {
            T packet = decoder.apply(buf);
            if (buf.isReadable()) throw new IllegalArgumentException("Trailing YSM packet data");
            handler.accept(packet, context);
        }
    }

    private static final class Transfer {
        private final byte[][] parts;
        private int received;
        private int size;
        private long updated;
        private Transfer(int count) { parts = new byte[count][]; }
    }
}
