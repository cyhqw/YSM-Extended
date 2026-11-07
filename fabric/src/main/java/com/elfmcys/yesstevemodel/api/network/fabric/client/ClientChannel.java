package com.elfmcys.yesstevemodel.api.network.fabric.client;

import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.YesSteveModel;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import com.elfmcys.yesstevemodel.api.network.*;

public final class ClientChannel {
    private ClientChannel() {}

    public static void init() {
        ClientPlayNetworking.registerGlobalReceiver(YSMPayload.TYPE, (payload, context) ->
                PayloadTransport.receive(payload, new ClientPacketContext(context.client(), context.player().connection.getConnection())));
    }

    public static void send(Object packet, Connection expectedConnection) {
        if (com.elfmcys.yesstevemodel.client.ClientOnlyMode.isForced()) return;
        var listener = Minecraft.getInstance().getConnection();
        if (listener == null || (expectedConnection != null && listener.getConnection() != expectedConnection)
                || NetworkHandler.isConnectionDisabled(listener.getConnection())
                || (!ClientPlayNetworking.canSend(YSMPayload.TYPE)
                    && !NetworkHandler.isConnectionValid(listener.getConnection()))) return;
        try {
            for (YSMPayload payload : PayloadTransport.encode(packet, PacketDirection.PLAY_TO_SERVER,
                    NetworkHandler.serverSupportsModelSyncFragments())) ClientPlayNetworking.send(payload);
        } catch (RuntimeException error) {
            NetworkHandler.disableConnection(listener.getConnection());
            YesSteveModel.LOGGER.warn("[YSM] Could not send model synchronization data; using local models", error);
        }
    }
}
