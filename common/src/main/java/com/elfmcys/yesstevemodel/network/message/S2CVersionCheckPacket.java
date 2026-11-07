package com.elfmcys.yesstevemodel.network.message;

import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.ClientOnlyMode;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import com.elfmcys.yesstevemodel.api.network.PacketContext;

public class S2CVersionCheckPacket {

    private static final String OPEN_YSM_BRAND = "open_ysm:v1";
    private static final String MODEL_SYNC_FRAGMENT_BRAND = "open_ysm:model_sync_fragments_v1";

    private final String version;
    private final boolean supportsModelSyncFragments;
    private final boolean oysmServer;
    private final boolean allowUpload;

    public S2CVersionCheckPacket() {
        this(NetworkHandler.VERSION, true);
    }

    private S2CVersionCheckPacket(String version, boolean supportsModelSyncFragments) {
        this(version, supportsModelSyncFragments, false, false);
    }

    private S2CVersionCheckPacket(String version, boolean supportsModelSyncFragments, boolean oysmServer, boolean allowUpload) {
        this.version = version;
        this.supportsModelSyncFragments = supportsModelSyncFragments;
        this.oysmServer = oysmServer;
        this.allowUpload = allowUpload;
    }

    public static S2CVersionCheckPacket decode(FriendlyByteBuf buf) {
        String version = buf.readUtf();
        boolean supportsModelSyncFragments = false;
        boolean oysmServer = false;
        boolean allowUpload = false;
        if(buf.readableBytes() > 0){
            String brand = buf.readUtf();
            if(brand.equals(OPEN_YSM_BRAND)){
                oysmServer = true;
                allowUpload = buf.readBoolean();
            } else if (brand.equals(MODEL_SYNC_FRAGMENT_BRAND)) {
                supportsModelSyncFragments = true;
            }
        }
        return new S2CVersionCheckPacket(version, supportsModelSyncFragments, oysmServer, allowUpload);
    }

    public static void encode(S2CVersionCheckPacket message, FriendlyByteBuf buf) {
        buf.writeUtf(message.version);
        if (message.supportsModelSyncFragments) {
            buf.writeUtf(MODEL_SYNC_FRAGMENT_BRAND);
        }
    }

    public static void handle(S2CVersionCheckPacket message, PacketContext ctx) {
        if (!ctx.isClientSide()) return;
        if (!NetworkHandler.VERSION.equals(message.version)) {
            NetworkHandler.disableConnection(ctx.getConnection());
            return;
        }
        ctx.enqueueWork(() -> {
            var listener = Minecraft.getInstance().getConnection();
            if (ClientOnlyMode.isForced() || NetworkHandler.isConnectionDisabled(ctx.getConnection())
                    || listener == null || listener.getConnection() != ctx.getConnection()) return;
            NetworkHandler.setServerSupportsModelSyncFragments(message.supportsModelSyncFragments);
            boolean firstHandshake = NetworkHandler.setChannelVersion(ctx.getConnection(), message.version);
            // Send the acknowledgement before any model requests from the client callbacks.
            NetworkHandler.sendVersionCheck(ctx.getConnection());
            if (NetworkHandler.isConnectionDisabled(ctx.getConnection())) return;
            NetworkHandler.markClientHandshakeComplete();
            if (firstHandshake) {
                ClientModelManager.setOysmServer(message.oysmServer);
                ClientModelManager.setAllowUpload(message.allowUpload);
                ClientOnlyMode.leaveStandalone();
                ClientModelManager.onSyncConnected();
            }
        });
    }
}
