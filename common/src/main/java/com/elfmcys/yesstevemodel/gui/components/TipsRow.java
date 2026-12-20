package com.elfmcys.yesstevemodel.gui.components;

import com.elfmcys.yesstevemodel.gui.OptionRow;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

public final class TipsRow extends OptionRow<Object> {
    private final String text;
    private List<FormattedCharSequence> cachedLines;
    private int cachedWidth = -1;

    public TipsRow(String text) {
        super(0, 0, 0, 0, null);
        this.text = text;
    }

    private void recomputeLines() {
        if (cachedWidth == width && cachedLines != null) return;
        Font font = Minecraft.getInstance().font;
        cachedLines = font.split(Component.literal(text), Math.max(20, width - 16));
        cachedWidth = width;
        height = Math.max(18, cachedLines.size() * 10 + 8);
    }

    @Override
    public void setWidth(int w) {
        super.setWidth(w);
        cachedLines = null;
        cachedWidth = -1;
        recomputeLines();
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
        recomputeLines();
        if (theme.isRounded()) {
            WhiteRoundedUi.drawCard(g, getX(), getY(), width, height, 6.0F, 0, theme.cell(), theme.softEdge());
        } else {
            g.fill(getX(), getY(), getX() + width, getY() + height, theme.cell());
        }

        Font font = Minecraft.getInstance().font;
        int y = getY() + 4;
        for (FormattedCharSequence line : cachedLines) {
            g.text(font, line, getX() + 8, y, theme.ink(), false);
            y += 10;
        }
    }

    @Override
    protected void renderControl(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    }
}
