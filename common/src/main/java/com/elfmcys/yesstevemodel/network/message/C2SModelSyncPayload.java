package com.elfmcys.yesstevemodel.network.message;

import com.elfmcys.yesstevemodel.model.ServerModelManager;
import net.minecraft.network.FriendlyByteBuf;
import com.elfmcys.yesstevemodel.api.network.PacketContext;

import java.nio.ByteBuffer;
import java.util.UUID;

public class C2SModelSyncPayload {

    private final byte[] data;

    public C2SModelSyncPayload(ByteBuffer data) {
        this.data = new byte[data.remaining()];
        data.duplicate().get(this.data);
    }

    public C2SModelSyncPayload(byte[] data) {
        this.data = data;
    }

    public static void encode(C2SModelSyncPayload message, FriendlyByteBuf buf) {
        buf.writeBytes(message.data);
    }

    public static C2SModelSyncPayload decode(FriendlyByteBuf buf) {
        byte[] data = new byte[buf.readableBytes()];
        buf.readBytes(data);
        return new C2SModelSyncPayload(data);
    }

    public static void handle(C2SModelSyncPayload message, PacketContext ctx) {
        if (ctx.isServerSide() && ctx.getSender() != null) {
            UUID playerId = ctx.getSender().getUUID();
            ServerModelManager.receiveSyncPacket(playerId, ctx.getConnection(), message.data);
        }
    }
}
