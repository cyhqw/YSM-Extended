package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.DefaultUiTheme;
import com.elfmcys.yesstevemodel.gui.UiIcon;
import com.elfmcys.yesstevemodel.gui.components.buttons.FooterButton;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractScrollWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

abstract class ModelNoticeScreen extends ModelMenuScreen {
    private static final int TITLE_HEIGHT = 22;
    private final UiIcon icon;
    private final Component message;
    private DefaultUiTheme theme;
    private int left;
    private int panelWidth;

    ModelNoticeScreen(String titleKey, UiIcon icon, Component message) {
        super(Component.translatable(titleKey));
        this.icon = icon;
        this.message = message;
    }

    @Override
    public final void init() {
        clearWidgets();
        theme = DefaultUiTheme.forConfigScreen();
        panelWidth = Math.min(width - 24, Math.clamp(font.width(message) + 24, 260, 432));
        left = (width - panelWidth) / 2;
        int gap = theme.isRounded() ? 8 : 5;
        int buttonHeight = theme.isRounded() ? 18 : 21;
        int lineHeight = font.lineHeight + 2;
        var lines = font.split(message, Math.max(1, panelWidth - 24));
        Component hint = footerHint();
        int hintWidth = font.width(hint);
        int hintHeight = hintWidth > 0 ? font.lineHeight + 4 : 0;
        int fixedHeight = TITLE_HEIGHT + hintHeight + gap + buttonHeight + extraFooterHeight(panelWidth);
        int bodyHeight = Math.min(lines.size() * lineHeight + 16, height - 24 - fixedHeight);
        int top = (height - fixedHeight - bodyHeight) / 2;
        int bodyTop = top + TITLE_HEIGHT;
        addRenderableWidget(new AbstractScrollWidget(left + 4, bodyTop, panelWidth - 12, bodyHeight, message) {
            @Override
            protected int innerPadding() {
                return 8;
            }

            @Override
            protected int getInnerHeight() {
                return lines.size() * lineHeight;
            }

            @Override
            protected double scrollRate() {
                return lineHeight;
            }

            @Override
            protected void renderBackground(GuiGraphics g) {
                theme.drawPanelCard(g, left, top, panelWidth, TITLE_HEIGHT + getHeight() + hintHeight);
                theme.drawInlineTitle(g, font, icon, title, left + 10, top + 13, left + panelWidth - 12);
                if (hintWidth > 0) {
                    float scale = Math.min(0.8F, (panelWidth - 24F) / hintWidth);
                    g.pose().pushPose();
                    g.pose().translate(left + panelWidth - 12, getBottom(), 0);
                    g.pose().scale(scale, scale, 1);
                    g.drawString(font, hint, -hintWidth, 0, theme.muted(), !theme.isRounded());
                    g.pose().popPose();
                }
            }

            @Override
            protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
                int y = getY() + innerPadding();
                for (var line : lines) {
                    g.drawString(font, line, getX() + innerPadding(), y, theme.ink(), !theme.isRounded());
                    y += lineHeight;
                }
            }

            @Override
            protected void renderDecorations(GuiGraphics g) {
                if (!scrollbarVisible()) return;
                int x = getRight() + 1;
                int barHeight = Math.clamp(getHeight() * getHeight() / (getInnerHeight() + totalInnerPadding()),
                        Math.min(32, getHeight()), getHeight());
                int barTop = getY() + (int) (scrollAmount() * (getHeight() - barHeight) / getMaxScrollAmount());
                int color = isHoveredOrFocused() ? theme.accent() : theme.muted();
                if (theme.isRounded()) RoundedRect.pill(g, x, barTop, 3, barHeight, color);
                else g.fill(x, barTop, x + 4, barTop + barHeight, color);
            }

            @Override
            protected void updateWidgetNarration(NarrationElementOutput output) {
                output.add(NarratedElementType.TITLE, getMessage());
            }
        });
        addActions(left, bodyTop + bodyHeight + hintHeight + gap, panelWidth, buttonHeight);
    }

    protected Component footerHint() {
        return Component.empty();
    }

    protected int extraFooterHeight(int availableWidth) {
        return 0;
    }

    protected abstract void addActions(int x, int y, int width, int height);

    protected FooterButton action(int x, int y, int width, int height, Component label, Runnable handler, boolean primary) {
        var button = new FooterButton(x, y, width, height, theme, label, handler);
        button.setPrimary(primary);
        return addRenderableWidget(button);
    }

    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBlurredBackground(partialTick);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        ScreenRenderHelper.renderWidgets(this, g, mouseX, mouseY, partialTick);
    }
}
