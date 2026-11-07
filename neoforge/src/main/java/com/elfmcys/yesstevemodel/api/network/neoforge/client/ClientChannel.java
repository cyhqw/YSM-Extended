package com.elfmcys.yesstevemodel.api.network.neoforge.client;

import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.api.network.*;

public final class ClientChannel {
    private ClientChannel() {}

    public static void send(Object packet, Connection expectedConnection) {
        if (com.elfmcys.yesstevemodel.client.ClientOnlyMode.isForced()) return;
        var listener = Minecraft.getInstance().getConnection();
        if (listener == null || (expectedConnection != null && listener.getConnection() != expectedConnection)
                || NetworkHandler.isConnectionDisabled(listener.getConnection()) || !listener.hasChannel(YSMPayload.TYPE)) return;
        try {
            for (YSMPayload payload : PayloadTransport.encode(packet, PacketDirection.PLAY_TO_SERVER,
                    NetworkHandler.serverSupportsModelSyncFragments())) listener.send(payload);
        } catch (RuntimeException error) {
            NetworkHandler.disableConnection(listener.getConnection());
            YesSteveModel.LOGGER.warn("[YSM] Could not send model synchronization data; using local models", error);
        }
    }
}
