package com.elfmcys.yesstevemodel.client.gui.button;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.capability.StarModelsCapability;
import com.elfmcys.yesstevemodel.client.ClientStarModels;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.network.message.C2SSetStarModelPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public class ModIconButton extends FlatColorButton {
    private static final Identifier ICON_TEXTURE = Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "texture/icon.png");

    public ModIconButton(int x, int y) {
        this(x, y, () -> {});
    }

    public ModIconButton(int x, int y, Runnable favoritesChanged) {
        super(x, y, 20, 20, Component.empty(), button -> {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player == null) return;
            PlayerCapability.get(player).ifPresent(model -> StarModelsCapability.get(player).ifPresent(favorites -> {
                String id = model.getModelId();
                if (id == null || id.isBlank()) return;
                boolean add = !favorites.containsModel(id);
                if (add) favorites.addModel(id);
                else favorites.removeModel(id);
                if (ClientStarModels.usesServer()) {
                    NetworkHandler.sendToServer(add ? C2SSetStarModelPacket.add(id) : C2SSetStarModelPacket.remove(id));
                }
                favoritesChanged.run();
            }));
        });
        setTooltipText("gui.yes_steve_model.model.star");
    }

    @Override
    public void extractContents(GuiGraphicsExtractor guiGraphics) {
        super.extractContents(guiGraphics);
        int iconOffsetX = (width - 16) / 2;
        int iconOffsetY = (height - 16) / 2;
        LocalPlayer localPlayer = Minecraft.getInstance().player;
        if (localPlayer == null) return;
        PlayerCapability.get(localPlayer).ifPresent(model -> StarModelsCapability.get(localPlayer).ifPresent(favorites -> {
            int drawX = getX() + iconOffsetX;
            int drawY = getY() + iconOffsetY;
            if (favorites.containsModel(model.getModelId())) {
                guiGraphics.blit(GuiPipeline.TEXTURED, ICON_TEXTURE, drawX, drawY, 16.0F, 0.0F, 16, 16, 16, 16, 256, 256);
            } else if (WhiteRoundedUi.active()) {
                int tint = isHighlighted() ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : WhiteRoundedUi.color(WhiteRoundedUi.INK_SECONDARY);
                guiGraphics.blit(GuiPipeline.TEXTURED, ICON_TEXTURE, drawX, drawY, 0.0F, 0.0F, 16, 16, 16, 16, 256, 256, tint);
            } else {
                guiGraphics.blit(GuiPipeline.TEXTURED, ICON_TEXTURE, drawX, drawY, 0.0F, 0.0F, 16, 16, 16, 16, 256, 256);
            }
        }));
    }
}
