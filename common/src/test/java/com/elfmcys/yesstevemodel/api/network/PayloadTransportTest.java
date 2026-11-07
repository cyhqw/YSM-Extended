package com.elfmcys.yesstevemodel.api.network;

import com.elfmcys.yesstevemodel.network.NetworkHandler;
import io.netty.buffer.Unpooled;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PayloadTransportTest {
    private static final List<byte[]> received = new ArrayList<>();
    private final List<Connection> connections = new ArrayList<>();

    @BeforeAll
    static void registerFixturePacket() {
        MinecraftTestBootstrap.initialize();
        PayloadTransport.register(240, TestData.class,
                (packet, buf) -> buf.writeByteArray(packet.bytes),
                buf -> new TestData(buf.readByteArray(2 * 1024 * 1024)),
                (packet, context) -> received.add(packet.bytes), PacketDirection.PLAY_TO_CLIENT);
    }

    @AfterEach
    void clearConnectionState() {
        connections.forEach(connection -> when(connection.isConnected()).thenReturn(false));
        NetworkHandler.resetClientHandshake();
        received.clear();
    }

    @Test
    void largeModelPayloadReassemblesAcrossOutOfOrderAndDuplicateFragments() {
        byte[] source = new byte[190_123];
        new Random(1234).nextBytes(source);
        List<YSMPayload> packets = PayloadTransport.encode(new TestData(source), PacketDirection.PLAY_TO_CLIENT, true);
        assertTrue(packets.size() > 1);
        assertTrue(packets.stream().allMatch(packet -> packet.data().length <= YSMPayload.MAX_PAYLOAD_SIZE));
        TestContext context = context(true, true);
        for (int i = packets.size() - 1; i > 0; i--) PayloadTransport.handle(packets.get(i), context);
        PayloadTransport.handle(packets.getLast(), context);
        assertTrue(received.isEmpty());
        PayloadTransport.handle(packets.getFirst(), context);
        assertEquals(1, received.size());
        assertArrayEquals(source, received.getFirst());
    }

    @Test
    void modelTrafficBeforeHandshakeDoesNotReachHandlers() {
        TestContext context = context(true, false);
        for (int length : new int[]{16, 65_536}) {
            PayloadTransport.encode(new TestData(new byte[length]), PacketDirection.PLAY_TO_CLIENT)
                    .forEach(packet -> PayloadTransport.handle(packet, context));
        }
        assertTrue(received.isEmpty());
    }

    @Test
    void wrongDirectionCannotEncodeOrDispatch() {
        TestData data = new TestData(new byte[10]);
        assertThrows(IllegalArgumentException.class, () -> PayloadTransport.encode(data, PacketDirection.PLAY_TO_SERVER));
        YSMPayload payload = PayloadTransport.encode(data, PacketDirection.PLAY_TO_CLIENT).getFirst();
        TestContext context = context(false, true);
        assertThrows(IllegalArgumentException.class, () -> PayloadTransport.handle(payload, context));
        assertTrue(received.isEmpty());
    }

    @Test
    void oversizedModelIsRejectedBeforeFragmentAllocation() {
        assertThrows(IllegalArgumentException.class, () -> PayloadTransport.encode(
                new TestData(new byte[2 * 1024 * 1024]), PacketDirection.PLAY_TO_CLIENT));
    }

    @Test
    void invalidFragmentCountAndIndexAreRejected() {
        TestContext context = context(true, true);
        assertThrows(IllegalArgumentException.class, () -> PayloadTransport.handle(fragment(1, 0, Integer.MAX_VALUE), context));
        assertThrows(IllegalArgumentException.class, () -> PayloadTransport.handle(fragment(1, -1, 2), context));
        assertThrows(IllegalArgumentException.class, () -> PayloadTransport.handle(fragment(1, 2, 2), context));
        assertTrue(received.isEmpty());
    }

    @Test
    void malformedPayloadDisablesOnlyYsmWithoutDisconnectingMinecraft() {
        TestContext context = context(true, true);
        assertDoesNotThrow(() -> PayloadTransport.receive(fragment(1, 0, Integer.MAX_VALUE), context));
        verify(context.connection, never()).disconnect(any(Component.class));
        assertFalse(NetworkHandler.isConnectionValid(context.connection));
        assertTrue(NetworkHandler.isClientSyncDisabled());
        assertFalse(NetworkHandler.setChannelVersion(context.connection, NetworkHandler.VERSION));
        assertTrue(received.isEmpty());
    }

    @Test
    void originalYsmHandshakeUsesRawDiscriminatorAndUtfWithoutOuterLength() {
        // Extracted from the supplied YSM 2.6.5 NeoForge codec: writeByte(51), writeUtf("2.6.0").
        byte[] original = {51, 5, '2', '.', '6', '.', '0'};
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(original));
        FriendlyByteBuf encoded = new FriendlyByteBuf(Unpooled.buffer());
        try {
            YSMPayload decoded = YSMPayload.STREAM_CODEC.decode(buf);
            assertArrayEquals(original, decoded.data());
            assertFalse(buf.isReadable());
            YSMPayload.STREAM_CODEC.encode(encoded, decoded);
            byte[] actual = new byte[encoded.readableBytes()];
            encoded.readBytes(actual);
            assertArrayEquals(original, actual);
        } finally {
            buf.release();
            encoded.release();
        }
    }

    @Test
    void originalServerModelPayloadCanExceedThirtyKilobytesWithoutCustomFragments() {
        List<YSMPayload> packets = PayloadTransport.encode(new TestData(new byte[190_123]), PacketDirection.PLAY_TO_CLIENT);
        assertEquals(1, packets.size());
        TestContext context = context(true, true);
        FriendlyByteBuf wire = new FriendlyByteBuf(Unpooled.buffer());
        try {
            YSMPayload.STREAM_CODEC.encode(wire, packets.getFirst());
            PayloadTransport.receive(YSMPayload.STREAM_CODEC.decode(wire), context);
            assertEquals(190_123, received.getFirst().length);
            verify(context.connection, never()).disconnect(any(Component.class));
        } finally {
            wire.release();
        }
    }

    @Test
    void workQueuedForDisconnectedConnectionIsDiscarded() {
        TestContext context = context(true, true);
        when(context.connection.isConnected()).thenReturn(false);
        Runnable task = mock(Runnable.class);
        PayloadTransport.runSafely(context, task);
        verifyNoInteractions(task);
        assertFalse(NetworkHandler.setChannelVersion(context.connection, NetworkHandler.VERSION));
    }

    @Test
    void reassemblyHasAPerConnectionTransferLimit() {
        TestContext context = context(true, true);
        for (int i = 0; i < 8; i++) PayloadTransport.handle(fragment(i, 0, 2), context);
        assertThrows(IllegalArgumentException.class, () -> PayloadTransport.handle(fragment(8, 0, 2), context));
    }

    @Test
    void unreadPacketDataIsRejectedBeforeInvokingHandler() {
        byte[] encoded = PayloadTransport.encode(new TestData(new byte[10]), PacketDirection.PLAY_TO_CLIENT).getFirst().data();
        YSMPayload payload = new YSMPayload(Arrays.copyOf(encoded, encoded.length + 1));
        TestContext context = context(true, true);
        assertThrows(IllegalArgumentException.class, () -> PayloadTransport.handle(payload, context));
        assertTrue(received.isEmpty());
    }

    @Test
    void resettingClientStatePreservesIntegratedServerConnections() {
        TestContext client = context(true, true);
        TestContext server = context(false, true);
        NetworkHandler.markClientHandshakeComplete();
        NetworkHandler.resetClientHandshake();
        assertFalse(NetworkHandler.isClientConnected());
        assertFalse(NetworkHandler.isConnectionValid(client.connection));
        assertTrue(NetworkHandler.isConnectionValid(server.connection));
    }

    @Test
    void unsupportedVersionCannotEnableTheConnection() {
        TestContext context = context(true, false);
        assertFalse(NetworkHandler.setChannelVersion(context.connection, "incompatible"));
        assertFalse(NetworkHandler.isConnectionValid(context.connection));
        assertTrue(NetworkHandler.setChannelVersion(context.connection, NetworkHandler.VERSION));
        assertFalse(NetworkHandler.setChannelVersion(context.connection, NetworkHandler.VERSION));
        assertTrue(NetworkHandler.isConnectionValid(context.connection));
    }

    @Test
    void localModeDoesNotSendGameplayPackets() {
        NetworkHandler.resetClientHandshake();
        try (var channel = mockStatic(YSMChannel.class)) {
            NetworkHandler.sendToServer(new TestData(new byte[8]));
            channel.verifyNoInteractions();
        }
    }

    private TestContext context(boolean clientSide, boolean handshaken) {
        Connection connection = mock(Connection.class);
        when(connection.isConnected()).thenReturn(true);
        when(connection.getReceiving()).thenReturn(clientSide ? PacketFlow.CLIENTBOUND : PacketFlow.SERVERBOUND);
        connections.add(connection);
        if (handshaken) assertTrue(NetworkHandler.setChannelVersion(connection, NetworkHandler.VERSION));
        return new TestContext(clientSide, connection);
    }

    private static YSMPayload fragment(int transfer, int index, int count) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buf.writeByte(255);
            buf.writeVarInt(transfer);
            buf.writeVarInt(index);
            buf.writeVarInt(count);
            buf.writeByteArray(new byte[]{1});
            byte[] data = new byte[buf.readableBytes()];
            buf.readBytes(data);
            return new YSMPayload(data);
        } finally {
            buf.release();
        }
    }

    private record TestData(byte[] bytes) {}

    private record TestContext(boolean clientSide, Connection connection) implements PacketContext {
        @Override public boolean isClientSide() { return clientSide; }
        @Override public ServerPlayer getSender() { return null; }
        @Override public Connection getConnection() { return connection; }
        @Override public void enqueueWork(Runnable task) { task.run(); }
    }
}
