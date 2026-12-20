package com.elfmcys.yesstevemodel.gui;

import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;

public abstract class OptionRow<T> extends AbstractWidget {
    protected final Option<T> option;
    protected DefaultUiTheme theme = DefaultUiTheme.DARK;

    protected OptionRow(int x, int y, int width, int height, Option<T> option) {
        super(x, y, width, height, option == null ? Component.empty() : option.getLabel());
        this.option = option;
    }

    public Option<T> getOption() {
        return option;
    }

    public void refresh() {
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        float partialTick = g.partialTicks();
        boolean dirty = option != null && option.isDirty();
        if (theme.isRounded()) {
            int bg = dirty ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER) : (isHovered() ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_CONTAINER) : theme.cell());
            int border = dirty ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : theme.softEdge();
            WhiteRoundedUi.drawCard(g, getX(), getY(), width, height, 6.0f, 0, bg, border);
            if (dirty) {
                // Marks dirty rows with a primary accent bar.
                RoundedRect.pill(g, getX() + 2, getY() + 4, 2.5f, height - 8, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY));
            }
        } else {
            g.fill(getX(), getY(), getX() + width, getY() + height, theme.cell(dirty, isHovered()));
        }

        Component label = getMessage();
        int textY = getY() + (height - 8) / 2;
        g.enableScissor(getX() + 8, getY(), controlX() - 3, getBottom());
        g.text(Minecraft.getInstance().font, label, getX() + 8, textY, theme.ink(), false);
        g.disableScissor();
        renderControl(g, mouseX, mouseY, partialTick);
    }

    protected abstract void renderControl(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick);

    protected int controlX() {
        return getX() + width - controlWidth() - 6;
    }

    protected int controlY() {
        return getY() + (height - controlHeight()) / 2;
    }

    protected int controlWidth() {
        return 90;
    }

    protected int controlHeight() {
        return Math.min(height - 4, 16);
    }

    protected boolean isMouseOverControl(double mx, double my) {
        int cx = controlX();
        int cy = controlY();
        return mx >= cx && mx < cx + controlWidth() && my >= cy && my < cy + controlHeight();
    }

    public boolean isOverlayOpen() {
        return false;
    }

    public void closeOverlay() {
    }

    protected int overlayY(float scrollDisplay, int listHeight, ScreenRectangle frame) {
        int controlTop = controlY() - Math.round(scrollDisplay);
        int below = controlTop + controlHeight();
        return below + listHeight <= frame.bottom() ? below : Math.max(frame.top(), controlTop - listHeight);
    }

    public void renderOverlay(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick, float scrollDisplay, ScreenRectangle frame) {
    }

    public boolean overlayMouseClicked(double mouseX, double mouseY, int button, float scrollDisplay, ScreenRectangle frame) {
        return false;
    }

    public boolean overlayMouseScrolled(double mouseX, double mouseY, double delta, float scrollDisplay, ScreenRectangle frame) {
        return false;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
        defaultButtonNarrationText(out);
    }
}
