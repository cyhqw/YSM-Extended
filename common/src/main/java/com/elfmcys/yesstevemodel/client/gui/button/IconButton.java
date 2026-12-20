package com.elfmcys.yesstevemodel.client.gui.button;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button.OnPress;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public class IconButton extends FlatColorButton {
    private static final Identifier ICON_TEXTURE = Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "texture/icon.png");
    private final int iconU;
    private final int iconV;

    public IconButton(int x, int y, int width, int height, int iconU, int iconV, OnPress onPress) {
        super(x, y, width, height, Component.empty(), onPress);
        this.iconU = iconU;
        this.iconV = iconV;
    }

    @Override
    public void extractContents(GuiGraphicsExtractor guiGraphics) {
        super.extractContents(guiGraphics);
        int drawX = getX() + (width - 16) / 2;
        int drawY = getY() + (height - 16) / 2;
        if (!WhiteRoundedUi.active()) {
            guiGraphics.blit(GuiPipeline.TEXTURED, ICON_TEXTURE, drawX, drawY, iconU, iconV, 16, 16, 16, 16, 256, 256);
            return;
        }
        int tint;
        if (!active) {
            tint = WhiteRoundedUi.color(WhiteRoundedUi.INK_DISABLED);
        } else if (isSelected()) {
            tint = WhiteRoundedUi.ON_PRIMARY;
        } else if (isHighlighted()) {
            tint = WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY);
        } else {
            tint = WhiteRoundedUi.color(WhiteRoundedUi.INK_SECONDARY);
        }
        guiGraphics.blit(GuiPipeline.TEXTURED, ICON_TEXTURE, drawX, drawY, iconU, iconV, 16, 16, 16, 16, 256, 256, tint);
    }
}
