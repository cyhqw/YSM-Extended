package com.elfmcys.yesstevemodel.api.network.fabric.client;

import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;
import com.elfmcys.yesstevemodel.api.network.PacketContext;
import com.elfmcys.yesstevemodel.api.network.PayloadTransport;

final class ClientPacketContext implements PacketContext {

    private final Minecraft client;
    private final Connection connection;

    ClientPacketContext(Minecraft client, Connection connection) {
        this.client = client;
        this.connection = connection;
    }

    @Override
    public boolean isClientSide() {
        return true;
    }

    @Override
    public @Nullable ServerPlayer getSender() {
        return null;
    }

    @Override
    public Connection getConnection() {
        return connection;
    }

    @Override
    public void enqueueWork(Runnable runnable) {
        Runnable work = () -> {
            var listener = client.getConnection();
            if (listener != null && listener.getConnection() == connection) {
                PayloadTransport.runSafely(this, runnable);
            }
        };
        // Fabric already schedules payload handlers. Requeueing a nested Minecraft task can
        // let the next model packet run before its version handshake has been applied.
        if (client.isSameThread()) work.run();
        else client.execute(work);
    }
}
