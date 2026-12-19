package com.elfmcys.yesstevemodel.gui.components;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import com.elfmcys.yesstevemodel.gui.OptionRow;

public final class HeaderRow extends OptionRow<Object> {
    private final String text;

    public HeaderRow(String text) {
        super(0, 0, 0, 22, null);
        this.text = text;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        float partialTick = g.partialTicks();
        g.fill(getX(), getY(), getX() + width, getY() + height, theme.cell());
        g.text(Minecraft.getInstance().font, Component.literal(text).withStyle(ChatFormatting.BOLD), getX() + 8, getY() + (height - 8) / 2, theme.ink(), false);
    }

    @Override
    protected void renderControl(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    }
}
