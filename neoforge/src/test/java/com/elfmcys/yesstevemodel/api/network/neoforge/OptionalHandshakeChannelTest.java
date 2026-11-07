package com.elfmcys.yesstevemodel.api.network.neoforge;

import com.elfmcys.yesstevemodel.mixin.ServerCommonPacketListenerImplAccessor;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.network.message.C2SVersionCheckPacket;
import com.elfmcys.yesstevemodel.network.message.S2CVersionCheckPacket;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.neoforged.neoforge.common.extensions.ICommonPacketListener;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.neoforge.network.registration.ChannelAttributes;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import com.elfmcys.yesstevemodel.api.network.PacketDirection;
import com.elfmcys.yesstevemodel.api.network.YSMPayload;
import com.elfmcys.yesstevemodel.api.network.neoforge.client.ClientChannel;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Exercises the production channel, handshake state, and shared payload framing without a loader JVM. */
class OptionalHandshakeChannelTest {
    private static final int MODEL_ID = 120;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        YSMChannelImpl.register(51, S2CVersionCheckPacket.class, S2CVersionCheckPacket::encode,
                S2CVersionCheckPacket::decode, (packet, context) -> { }, PacketDirection.PLAY_TO_CLIENT);
        YSMChannelImpl.register(MODEL_ID, ModelBytes.class, (packet, buffer) -> buffer.writeBytes(packet.bytes()),
                buffer -> {
                    byte[] bytes = new byte[buffer.readableBytes()];
                    buffer.readBytes(bytes);
                    return new ModelBytes(bytes);
                }, (packet, context) -> { }, PacketDirection.PLAY_TO_CLIENT);
        YSMChannelImpl.register(121, BrokenEncoding.class, (packet, buffer) -> {
            throw new IllegalArgumentException("fixture encoder failure");
        }, buffer -> new BrokenEncoding(), (packet, context) -> { }, PacketDirection.PLAY_TO_CLIENT);
    }

    @Test
    void vanillaPeerReceivesNoCustomPacketsOrSyntheticAdvertisement() {
        try (Peer peer = new Peer(false)) {
            YSMChannelImpl.sendToClientPlayer(new S2CVersionCheckPacket(), peer.player);
            YSMChannelImpl.sendToClientPlayer(model(8), peer.player);

            assertTrue(peer.sent.isEmpty());
            assertTrue(peer.learnedChannels.isEmpty());
            assertFalse(NetworkHandler.isConnectionDisabled(peer.connection));
            peer.assertGameConnectionUnchanged();
        }
    }

    @Test
    void advertisedPeerGetsOnlyHelloUntilTheYsmHandshakeCompletes() {
        try (Peer peer = new Peer(true)) {
            YSMChannelImpl.sendToClientPlayer(new S2CVersionCheckPacket(), peer.player);
            YSMChannelImpl.sendToClientPlayer(model(8), peer.player);

            assertEquals(1, peer.sent.size());
            assertEquals(51, bytes(peer.sent.getFirst())[0] & 255);
            assertTrue(peer.learnedChannels.isEmpty());
            assertFalse(NetworkHandler.isPlayerConnected(peer.player));
            peer.assertGameConnectionUnchanged();
        }
    }

    @Test
    void acceptedHelloAllowsReplyAndModelsWhenCrossLoaderAdvertisementWasLost() {
        try (Peer peer = new Peer(false)) {
            peer.handshake(false);
            assertFalse(NetworkRegistry.hasChannel(peer.connection, ConnectionProtocol.PLAY, YSMPayload.TYPE.id()));
            ModelBytes model = model(32);
            YSMChannelImpl.sendToClientPlayer(new S2CVersionCheckPacket(), peer.player);
            YSMChannelImpl.sendToClientPlayer(model, peer.player);

            assertEquals(2, peer.sent.size());
            assertEquals(51, bytes(peer.sent.getFirst())[0] & 255);
            assertArrayEquals(encodedModel(model), bytes(peer.sent.getLast()));
            assertEquals(Set.of(YSMPayload.TYPE.id()), peer.learnedChannels);
            assertTrue(NetworkRegistry.hasChannel(peer.connection, ConnectionProtocol.PLAY, YSMPayload.TYPE.id()));
            peer.registry.verify(() -> NetworkRegistry.onMinecraftRegister(peer.connection, Set.of(YSMPayload.TYPE.id())), times(1));
            assertTrue(NetworkHandler.isPlayerConnected(peer.player));
            peer.assertGameConnectionUnchanged();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void handshakenPeerUsesItsNegotiatedFragmentCapability(boolean fragments) {
        try (Peer peer = new Peer(true)) {
            peer.handshake(fragments);
            ModelBytes model = model(60_010);
            YSMChannelImpl.sendToClientPlayer(model, peer.player);

            if (!fragments) {
                assertEquals(1, peer.sent.size());
                assertArrayEquals(encodedModel(model), bytes(peer.sent.getFirst()));
            } else {
                assertEquals(3, peer.sent.size());
                ByteArrayOutputStream reassembled = new ByteArrayOutputStream();
                Integer transferId = null;
                for (int index = 0; index < peer.sent.size(); index++) {
                    FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.wrappedBuffer(bytes(peer.sent.get(index))));
                    try {
                        assertEquals(255, buffer.readUnsignedByte());
                        int actualTransfer = buffer.readVarInt();
                        if (transferId == null) transferId = actualTransfer;
                        assertEquals(transferId.intValue(), actualTransfer);
                        assertEquals(index, buffer.readVarInt());
                        assertEquals(3, buffer.readVarInt());
                        reassembled.writeBytes(buffer.readByteArray(30_000));
                        assertFalse(buffer.isReadable());
                    } finally {
                        buffer.release();
                    }
                }
                assertArrayEquals(encodedModel(model), reassembled.toByteArray());
            }
            assertFalse(NetworkHandler.isConnectionDisabled(peer.connection));
            peer.assertGameConnectionUnchanged();
        }
    }

    @Test
    void missingPlayerListenerDoesNotAttemptAnOptionalSend() {
        ServerPlayer player = mock(ServerPlayer.class);
        assertNull(player.connection);
        assertDoesNotThrow(() -> YSMChannelImpl.sendToClientPlayer(new S2CVersionCheckPacket(), player));
    }

    @Test
    void disconnectedPeerReceivesNeitherHelloNorModelPackets() {
        try (Peer peer = new Peer(true)) {
            peer.handshake(true);
            when(peer.connection.isConnected()).thenReturn(false);

            YSMChannelImpl.sendToClientPlayer(new S2CVersionCheckPacket(), peer.player);
            YSMChannelImpl.sendToClientPlayer(model(32), peer.player);

            assertTrue(peer.sent.isEmpty());
            peer.registry.verifyNoInteractions();
            peer.assertGameConnectionUnchanged();
        }
    }

    @Test
    void disabledSyncCannotRestartFromAnotherHello() {
        try (Peer peer = new Peer(true)) {
            peer.handshake(true);
            NetworkHandler.disableConnection(peer.connection);
            YSMChannelImpl.sendToClientPlayer(new S2CVersionCheckPacket(), peer.player);
            YSMChannelImpl.sendToClientPlayer(model(32), peer.player);

            assertTrue(peer.sent.isEmpty());
            assertTrue(NetworkHandler.isConnectionDisabled(peer.connection));
            assertFalse(NetworkHandler.isConnectionValid(peer.connection));
            peer.registry.verifyNoInteractions();
            peer.assertGameConnectionUnchanged();
        }
    }

    @Test
    void encodingFailureDisablesOnlyYsmForThatConnection() {
        try (Peer peer = new Peer(true)) {
            peer.handshake(false);
            assertDoesNotThrow(() -> YSMChannelImpl.sendToClientPlayer(new BrokenEncoding(), peer.player));
            assertTrue(NetworkHandler.isConnectionDisabled(peer.connection));
            assertFalse(NetworkHandler.isPlayerConnected(peer.player));
            assertTrue(peer.sent.isEmpty());

            YSMChannelImpl.sendToClientPlayer(model(32), peer.player);
            assertTrue(peer.sent.isEmpty());
            peer.assertGameConnectionUnchanged();
        }
    }

    @Test
    void sendFailureStopsRemainingFragmentsWithoutClosingMinecraftConnection() {
        try (Peer peer = new Peer(true)) {
            peer.handshake(true);
            doThrow(new IllegalStateException("fixture channel write failure")).when(peer.listener).send(any(Packet.class));

            assertDoesNotThrow(() -> YSMChannelImpl.sendToClientPlayer(model(60_010), peer.player));
            verify(peer.listener, times(1)).send(any(Packet.class));
            assertTrue(NetworkHandler.isConnectionDisabled(peer.connection));
            assertFalse(NetworkHandler.isConnectionValid(peer.connection));
            peer.assertGameConnectionUnchanged();
        }
    }

    @Test
    void clientDoesNotSendAnUnsolicitedHelloBeforeReceivingServerVersion() {
        try (Peer peer = new Peer(false); var client = mockStatic(ClientChannel.class)) {
            YSMChannelImpl.sendVersionCheck(peer.connection);
            client.verifyNoInteractions();
            peer.handshake(false);
            YSMChannelImpl.sendVersionCheck(peer.connection);
            client.verify(() -> ClientChannel.send(isA(C2SVersionCheckPacket.class), same(peer.connection)));
            NetworkHandler.disableConnection(peer.connection);
            YSMChannelImpl.sendVersionCheck(peer.connection);
            client.verifyNoMoreInteractions();
        }
    }

    private static ModelBytes model(int length) {
        byte[] bytes = new byte[length];
        for (int i = 0; i < length; i++) bytes[i] = (byte) (i * 31);
        return new ModelBytes(bytes);
    }

    private static byte[] encodedModel(ModelBytes model) {
        byte[] expected = new byte[model.bytes().length + 1];
        expected[0] = MODEL_ID;
        System.arraycopy(model.bytes(), 0, expected, 1, model.bytes().length);
        return expected;
    }

    private static byte[] bytes(Packet<?> packet) {
        ClientboundCustomPayloadPacket custom = assertInstanceOf(ClientboundCustomPayloadPacket.class, packet);
        return assertInstanceOf(YSMPayload.class, custom.payload()).data();
    }

    private record ModelBytes(byte[] bytes) { }
    private record BrokenEncoding() { }

    private static final class Peer implements AutoCloseable {
        final ServerPlayer player = mock(ServerPlayer.class);
        final Connection connection = mock(Connection.class);
        final ServerGamePacketListenerImpl listener = mock(ServerGamePacketListenerImpl.class,
                withSettings().extraInterfaces(ServerCommonPacketListenerImplAccessor.class, ICommonPacketListener.class));
        final UUID id = UUID.randomUUID();
        final Set<Identifier> learnedChannels = new HashSet<>();
        final List<Packet<?>> sent = new ArrayList<>();
        // Only Netty attribute storage is substituted; NeoForge negotiation and packet validation execute normally.
        final MockedStatic<ChannelAttributes> attributes = mockStatic(ChannelAttributes.class);
        final MockedStatic<NetworkRegistry> registry = mockStatic(NetworkRegistry.class, CALLS_REAL_METHODS);

        Peer(boolean advertised) {
            player.connection = listener;
            when(player.getUUID()).thenReturn(id);
            when(player.getGameProfile()).thenReturn(new GameProfile(id, "YsmChannelTest"));
            when(connection.isConnected()).thenReturn(true);
            when(connection.getReceiving()).thenReturn(PacketFlow.SERVERBOUND);
            when(((ServerCommonPacketListenerImplAccessor) listener).ysm$getConnection()).thenReturn(connection);
            when(((ICommonPacketListener) listener).getConnection()).thenReturn(connection);
            when(((ICommonPacketListener) listener).getConnectionType()).thenReturn(ConnectionType.OTHER);
            when(listener.protocol()).thenReturn(ConnectionProtocol.PLAY);
            attributes.when(() -> ChannelAttributes.getConnectionType(connection)).thenReturn(ConnectionType.OTHER);
            attributes.when(() -> ChannelAttributes.getOrCreateCommonChannels(connection, ConnectionProtocol.PLAY))
                    .thenReturn(advertised ? new HashSet<>(Set.of(YSMPayload.TYPE.id())) : new HashSet<>());
            attributes.when(() -> ChannelAttributes.getOrCreateAdHocChannels(connection)).thenReturn(learnedChannels);
            doAnswer(call -> {
                Packet<?> packet = call.getArgument(0);
                // Exercise NeoForge's actual outgoing validation, not just an unchecked send count.
                NetworkRegistry.checkPacket(packet, listener);
                sent.add(packet);
                return null;
            }).when(listener).send(any(Packet.class));
        }

        void handshake(boolean fragments) {
            assertTrue(NetworkHandler.setChannelVersion(connection, NetworkHandler.VERSION));
            NetworkHandler.setClientSupportsModelSyncFragments(id, fragments);
        }

        void assertGameConnectionUnchanged() {
            verify(connection, never()).disconnect(any(Component.class));
            verify(connection, never()).disconnect(any(DisconnectionDetails.class));
            verify(listener, never()).disconnect(any(Component.class));
            verify(listener, never()).disconnect(any(DisconnectionDetails.class));
        }

        @Override
        public void close() {
            NetworkHandler.clearClientModelSyncFragments(id);
            when(connection.isConnected()).thenReturn(false);
            NetworkHandler.resetClientHandshake();
            registry.close();
            attributes.close();
        }
    }
}
