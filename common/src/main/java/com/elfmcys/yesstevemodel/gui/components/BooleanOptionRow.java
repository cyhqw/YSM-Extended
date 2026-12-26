package com.elfmcys.yesstevemodel.gui.components;

import com.elfmcys.yesstevemodel.gui.Option;
import com.elfmcys.yesstevemodel.gui.OptionRow;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;

public class BooleanOptionRow extends OptionRow<Boolean> {
    public BooleanOptionRow(int x, int y, int width, int height, Option<Boolean> option) {
        super(x, y, width, height, option);
    }

    @Override
    protected int controlWidth() {
        if (theme.isDefaultConfig()) return 12;
        return theme.isRounded() ? 28 : 24;
    }

    @Override
    protected void renderControl(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        boolean value = option.get();
        boolean highlight = isMouseOverControl(mouseX, mouseY) || isFocused();
        if (theme.isRounded()) {
            WhiteRoundedUi.drawSwitch(g, controlX(), getY() + (height - 14) / 2, controlWidth(), 14, value, highlight, active, alpha);
        } else if (theme.isDefaultConfig()) {
            int x = controlX(), y = getY() + (height - 12) / 2;
            g.fill(x, y, x + 12, y + 12, theme.surface());
            g.outline(x, y, 12, 12, value || isHovered() ? theme.accent() : theme.edge());
            if (value) g.fill(x + 2, y + 2, x + 10, y + 10, theme.accent());
        } else {
            int left = controlX(), top = getY() + (height - 12) / 2, right = left + controlWidth();
            g.fill(left, top, right, top + 12, value ? theme.primary() : theme.toolbar());
            g.outline(left, top, controlWidth(), 12, highlight ? theme.accent() : value ? theme.primary() : theme.edge());
            int thumb = value ? right - 10 : left + 2;
            g.fill(thumb, top + 2, thumb + 8, top + 10, value ? theme.onPrimary() : theme.muted());
        }
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        if (theme.isDefaultConfig() || isMouseOverControl(mouseX, mouseY)) {
            option.setPending(!option.get());
        }
    }
}
