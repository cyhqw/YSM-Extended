package com.elfmcys.yesstevemodel.client.gui.button;

import com.elfmcys.yesstevemodel.gui.UiIcon;
import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.capability.StarModelsCapability;
import com.elfmcys.yesstevemodel.client.ClientStarModels;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.network.message.C2SSetStarModelPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

public class ModIconButton extends FlatColorButton {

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
        setBorderless();
        setTooltipText("gui.yes_steve_model.model.star");
    }

    @Override
    public void extractContents(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.extractContents(guiGraphics, mouseX, mouseY, partialTick);
        int size = Math.min(16, Math.min(width, height));
        LocalPlayer localPlayer = Minecraft.getInstance().player;
        if (localPlayer == null) return;
        PlayerCapability.get(localPlayer).ifPresent(model -> StarModelsCapability.get(localPlayer).ifPresent(favorites -> {
            int drawX = getX() + (width - size) / 2;
            int drawY = getY() + (height - size) / 2;
            if (favorites.containsModel(model.getModelId())) {
                UiIcon.STAR_FILLED.draw(guiGraphics, drawX, drawY, size, WhiteRoundedUi.ACCENT_YELLOW);
            } else {
                UiIcon.STAR.draw(guiGraphics, drawX, drawY, size, iconTint());
            }
        }));
    }
}
