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

    public IconButton(int x, int y, int width, int height, UiIcon icon, OnPress onPress) {
        this(x, y, width, height, icon, Component.empty(), onPress);
    }

    public IconButton(int x, int y, int width, int height, UiIcon icon, Component inlineLabel, OnPress onPress) {
        super(x, y, width, height, Component.empty(), onPress);
        this.icon = icon;
        this.inlineLabel = inlineLabel == null ? Component.empty() : inlineLabel;
    }

    @Override
    public void extractContents(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.extractContents(guiGraphics, mouseX, mouseY, partialTick);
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
        icon.draw(guiGraphics, drawX, drawY, 16, iconTint());
        if (hasLabel && !fitted.isEmpty()) {
            if (!WhiteRoundedUi.active()) {
                guiGraphics.text(font, fitted, drawX + 16 + gap, getY() + (height - 8) / 2, active ? 0xFFF3EFE0 : 0xFF888888, true);
                return;
            }
            int ink = !active ? WhiteRoundedUi.color(WhiteRoundedUi.INK_DISABLED)
                    : isSelected() ? WhiteRoundedUi.ON_PRIMARY
                    : isHoveredOrFocused() ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY)
                    : WhiteRoundedUi.color(WhiteRoundedUi.INK);
            guiGraphics.text(font, fitted, drawX + 16 + gap, getY() + (height - 8) / 2, ink, false);
        }
    }
}
