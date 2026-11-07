package com.elfmcys.yesstevemodel.api.network.neoforge;

import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import com.elfmcys.yesstevemodel.api.network.PacketContext;
import com.elfmcys.yesstevemodel.api.network.PayloadTransport;

record PacketContextImpl(IPayloadContext context) implements PacketContext {
    @Override public boolean isClientSide() { return context.flow() == PacketFlow.CLIENTBOUND; }
    @Override public ServerPlayer getSender() { return context.player() instanceof ServerPlayer player ? player : null; }
    @Override public Connection getConnection() { return context.connection(); }
    @Override public void enqueueWork(Runnable runnable) {
        context.enqueueWork(() -> {
            if (context.connection().getPacketListener() == context.listener()) PayloadTransport.runSafely(this, runnable);
        });
    }
}
