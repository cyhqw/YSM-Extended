package com.elfmcys.yesstevemodel.gui.components;

import net.minecraft.client.input.MouseButtonEvent;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import com.elfmcys.yesstevemodel.gui.Option;
import com.elfmcys.yesstevemodel.gui.OptionRow;

public class BooleanOptionRow extends OptionRow<Boolean> {
    public BooleanOptionRow(int x, int y, int width, int height, Option<Boolean> option) {
        super(x, y, width, height, option);
    }

    @Override
    protected int controlWidth() { return 24; }

    @Override
    protected void renderControl(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        boolean value = option.get();
        boolean highlight = isMouseOverControl(mouseX, mouseY) || isFocused();
        int left = controlX(), top = getY() + (height - 12) / 2, right = left + controlWidth();
        g.fill(left, top, right, top + 12, value ? theme.primary() : theme.toolbar());
        g.outline(left, top, controlWidth(), 12, highlight ? theme.accent() : value ? theme.primary() : theme.edge());
        int thumb = value ? right - 10 : left + 2;
        g.fill(thumb, top + 2, thumb + 8, top + 10, value ? theme.onPrimary() : theme.muted());
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        if (isMouseOverControl(mouseX, mouseY)) {
            option.setPending(!option.get());
        }
    }
}
