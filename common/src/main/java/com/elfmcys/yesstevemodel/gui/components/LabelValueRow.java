package com.elfmcys.yesstevemodel.gui.components;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import com.elfmcys.yesstevemodel.gui.OptionRow;

public final class LabelValueRow extends OptionRow<Object> {
    private final String labelKey;
    private final String value;
    private java.util.List<FormattedCharSequence> lines = java.util.List.of();

    public LabelValueRow(String labelKey, String value) {
        super(0, 0, 0, 18, null);
        this.labelKey = labelKey;
        this.value = value;
    }

    @Override
    public void setWidth(int width) {
        super.setWidth(width);
        var font = Minecraft.getInstance().font;
        Component text = Component.translatable(labelKey).withColor(theme.ink()).append("  ").append(Component.literal(value).withColor(theme.muted()));
        lines = font.split(text, Math.max(1, width - 16));
        height = Math.max(18, lines.size() * (font.lineHeight + 1) + 8);
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        float partialTick = g.partialTicks();
        g.fill(getX(), getY(), getX() + width, getY() + height, theme.cell());
        var font = Minecraft.getInstance().font;
        int lineY = getY() + 4;
        for (var line : lines) { g.text(font, line, getX() + 8, lineY, theme.ink(), false); lineY += font.lineHeight + 1; }
    }

    @Override
    protected void renderControl(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    }
}
