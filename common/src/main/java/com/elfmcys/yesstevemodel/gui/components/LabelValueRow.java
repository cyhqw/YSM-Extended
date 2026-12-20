package com.elfmcys.yesstevemodel.gui.components;

import com.elfmcys.yesstevemodel.gui.OptionRow;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

public final class LabelValueRow extends OptionRow<Object> {
    private final String labelKey;
    private final String value;
    private List<FormattedCharSequence> lines = List.of();

    public LabelValueRow(String labelKey, String value) {
        super(0, 0, 0, 18, null);
        this.labelKey = labelKey;
        this.value = value;
    }

    @Override
    public void setWidth(int width) {
        super.setWidth(width);
        Font font = Minecraft.getInstance().font;
        Component text = Component.translatable(labelKey).withColor(theme.ink()).append("  ").append(Component.literal(value).withColor(theme.muted()));
        lines = font.split(text, Math.max(1, width - 16));
        height = Math.max(18, lines.size() * (font.lineHeight + 1) + 8);
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
        if (theme.isRounded()) {
            WhiteRoundedUi.drawCard(g, getX(), getY(), width, height, 6.0F, 0, theme.cell(), theme.softEdge());
        } else {
            g.fill(getX(), getY(), getX() + width, getY() + height, theme.cell());
        }

        Font font = Minecraft.getInstance().font;
        int lineY = getY() + 4;
        for (FormattedCharSequence line : lines) {
            g.text(font, line, getX() + 8, lineY, theme.ink(), false);
            lineY += font.lineHeight + 1;
        }
    }

    @Override
    protected void renderControl(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    }
}
