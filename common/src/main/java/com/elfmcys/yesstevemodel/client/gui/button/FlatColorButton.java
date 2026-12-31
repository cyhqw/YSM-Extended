package com.elfmcys.yesstevemodel.client.gui.button;

import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.DefaultUiTheme;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiGraphicsExtractor.HoveredTextEffects;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Button.OnPress;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class FlatColorButton extends Button {
    private boolean selected;
    private boolean borderless;
    private List<Component> tooltip;

    public FlatColorButton(int x, int y, int width, int height, Component component, OnPress onPress) {
        super(x, y, width, height, component, onPress, DEFAULT_NARRATION);
    }

    public FlatColorButton setTooltipText(String str) {
        this.tooltip = Collections.singletonList(Component.translatable(str));
        return this;
    }

    public FlatColorButton setTooltipLines(List<Component> list) {
        this.tooltip = list;
        return this;
    }

    public void renderTooltip(GuiGraphicsExtractor guiGraphics, Screen screen, int mouseX, int mouseY) {
        if (isHovered && tooltip != null) {
            guiGraphics.setComponentTooltipForNextFrame(Minecraft.getInstance().font, tooltip, mouseX, mouseY);
        }
    }

    protected int iconTint() {
        if (!WhiteRoundedUi.active()) return active ? 0xFFFFFFFF : 0xFF999999;
        if (!active) return WhiteRoundedUi.color(WhiteRoundedUi.INK_DISABLED);
        if (borderless) {
            if (isHoveredOrFocused()) return WhiteRoundedUi.color(WhiteRoundedUi.ON_PRIMARY_CONTAINER);
            return WhiteRoundedUi.color(selected ? WhiteRoundedUi.PRIMARY : WhiteRoundedUi.INK_SECONDARY);
        }
        if (selected) return WhiteRoundedUi.ON_PRIMARY;
        return WhiteRoundedUi.color(isHoveredOrFocused() ? WhiteRoundedUi.PRIMARY : WhiteRoundedUi.INK_SECONDARY);
    }

    public boolean isSelected() {
        return selected;
    }

    public void setBorderless() {
        borderless = true;
    }

    public void extractContents(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        if (borderless) {
            if (isHoveredOrFocused()) WhiteRoundedUi.drawButtonHighlight(guiGraphics, this, alpha);
            return;
        }
        if (!WhiteRoundedUi.active()) {
            DefaultUiTheme theme = DefaultUiTheme.configured();
            int fill = !active ? theme.cell() : selected ? theme.selected() : theme.control();
            guiGraphics.fill(getX(), getY(), getX() + width, getY() + height, fill);
            if (isHoveredOrFocused()) {
                int border = (fill & 0xFF000000) | 0xF3EFE0;
                guiGraphics.fill(getX(), getY() + 1, getX() + 1, getY() + height - 1, border);
                guiGraphics.fill(getX(), getY(), getX() + width, getY() + 1, border);
                guiGraphics.fill(getX() + width - 1, getY() + 1, getX() + width, getY() + height - 1, border);
                guiGraphics.fill(getX(), getY() + height - 1, getX() + width, getY() + height, border);
            }
            extractScrollingStringOverContents(
                    guiGraphics.textRendererForWidget(this, HoveredTextEffects.NONE), getMessage().copy().withColor(0xF3EFE0), 2);
            return;
        }

        boolean highlight = active && isHoveredOrFocused();
        int minSize = Math.min(width, height);
        float radius = minSize <= 22 ? minSize * 0.5F : 6.0F;
        int fill;
        int border;
        int ink;
        if (!active) {
            fill = WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_CONTAINER);
            border = WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE_VARIANT);
            ink = WhiteRoundedUi.color(WhiteRoundedUi.INK_DISABLED);
        } else if (selected) {
            fill = WhiteRoundedUi.color(highlight ? WhiteRoundedUi.PRIMARY_HOVER : WhiteRoundedUi.PRIMARY);
            border = fill;
            ink = WhiteRoundedUi.ON_PRIMARY;
        } else {
            fill = WhiteRoundedUi.color(highlight ? WhiteRoundedUi.SURFACE_HOVER : WhiteRoundedUi.SURFACE_CONTAINER);
            border = WhiteRoundedUi.color(highlight ? WhiteRoundedUi.PRIMARY : WhiteRoundedUi.OUTLINE);
            ink = WhiteRoundedUi.color(highlight ? WhiteRoundedUi.ON_PRIMARY_CONTAINER : WhiteRoundedUi.INK);
        }
        RoundedRect.fill(guiGraphics, getX(), getY(), width, height, radius, fill);
        RoundedRect.outline(guiGraphics, getX(), getY(), width, height, radius, 1.0F, border);

        String label = getMessage().getString();
        if (!label.isEmpty()) {
            Font font = Minecraft.getInstance().font;
            int maxWidth = Math.max(1, width - 8);
            if (font.width(label) > maxWidth) {
                extractScrollingStringOverContents(guiGraphics.textRendererForWidget(this, HoveredTextEffects.NONE),
                        getMessage().copy().withColor(ink & 0xFFFFFF), 4);
                return;
            }
            guiGraphics.text(font, label, getX() + (width - font.width(label)) / 2, getY() + (height - 9) / 2 + 1, ink, false);
        }
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
    }
}
