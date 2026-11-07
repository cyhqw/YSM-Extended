package com.elfmcys.yesstevemodel.network.message;

import com.elfmcys.yesstevemodel.client.ClientModelManager;
import net.minecraft.network.FriendlyByteBuf;
import com.elfmcys.yesstevemodel.api.network.PacketContext;

import java.nio.ByteBuffer;

public class S2CModelSyncPayload {

    private final byte[] data;

    public S2CModelSyncPayload(byte[] data) {
        this.data = data;
    }

    public S2CModelSyncPayload(ByteBuffer data) {
        ByteBuffer source = data.duplicate();
        if (!source.hasRemaining() && source.position() > 0) source.flip();
        this.data = new byte[source.remaining()];
        source.get(this.data);
    }

    public static void encode(S2CModelSyncPayload message, FriendlyByteBuf buf) {
        buf.writeBytes(message.data);
    }

    public static S2CModelSyncPayload decode(FriendlyByteBuf buf) {
        byte[] data = new byte[buf.readableBytes()];
        buf.readBytes(data);
        return new S2CModelSyncPayload(data);
    }

    public static void handle(S2CModelSyncPayload message, PacketContext ctx) {
        if (ctx.isClientSide()) {
            ctx.enqueueWork(() -> ClientModelManager.startSync(ctx.getConnection(), message.data));
        }
    }
}
