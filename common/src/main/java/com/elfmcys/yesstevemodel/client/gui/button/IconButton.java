package com.elfmcys.yesstevemodel.client.gui.button;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button.OnPress;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public class IconButton extends FlatColorButton {
    private static final Identifier ICON_TEXTURE = Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "texture/icon.png");
    private final int iconU;
    private final int iconV;
    private final Component inlineLabel;

    public IconButton(int x, int y, int width, int height, int iconU, int iconV, OnPress onPress) {
        this(x, y, width, height, iconU, iconV, Component.empty(), onPress);
    }

    public IconButton(int x, int y, int width, int height, int iconU, int iconV, Component inlineLabel, OnPress onPress) {
        super(x, y, width, height, Component.empty(), onPress);
        this.iconU = iconU;
        this.iconV = iconV;
        this.inlineLabel = inlineLabel == null ? Component.empty() : inlineLabel;
    }

    @Override
    public void extractContents(GuiGraphicsExtractor guiGraphics) {
        super.extractContents(guiGraphics);
        String labelText = inlineLabel.getString();
        boolean hasLabel = !labelText.isEmpty() && width >= 44;
        Font font = Minecraft.getInstance().font;
        int labelWidth = Math.max(1, width - 24);
        String fitted = hasLabel ? font.plainSubstrByWidth(labelText, labelWidth) : "";
        if (hasLabel && !fitted.equals(labelText)) {
            int ellipsisWidth = font.width("…");
            if (font.width(fitted) + ellipsisWidth > labelWidth) {
                fitted = font.plainSubstrByWidth(labelText, Math.max(0, labelWidth - ellipsisWidth));
            }
            fitted += "…";
        }
        int textWidth = hasLabel ? font.width(fitted) : 0;
        int gap = hasLabel && !fitted.isEmpty() ? 3 : 0;
        int totalWidth = 16 + gap + textWidth;
        int drawX = getX() + (width - totalWidth) / 2;
        int drawY = getY() + (height - 16) / 2;
        if (!WhiteRoundedUi.active()) {
            guiGraphics.blit(GuiPipeline.TEXTURED, ICON_TEXTURE, drawX, drawY, iconU, iconV, 16, 16, 16, 16, 256, 256);
            if (hasLabel && !fitted.isEmpty()) {
                guiGraphics.text(font, fitted, drawX + 16 + gap, getY() + (height - 8) / 2, active ? 0xFFF3EFE0 : 0xFF888888, true);
            }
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
        if (hasLabel && !fitted.isEmpty()) {
            int ink = !active ? WhiteRoundedUi.color(WhiteRoundedUi.INK_DISABLED)
                    : isSelected() ? WhiteRoundedUi.ON_PRIMARY
                    : isHighlighted() ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY)
                    : WhiteRoundedUi.color(WhiteRoundedUi.INK);
            guiGraphics.text(font, fitted, drawX + 16 + gap, getY() + (height - 8) / 2, ink, false);
        }
    }
}
