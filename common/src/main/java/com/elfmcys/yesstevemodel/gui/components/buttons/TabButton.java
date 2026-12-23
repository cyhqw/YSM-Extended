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
    private boolean flat;

    public void setFlat(boolean flat) {
        this.flat = flat;
    }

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
        boolean highlight = isHighlighted();
        int ink;
        int textY;
        if (flat) {
            if (highlight) g.fill(getX(), getY(), getRight(), getBottom(), theme.control());
            if (selected && horizontal) {
                g.fill(getX() + 6, getBottom() - 5, getRight() - 6, getBottom() - 3, theme.accent());
            } else if (selected) {
                g.fill(getX() + 2, getY() + 4, getX() + 4, getBottom() - 4, theme.accent());
            }
            ink = selected ? WhiteRoundedUi.MODERN_ACCENT_BLUE : highlight ? theme.ink() : theme.muted();
            textY = getY() + (height - 9) / 2;
        } else if (theme.isRounded()) {
            int fill = selected ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY_CONTAINER) : (highlight ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER) : 0);
            if (fill != 0) {
                RoundedRect.pill(g, getX(), getY(), width, height, fill);
            }
            if (isFocused()) {
                RoundedRect.pillOutline(g, getX(), getY(), width, height, 1.0F, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY));
            }
            if (selected && horizontal) {
                int barW = Math.max(16, width - 20);
                RoundedRect.pill(g, getX() + (width - barW) / 2.0F, getBottom() - 2.5F, barW, 2.5F, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY));
            } else if (selected) {
                RoundedRect.pill(g, getX() + 3, getY() + 5, 2.5F, height - 10, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY));
            }
            ink = selected ? WhiteRoundedUi.color(WhiteRoundedUi.ON_PRIMARY_CONTAINER)
                    : (highlight ? WhiteRoundedUi.color(WhiteRoundedUi.INK) : WhiteRoundedUi.color(WhiteRoundedUi.INK_SECONDARY));
            textY = getY() + (height - 9) / 2 + 1;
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
        if (flat) {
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
