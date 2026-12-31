package com.elfmcys.yesstevemodel.api.network.neoforge;

import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.mixin.ServerCommonPacketListenerImplAccessor;
import com.elfmcys.yesstevemodel.network.message.C2SVersionCheckPacket;
import com.elfmcys.yesstevemodel.network.message.S2CVersionCheckPacket;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import com.elfmcys.yesstevemodel.api.network.*;
import com.elfmcys.yesstevemodel.api.network.PayloadTransport.Broadcast;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;

import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import com.elfmcys.yesstevemodel.api.network.neoforge.client.ClientChannel;

public final class YSMChannelImpl {
    private YSMChannelImpl() {}

    public static void init(Identifier channelId, String version) {}

    public static void registerPayloadHandlers(RegisterPayloadHandlersEvent event) {
        event.registrar(NetworkHandler.VERSION).optional().playBidirectional(YSMPayload.TYPE, YSMPayload.STREAM_CODEC,
                YSMChannelImpl::receive, YSMChannelImpl::receive);
    }

    private static void receive(YSMPayload payload, IPayloadContext context) {
        PayloadTransport.receive(payload, new PacketContextImpl(context));
    }

    public static void sendToServer(Object packet) { ClientChannel.send(packet, null); }
    public static void sendVersionCheck(Connection connection) {
        // Original YSM starts negotiation from the server and does not answer unsolicited client hellos.
        if (NetworkHandler.isConnectionValid(connection)) ClientChannel.send(new C2SVersionCheckPacket(), connection);
    }

    public static void sendToClientPlayer(Object packet, ServerPlayer player) {
        send(new Broadcast(packet), player);
    }

    private static void send(Broadcast message, ServerPlayer player) {
        if (player.connection == null) return;
        Connection connection = ((ServerCommonPacketListenerImplAccessor) player.connection).ysm$getConnection();
        if (!connection.isConnected() || NetworkHandler.isConnectionDisabled(connection)) return;
        boolean handshaken = NetworkHandler.isPlayerConnected(player);
        if (!handshaken && !(message.packet() instanceof S2CVersionCheckPacket)) return;
        try {
            if (!NetworkRegistry.hasChannel(connection, ConnectionProtocol.PLAY, YSMPayload.TYPE.id())) {
                if (!handshaken) return;
                // A validated YSM hello proves support even if cross-loader PLAY advertisement was lost.
                // Restore NeoForge's per-connection record so its normal outgoing packet check still applies.
                NetworkRegistry.onMinecraftRegister(connection, Set.of(YSMPayload.TYPE.id()));
            }
            for (YSMPayload payload : message.payloads(player.getUUID())) {
                player.connection.send(new ClientboundCustomPayloadPacket(payload));
            }
        } catch (RuntimeException error) {
            NetworkHandler.disableConnection(connection);
            YesSteveModel.LOGGER.warn("[YSM] Could not send model data to {}; disabling synchronization", player.getGameProfile().name(), error);
        }
    }

    public static void sendToAll(Object packet) {
        var server = ServerLifecycleHooks.getCurrentServer();
        Broadcast message = new Broadcast(packet);
        if (server != null) server.getPlayerList().getPlayers().forEach(player -> send(message, player));
    }

    public static void sendToTrackingEntity(Object packet, Entity entity) {
        sendTracking(new Broadcast(packet), entity);
    }

    private static void sendTracking(Broadcast message, Entity entity) {
        if (entity.level() instanceof ServerLevel level) {
            level.getChunkSource().chunkMap.getPlayersWatching(entity).forEach(player -> send(message, player));
        }
    }

    public static void sendToTrackingEntityAndSelf(Object packet, Player player) {
        Broadcast message = new Broadcast(packet);
        sendTracking(message, player);
        if (player instanceof ServerPlayer serverPlayer) send(message, serverPlayer);
    }

    public static <T> void register(int id, Class<T> type, BiConsumer<T, FriendlyByteBuf> encoder,
                                    Function<FriendlyByteBuf, T> decoder, BiConsumer<T, PacketContext> handler,
                                    PacketDirection direction) {
        PayloadTransport.register(id, type, encoder, decoder, handler, direction);
    }

    public static Packet<?> toClientboundPacket(Object packet) { return PayloadTransport.toClientboundPacket(packet); }
    public static List<Packet<?>> toClientboundPackets(Object packet) { return PayloadTransport.toClientboundPackets(packet); }
    public static Packet<?> toServerboundPacket(Object packet) { return PayloadTransport.toServerboundPacket(packet); }
}
