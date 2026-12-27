package com.elfmcys.yesstevemodel.api.network.fabric;

import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.network.message.C2SVersionCheckPacket;
import com.elfmcys.yesstevemodel.network.message.S2CVersionCheckPacket;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import com.elfmcys.yesstevemodel.api.network.*;
import com.elfmcys.yesstevemodel.api.network.PayloadTransport.Broadcast;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

import com.elfmcys.yesstevemodel.mixin.ServerCommonPacketListenerImplAccessor;
import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import com.elfmcys.yesstevemodel.api.network.fabric.client.ClientChannel;

public final class YSMChannelImpl {
    private static MinecraftServer server;
    private YSMChannelImpl() {}

    public static void init(Identifier channelId, String version) {
        PayloadTypeRegistry.serverboundPlay().register(YSMPayload.TYPE, YSMPayload.STREAM_CODEC);
        PayloadTypeRegistry.clientboundPlay().register(YSMPayload.TYPE, YSMPayload.STREAM_CODEC);
        ServerPlayNetworking.registerGlobalReceiver(YSMPayload.TYPE, (payload, context) ->
                PayloadTransport.receive(payload, new ServerPacketContext(context.server(), context.player(),
                        ((ServerCommonPacketListenerImplAccessor) context.player().connection).ysm$getConnection())));
        ServerLifecycleEvents.SERVER_STARTED.register(current -> server = current);
        ServerLifecycleEvents.SERVER_STOPPED.register(current -> server = null);
        if (FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT) ClientChannel.init();
    }

    public static void sendToServer(Object packet) { ClientChannel.send(packet, null); }
    public static void sendVersionCheck(Connection connection) { ClientChannel.send(new C2SVersionCheckPacket(), connection); }

    public static void sendToClientPlayer(Object packet, ServerPlayer player) {
        send(new Broadcast(packet), player);
    }

    private static void send(Broadcast message, ServerPlayer player) {
        if (player.connection == null) return;
        Connection connection = ((ServerCommonPacketListenerImplAccessor) player.connection).ysm$getConnection();
        if (NetworkHandler.isConnectionDisabled(connection)) return;
        // NeoForge's optional PLAY advertisement can be lost at Fabric's configuration transition.
        // A validated C2S hello already proves this connection can receive our shared payload.
        boolean handshaken = NetworkHandler.isPlayerConnected(player);
        if (!handshaken && (!(message.packet() instanceof S2CVersionCheckPacket)
                || !ServerPlayNetworking.canSend(player, YSMPayload.TYPE))) return;
        try {
            for (YSMPayload payload : message.payloads(player.getUUID())) ServerPlayNetworking.send(player, payload);
        } catch (RuntimeException error) {
            NetworkHandler.disableConnection(connection);
            YesSteveModel.LOGGER.warn("[YSM] Could not send model data to {}; disabling synchronization", player.getGameProfile().name(), error);
        }
    }

    public static void sendToAll(Object packet) {
        MinecraftServer current = server;
        Broadcast message = new Broadcast(packet);
        if (current != null) current.getPlayerList().getPlayers().forEach(player -> send(message, player));
    }

    public static void sendToTrackingEntity(Object packet, Entity entity) {
        sendTracking(new Broadcast(packet), entity);
    }

    private static void sendTracking(Broadcast message, Entity entity) {
        if (!entity.level().isClientSide()) PlayerLookup.tracking(entity).forEach(player -> send(message, player));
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
