package com.elfmcys.yesstevemodel.gui.components;

import com.elfmcys.yesstevemodel.gui.Option;
import com.elfmcys.yesstevemodel.gui.OptionRow;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import java.text.DecimalFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;

public class SliderOptionRow extends OptionRow<Double> {
    private final double min;
    private final double max;
    private final double step;
    private final String suffix;
    private final DecimalFormat format;
    private final String minLabel, maxLabel;
    private boolean dragging;

    public SliderOptionRow(int x, int y, int width, int height, Option<Double> option, double min, double max, double step, String suffix) {
        super(x, y, width, height, option);
        this.min = Math.min(min, max);
        this.max = Math.max(min, max);
        this.step = Math.max(step, 0.0d);
        this.suffix = suffix == null ? "" : suffix;
        this.format = this.step >= 1.0d ? new DecimalFormat("0") : new DecimalFormat("0.0");
        this.minLabel = format.format(this.min) + this.suffix;
        this.maxLabel = format.format(this.max) + this.suffix;
    }

    @Override
    protected int controlWidth() {
        if (theme.isDefaultConfig()) return Math.clamp(width * 2 / 5, 78, 165);
        return Math.clamp(width / 2, 100, 260);
    }

    private int trackEnd() {
        Font font = Minecraft.getInstance().font;
        int labelWidth = Math.max(24, Math.max(font.width(minLabel), font.width(maxLabel)));
        return controlX() + controlWidth() - Math.min(labelWidth, controlWidth() / 2) - 8;
    }

    @Override
    protected void renderControl(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int left = controlX() + 2, right = trackEnd(), middle = getY() + height / 2;
        double value = option.get() == null ? min : option.get();
        double range = max - min;
        double t = range <= 0.0d ? 0.0d : Math.clamp((value - min) / range, 0.0d, 1.0d);
        int thumb = left + (int)Math.round(t * (right - left));
        boolean highlight = dragging || isFocused() || isMouseOverControl(mouseX, mouseY);
        if (theme.isRounded()) {
            WhiteRoundedUi.drawSlider(g, left, right, middle, t, highlight, active, alpha);
        } else if (theme.isDefaultConfig()) {
            g.fill(left, middle - 1, right + 1, middle + 1, theme.softEdge());
            g.fill(left, middle - 1, thumb, middle + 1, theme.accent());
            g.fill(thumb - 2, middle - 4, thumb + 2, middle + 4, dragging || isHovered() ? theme.primary() : theme.ink());
        } else {
            g.fill(left, middle - 1, right + 1, middle + 1, theme.edge());
            g.fill(left, middle - 1, thumb, middle + 1, theme.muted());
            g.fill(thumb - 2, middle - 4, thumb + 2, middle + 4, highlight ? theme.accent() : theme.primary());
        }

        String display = format.format(value) + suffix;
        Font font = Minecraft.getInstance().font;
        int displayColor = theme.isRounded()
                ? WhiteRoundedUi.color(highlight ? WhiteRoundedUi.PRIMARY : WhiteRoundedUi.INK_SECONDARY)
                : (highlight ? theme.ink() : theme.muted());
        if (theme.isDefaultConfig()) displayColor = dragging || isHovered() ? theme.accent() : theme.ink();
        g.text(font, display, controlX() + controlWidth() - font.width(display), middle - 4, displayColor, theme.isDefaultConfig());
    }

    @Override
    protected boolean isMouseOverControl(double mouseX, double mouseY) {
        return mouseX <= trackEnd() + 2 && super.isMouseOverControl(mouseX, mouseY);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        if (isMouseOverControl(mouseX, mouseY)) {
            dragging = true;
            updateFromMouse(mouseX);
        }
    }

    @Override
    protected void onDrag(MouseButtonEvent event, double dx, double dy) {
        if (dragging) updateFromMouse(event.x());
    }

    @Override
    public void onRelease(MouseButtonEvent event) {
        dragging = false;
    }

    private void updateFromMouse(double mouseX) {
        int left = controlX() + 2;
        double t = Math.clamp((mouseX - left) / (trackEnd() - left), 0.0d, 1.0d);
        double raw = min + t * (max - min);
        if (step > 0.0d) raw = step * Math.round(raw / step);
        option.setPending(Math.clamp(raw, min, max));
    }
}
