package com.elfmcys.yesstevemodel.api.network.fabric;

import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.mixin.ServerCommonPacketListenerImplAccessor;
import com.elfmcys.yesstevemodel.network.message.S2CVersionCheckPacket;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.network.Connection;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import com.elfmcys.yesstevemodel.api.network.PacketDirection;
import com.elfmcys.yesstevemodel.api.network.PayloadTransport;
import com.elfmcys.yesstevemodel.api.network.YSMPayload;

import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.*;

class OptionalHandshakeChannelTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void acceptedHelloPermitsReplyAndModelsWhenCrossLoaderAdvertisementIsMissing() {
        verifySends(false, true, 2);
    }

    @Test
    void vanillaPeerReceivesNoCustomPackets() {
        verifySends(false, false, 0);
    }

    @Test
    void advertisedPeerGetsOnlyHandshakeUntilItAnswers() {
        verifySends(true, false, 1);
    }

    @Test
    void handshakenPeerUsesNegotiatedFragmentSupport() {
        verifySends(false, true, true, 2);
    }

    private void verifySends(boolean advertised, boolean handshaken, int expected) {
        verifySends(advertised, handshaken, false, expected);
    }

    private void verifySends(boolean advertised, boolean handshaken, boolean fragments, int expected) {
        ServerPlayer player = mock(ServerPlayer.class);
        player.connection = mock(ServerGamePacketListenerImpl.class,
                withSettings().extraInterfaces(ServerCommonPacketListenerImplAccessor.class));
        Connection connection = mock(Connection.class);
        when(((ServerCommonPacketListenerImplAccessor) player.connection).ysm$getConnection()).thenReturn(connection);
        UUID playerId = UUID.randomUUID();
        when(player.getUUID()).thenReturn(playerId);
        S2CVersionCheckPacket hello = new S2CVersionCheckPacket();
        Object model = new Object();
        YSMPayload encoded = new YSMPayload(new byte[]{51, 0});
        try (var network = mockStatic(NetworkHandler.class);
             var fabric = mockStatic(ServerPlayNetworking.class);
             var transport = mockStatic(PayloadTransport.class)) {
            network.when(() -> NetworkHandler.isPlayerConnected(player)).thenReturn(handshaken);
            network.when(() -> NetworkHandler.clientSupportsModelSyncFragments(playerId)).thenReturn(fragments);
            fabric.when(() -> ServerPlayNetworking.canSend(player, YSMPayload.TYPE)).thenReturn(advertised);
            transport.when(() -> PayloadTransport.encode(hello, PacketDirection.PLAY_TO_CLIENT, fragments)).thenReturn(List.of(encoded));
            transport.when(() -> PayloadTransport.encode(model, PacketDirection.PLAY_TO_CLIENT, fragments)).thenReturn(List.of(encoded));
            YSMChannelImpl.sendToClientPlayer(hello, player);
            YSMChannelImpl.sendToClientPlayer(model, player);
            fabric.verify(() -> ServerPlayNetworking.send(player, encoded), times(expected));
            transport.verify(() -> PayloadTransport.encode(hello, PacketDirection.PLAY_TO_CLIENT, fragments),
                    times(expected > 0 ? 1 : 0));
            transport.verify(() -> PayloadTransport.encode(model, PacketDirection.PLAY_TO_CLIENT, fragments),
                    times(handshaken ? 1 : 0));
            network.verify(() -> NetworkHandler.disableConnection(connection), never());
        }
    }
}
