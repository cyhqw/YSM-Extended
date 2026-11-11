package com.elfmcys.yesstevemodel.network.message;

import com.elfmcys.yesstevemodel.capability.AuthModelsCapability;
import com.elfmcys.yesstevemodel.capability.ModelInfoCapability;
import com.elfmcys.yesstevemodel.capability.StarModelsCapability;
import com.elfmcys.yesstevemodel.model.ServerModelManager;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import com.elfmcys.yesstevemodel.api.network.PacketContext;

public class C2SVersionCheckPacket {

    private static final String MODEL_SYNC_FRAGMENT_BRAND = "open_ysm:model_sync_fragments_v1";

    private final String version;
    private final boolean supportsModelSyncFragments;

    public C2SVersionCheckPacket() {
        // Original YSM accepts only the version. Advertise extensions only after the server does.
        this(NetworkHandler.VERSION, NetworkHandler.serverSupportsModelSyncFragments());
    }

    public C2SVersionCheckPacket(String version) {
        this(version, false);
    }

    private C2SVersionCheckPacket(String version, boolean supportsModelSyncFragments) {
        this.version = version;
        this.supportsModelSyncFragments = supportsModelSyncFragments;
    }

    public static C2SVersionCheckPacket decode(FriendlyByteBuf buf) {
        String version = buf.readUtf();
        boolean supportsModelSyncFragments = buf.readableBytes() > 0 && MODEL_SYNC_FRAGMENT_BRAND.equals(buf.readUtf());
        return new C2SVersionCheckPacket(version, supportsModelSyncFragments);
    }

    public static void encode(C2SVersionCheckPacket message, FriendlyByteBuf buf) {
        buf.writeUtf(message.version);
        if (message.supportsModelSyncFragments) {
            buf.writeUtf(MODEL_SYNC_FRAGMENT_BRAND);
        }
    }

    public static void handle(C2SVersionCheckPacket message, PacketContext ctx) {
        if (!ctx.isServerSide() || !com.elfmcys.yesstevemodel.event.ServerStartupEvent.isSyncAvailable()) return;
        if (!NetworkHandler.VERSION.equals(message.version)) {
            NetworkHandler.disableConnection(ctx.getConnection());
            return;
        }
        ServerPlayer sender = ctx.getSender();
        if (sender == null) return;
        boolean firstHandshake = NetworkHandler.setChannelVersion(ctx.getConnection(), message.version);
        // A minimal discovery probe precedes the server's extension advertisement. Its later
        // acknowledgement may enable fragments without restarting the established sync session.
        if (firstHandshake || message.supportsModelSyncFragments && NetworkHandler.isConnectionValid(ctx.getConnection())) {
            NetworkHandler.setClientSupportsModelSyncFragments(sender.getUUID(), message.supportsModelSyncFragments);
        }
        if (firstHandshake) {
            // A client may discover the optional channel after the server's join event.
            NetworkHandler.sendToClientPlayer(new S2CVersionCheckPacket(), sender);
            ServerModelManager.validatePlayerModel(sender);
            ModelInfoCapability.get(sender).ifPresent(cap -> {
                cap.setMandatory(false);
                cap.stopAnimation(sender);
                cap.markDirty();
            });
            AuthModelsCapability.get(sender).ifPresent(cap -> {
                NetworkHandler.sendToClientPlayer(new S2CSyncAuthModelsPacket(cap.getAuthModels()), sender);
            });
            StarModelsCapability.get(sender).ifPresent(cap -> {
                NetworkHandler.sendToClientPlayer(new S2CSyncStarModelsPacket(cap.getStarModels()), sender);
            });
            ServerModelManager.requestPlayerAuth(sender, null);
        }
    }
}
