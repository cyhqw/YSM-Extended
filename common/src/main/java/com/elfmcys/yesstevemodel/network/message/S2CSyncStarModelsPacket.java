package com.elfmcys.yesstevemodel.network.message;

import com.elfmcys.yesstevemodel.capability.StarModelsCapability;
import com.elfmcys.yesstevemodel.client.ClientStarModels;
import com.elfmcys.yesstevemodel.client.gui.PlayerModelScreen;
import com.google.common.collect.Sets;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import com.elfmcys.yesstevemodel.api.network.PacketContext;

import java.util.HashSet;
import java.util.Set;

public class S2CSyncStarModelsPacket {

    private final Set<String> starModels;

    public S2CSyncStarModelsPacket(Set<String> starModels) {
        this.starModels = Set.copyOf(starModels);
    }

    public static void encode(S2CSyncStarModelsPacket message, FriendlyByteBuf buf) {
        buf.writeVarInt(message.starModels.size());
        for (String starModel : message.starModels) {
            buf.writeUtf(starModel);
        }
    }

    public static S2CSyncStarModelsPacket decode(FriendlyByteBuf buf) {
        int varInt = buf.readVarInt();
        HashSet<String> tmp = Sets.newHashSet();
        for (int i = 0; i < varInt; i++) {
            tmp.add(buf.readUtf());
        }
        return new S2CSyncStarModelsPacket(tmp);
    }

    public static void handle(S2CSyncStarModelsPacket message, PacketContext ctx) {
        if (ctx.isClientSide()) {
            ctx.enqueueWork(() -> handleCapability(message));
        }
    }

    @Environment(EnvType.CLIENT)
    public static void handleCapability(S2CSyncStarModelsPacket message) {
        ClientHandler.handle(message);
    }

    @Environment(EnvType.CLIENT)
    private static final class ClientHandler {
        private static void handle(S2CSyncStarModelsPacket message) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.player != null && ClientStarModels.usesServer()) {
                StarModelsCapability.get(minecraft.player).ifPresent(cap -> {
                    if (cap.getStarModels().equals(message.starModels)) return;
                    cap.setStarModels(message.starModels);
                    if (minecraft.gui.screen() instanceof PlayerModelScreen gallery) gallery.onFavoritesChanged();
                });
            }
        }
    }
}
