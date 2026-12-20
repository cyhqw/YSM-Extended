package com.elfmcys.yesstevemodel.gui.components;

import com.elfmcys.yesstevemodel.gui.OptionRow;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

public final class HeaderRow extends OptionRow<Object> {
    private final String text;

    public HeaderRow(String text) {
        super(0, 0, 0, 22, null);
        this.text = text;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
        int fill = theme.isRounded() ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER) : theme.cell();
        int ink = theme.isRounded() ? WhiteRoundedUi.color(WhiteRoundedUi.ON_PRIMARY_CONTAINER) : theme.ink();
        if (theme.isRounded()) {
            WhiteRoundedUi.drawCard(g, getX(), getY(), width, height, 6.0F, 0, fill, theme.softEdge());
        } else {
            g.fill(getX(), getY(), getX() + width, getY() + height, fill);
        }

        g.text(Minecraft.getInstance().font, Component.literal(text).withStyle(ChatFormatting.BOLD), getX() + 8,
                getY() + (height - 8) / 2, ink, false);
    }

    @Override
    protected void renderControl(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    }
}
