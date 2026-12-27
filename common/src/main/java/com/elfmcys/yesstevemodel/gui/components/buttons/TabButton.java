package com.elfmcys.yesstevemodel.gui.components.buttons;

import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.DefaultUiTheme;
import com.elfmcys.yesstevemodel.gui.OptionGroup;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;

public class TabButton extends AbstractWidget {
    private final DefaultUiTheme theme;
    private final OptionGroup group;
    private final Consumer<OptionGroup> onSelect;
    private boolean selected;
    private boolean horizontal;
    private final WhiteRoundedUi.SelectionBar selectionBar = new WhiteRoundedUi.SelectionBar();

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
    protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        boolean highlight = isHoveredOrFocused();
        int ink;
        int textY;
        if (theme.isDefaultConfig()) {
            g.fill(getX(), getY(), getRight(), getBottom(), selected || highlight ? theme.cell(selected, highlight) : theme.surface());
            if (selected) {
                if (horizontal) g.fill(getX(), getBottom() - 2, getRight(), getBottom(), theme.accent());
                else g.fill(getX(), getY(), getX() + 2, getBottom(), theme.accent());
            }
            ink = selected ? theme.primary() : highlight ? theme.ink() : theme.muted();
            textY = getY() + (height - 8) / 2;
        } else if (theme.isRounded()) {
            if (theme.isRoundedConfig() && (selected || highlight)) {
                RoundedRect.fill(g, getX(), getY(), width, height, 6, selected ? theme.selected() : theme.softEdge());
            }
            if (horizontal) {
                selectionBar.drawHorizontal(g, getX() + 6, getBottom(), width - 12, selected, highlight);
            } else {
                selectionBar.drawVertical(g, getX(), getY(), height, selected, highlight);
            }
            ink = selected ? WhiteRoundedUi.MODERN_ACCENT_BLUE : highlight ? theme.ink() : theme.muted();
            textY = getY() + (height - 9) / 2;
        } else {
            g.fill(getX(), getY(), getRight(), getBottom(), theme.cell(selected, highlight));
            if (isFocused()) g.outline(getX(), getY(), width, height, theme.muted());
            if (selected && !horizontal) {
                int tip = getRight() - 9, middle = getY() + height / 2;
                for (int step = 0; step < 3; step++) {
                    g.fill(tip - step, middle - step, tip - step + 1, middle - step + 1, theme.ink());
                    g.fill(tip - step, middle + step, tip - step + 1, middle + step + 1, theme.ink());
                }
            }
            ink = selected || highlight ? theme.ink() : theme.muted();
            textY = getY() + (height - 8) / 2;
        }

        Font font = Minecraft.getInstance().font;
        int textX;
        if (horizontal) {
            int tw = font.width(getMessage());
            textX = getX() + Math.max(6, (width - tw) / 2);
        } else {
            textX = getX() + (theme.isRounded() ? 12 : 10);
        }
        if (theme.isDefaultConfig()) {
            String label = WhiteRoundedUi.fitText(font, getMessage().getString(), width - (horizontal ? 4 : 16));
            if (horizontal) textX = getX() + (width - font.width(label)) / 2;
            g.text(font, label, textX, textY, ink, true);
        } else if (theme.isRounded()) {
            String label = WhiteRoundedUi.fitText(font, getMessage().getString(), getRight() - textX - 5);
            g.text(font, label, textX, textY, ink, false);
        } else {
            g.text(font, getMessage(), textX, textY, ink, false);
        }
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        onSelect.accept(group);
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        defaultButtonNarrationText(out);
    }
}
