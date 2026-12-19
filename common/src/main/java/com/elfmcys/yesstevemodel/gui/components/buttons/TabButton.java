package com.elfmcys.yesstevemodel.gui.components.buttons;

import net.minecraft.client.input.MouseButtonEvent;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import com.elfmcys.yesstevemodel.gui.OptionGroup;
import com.elfmcys.yesstevemodel.gui.DefaultUiTheme;

import java.util.function.Consumer;

public class TabButton extends AbstractWidget {
    private final DefaultUiTheme theme;

    private final OptionGroup group;
    private final Consumer<OptionGroup> onSelect;
    private boolean selected;
    private boolean horizontal;

    public TabButton(int x, int y, int width, int height, DefaultUiTheme theme, OptionGroup group, Consumer<OptionGroup> onSelect) {
        super(x, y, width, height, group.getTitle());
        this.theme = theme;
        this.group = group;
        this.onSelect = onSelect;
    }

    public OptionGroup getGroup() {
        return group;
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
    }

    public void setHorizontal(boolean horizontal) {
        this.horizontal = horizontal;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        float partialTick = g.partialTicks();
        boolean highlight = isHighlighted();
        g.fill(getX(), getY(), getRight(), getBottom(), theme.cell(selected, highlight));
        if (isFocused()) g.outline(getX(), getY(), width, height, theme.muted());
        if (selected && !horizontal) {
            int tip = getRight() - 9, middle = getY() + height / 2;
            for (int step = 0; step < 3; step++) {
                g.fill(tip - step, middle - step, tip - step + 1, middle - step + 1, theme.ink());
                g.fill(tip - step, middle + step, tip - step + 1, middle + step + 1, theme.ink());
            }
        }
        int ink = selected || highlight ? theme.ink() : theme.muted();
        int textY = getY() + (height - 8) / 2;
        if (horizontal) {
            int tw = Minecraft.getInstance().font.width(getMessage());
            int textX = getX() + Math.max(6, (width - tw) / 2);
            g.text(Minecraft.getInstance().font, getMessage(), textX, textY, ink, false);
        } else {
            g.text(Minecraft.getInstance().font, getMessage(), getX() + 10, textY, ink, false);
        }
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        onSelect.accept(group);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        defaultButtonNarrationText(out);
    }
}
