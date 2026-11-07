package com.elfmcys.yesstevemodel.api.network;

import com.elfmcys.yesstevemodel.network.NetworkHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Original YSM framing: one discriminator byte followed directly by the packet body. */
public record YSMPayload(byte[] data) implements CustomPacketPayload {
    public static final Type<YSMPayload> TYPE = new Type<>(NetworkHandler.CHANNEL_ID);
    // NeoForge reassembles large original-YSM packets before invoking this codec.
    public static final int MAX_PAYLOAD_SIZE = 16 * 1024 * 1024;
    public static final StreamCodec<FriendlyByteBuf, YSMPayload> STREAM_CODEC = StreamCodec.of(
            (buf, payload) -> buf.writeBytes(payload.data), YSMPayload::decode);

    private static YSMPayload decode(FriendlyByteBuf buf) {
        int size = buf.readableBytes();
        if (size > MAX_PAYLOAD_SIZE) {
            // Defer invalid YSM data to our handler instead of failing Minecraft's packet decoder.
            buf.skipBytes(size);
            return new YSMPayload(new byte[0]);
        }
        byte[] data = new byte[size];
        buf.readBytes(data);
        return new YSMPayload(data);
    }

    public YSMPayload {
        if (data.length > MAX_PAYLOAD_SIZE) {
            throw new IllegalArgumentException("Invalid YSM payload size: " + data.length);
        }
    }

    @Override
    public Type<YSMPayload> type() {
        return TYPE;
    }
}
