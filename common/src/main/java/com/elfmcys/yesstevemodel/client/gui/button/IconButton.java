package com.elfmcys.yesstevemodel.client.gui.button;

import com.elfmcys.yesstevemodel.gui.UiIcon;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button.OnPress;
import net.minecraft.network.chat.Component;

public class IconButton extends FlatColorButton {
    private final UiIcon icon;
    private final Component inlineLabel;
    private boolean iconOnly;

    public IconButton(int x, int y, int width, int height, UiIcon icon, OnPress onPress) {
        this(x, y, width, height, icon, Component.empty(), onPress);
    }

    public IconButton(int x, int y, int width, int height, UiIcon icon, Component inlineLabel, OnPress onPress) {
        super(x, y, width, height, Component.empty(), onPress);
        this.icon = icon;
        this.inlineLabel = inlineLabel == null ? Component.empty() : inlineLabel;
    }

    public IconButton setIconOnly() {
        setBorderless();
        iconOnly = true;
        return this;
    }

    @Override
    public void extractContents(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.extractContents(guiGraphics, mouseX, mouseY, partialTick);
        int iconSize = Math.min(16, Math.min(width, height));
        int drawY = getY() + (height - iconSize) / 2;
        int tint = iconTint();
        String labelText = iconOnly || width < 44 ? "" : inlineLabel.getString();
        if (labelText.isEmpty()) {
            icon.draw(guiGraphics, getX() + (width - iconSize) / 2, drawY, iconSize, tint);
            return;
        }

        Font font = Minecraft.getInstance().font;
        String fitted = WhiteRoundedUi.fitText(font, labelText, width - 24);
        int totalWidth = iconSize + 3 + font.width(fitted);
        int drawX = getX() + (width - totalWidth) / 2;
        icon.draw(guiGraphics, drawX, drawY, iconSize, tint);
        boolean rounded = WhiteRoundedUi.active();
        int ink = active ? 0xFFF3EFE0 : 0xFF888888;
        if (rounded) {
            ink = active && !isSelected() && !isHoveredOrFocused() ? WhiteRoundedUi.color(WhiteRoundedUi.INK) : tint;
        }
        guiGraphics.text(font, fitted, drawX + iconSize + 3, getY() + (height - 8) / 2, ink, !rounded);
    }
}
