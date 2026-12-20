package com.elfmcys.yesstevemodel.client.wheel;

import com.elfmcys.yesstevemodel.gpu.Pie;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

final class WheelSlotButton extends Button {
    private final WheelLayout wheel;
    private final int index;
    private final Font font;
    private final boolean selected;
    private final String number;
    private WheelLabel label;
    private boolean empty;

    WheelSlotButton(WheelLayout wheel, int index, Font font, boolean selected, Runnable choose) {
        super(wheel.x() + (int)(Math.cos((index + .5) * WheelLayout.ANGLE) * wheel.radius() * .70) - 8,
                wheel.y() + (int)(Math.sin((index + .5) * WheelLayout.ANGLE) * wheel.radius() * .70) - 8,
                16, 16, Component.empty(), ignored -> choose.run(), DEFAULT_NARRATION);
        this.wheel = wheel;
        this.index = index;
        this.font = font;
        this.selected = selected;
        this.number = Integer.toString(index + 1);
    }

    void describe(String name, boolean empty) {
        this.empty = empty;
        setMessage(WheelScreen.text("slot_label", index + 1, name));
        setTooltip(Tooltip.create(getMessage()));
        label = WheelLabel.fit(font, name, Math.max(10, (int)(wheel.radius() * .43)), 1);
    }

    @Override public boolean isMouseOver(double mouseX, double mouseY) { return isActive() && wheel.sector(mouseX, mouseY) == index; }

    @Override protected void extractContents(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        isHovered = isMouseOver(mouseX, mouseY);
        boolean focus = isHighlighted();
        boolean whiteRounded = ExpressionWheelSkin.isWhiteRounded();
        int fill;
        if (whiteRounded) {
            fill = selected ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY_CONTAINER)
                    : focus ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER) : WhiteRoundedUi.card();
        } else {
            fill = selected ? ExpressionWheelSkin.selected() : focus ? 0xFF393939 : ExpressionWheelSkin.cell();
        }
        int rim = selected || focus ? ExpressionWheelSkin.accent() : ExpressionWheelSkin.edge();
        float start = (float)(index * WheelLayout.ANGLE + .02), end = (float)((index + 1) * WheelLayout.ANGLE - .02);
        Pie.draw(graphics, wheel.x(), wheel.y(), wheel.hubRadius() + 1, wheel.radius(), start, end, fill);
        Pie.draw(graphics, wheel.x(), wheel.y(), wheel.radius() - (selected || focus ? 2.5f : 1), wheel.radius(), start, end, rim);
        int centerX = getX() + 8, centerY = getY() + 8;
        boolean showName = wheel.radius() >= 62 && !empty && !label.lines().isEmpty();
        int numberColor = selected || focus ? ExpressionWheelSkin.accent() : ExpressionWheelSkin.muted();
        graphics.text(font, number, centerX - font.width(number) / 2, centerY - 9 / 2 - (showName ? 5 : 0), numberColor, !whiteRounded);
        if (showName) {
            FormattedCharSequence line = label.lines().getFirst();
            int labelColor = whiteRounded && selected ? WhiteRoundedUi.color(WhiteRoundedUi.ON_PRIMARY_CONTAINER) : ExpressionWheelSkin.ink();
            graphics.text(font, line, centerX - font.width(line) / 2, centerY + 1, labelColor, !whiteRounded);
        }
    }
}
