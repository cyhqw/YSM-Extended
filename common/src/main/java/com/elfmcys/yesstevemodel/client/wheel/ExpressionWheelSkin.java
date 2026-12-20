package com.elfmcys.yesstevemodel.client.wheel;

import com.elfmcys.yesstevemodel.client.gui.button.AnimationSlider;
import com.elfmcys.yesstevemodel.client.gui.button.ConfigCheckBox;
import com.elfmcys.yesstevemodel.gpu.Pie;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.DefaultUiTheme;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiGraphicsExtractor.HoveredTextEffects;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import static com.elfmcys.yesstevemodel.client.wheel.ClassicActionConfigPanel.fade;

final class ExpressionWheelSkin {
    private static final String[] KEYS = {"1", "2", "3", "4", "5", "6", "7", "8"};

    private ExpressionWheelSkin() {
    }

    static boolean isWhiteRounded() {
        return WhiteRoundedUi.active();
    }

    static int surface() {
        return isWhiteRounded() ? WhiteRoundedUi.frosted(WhiteRoundedUi.color(WhiteRoundedUi.SURFACE)) : DefaultUiTheme.DARK.surface();
    }

    static int cell() {
        return isWhiteRounded() ? WhiteRoundedUi.card() : DefaultUiTheme.DARK.cell();
    }

    static int edge() {
        return isWhiteRounded() ? WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE) : DefaultUiTheme.DARK.edge();
    }

    static int accent() {
        return isWhiteRounded() ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : DefaultUiTheme.DARK.accent();
    }

    static int ink() {
        return isWhiteRounded() ? WhiteRoundedUi.color(WhiteRoundedUi.INK) : DefaultUiTheme.DARK.ink();
    }

    static int muted() {
        return isWhiteRounded() ? WhiteRoundedUi.color(WhiteRoundedUi.INK_SECONDARY) : DefaultUiTheme.DARK.muted();
    }

    static int selected() {
        return isWhiteRounded() ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY_CONTAINER) : DefaultUiTheme.DARK.selected();
    }

    static void outerPlate(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom, int color) {
        if (isWhiteRounded()) {
            RoundedRect.fill(graphics, left, top, right - left, bottom - top, 8.0F, color);
        } else {
            graphics.fill(left + 2, top, right - 2, top + 1, color);
            graphics.fill(left, top + 1, right, bottom - 1, color);
            graphics.fill(left + 2, bottom - 1, right - 2, bottom, color);
        }
    }

    static void hub(GuiGraphicsExtractor graphics, WheelLayout layout, Component label, double heading, boolean pointing, boolean focused, float opacity) {
        float hub = layout.hubRadius();
        boolean whiteRounded = isWhiteRounded();
        int fill = whiteRounded ? (focused ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY_CONTAINER) : WhiteRoundedUi.card())
                : (focused ? DefaultUiTheme.DARK.selected() : DefaultUiTheme.DARK.surface());
        int rim = whiteRounded ? WhiteRoundedUi.color(focused ? WhiteRoundedUi.PRIMARY : WhiteRoundedUi.OUTLINE)
                : (focused ? DefaultUiTheme.DARK.accent() : DefaultUiTheme.DARK.edge());
        if (whiteRounded) Pie.draw(graphics, layout.x(), layout.y() + 1.5f, 0, hub + 2, 0, Pie.tau, fade(0x28000000, opacity), 2.5f);
        Pie.draw(graphics, layout.x(), layout.y(), 0, hub, 0, Pie.tau, fade(fill, opacity));
        Pie.draw(graphics, layout.x(), layout.y(), hub - 1.5f, hub, 0, Pie.tau, fade(rim, opacity));
        if (pointing) Pie.draw(graphics, layout.x(), layout.y(), hub - 3, hub, (float)heading - .31f, (float)heading + .31f, fade(accent(), opacity));
        var font = Minecraft.getInstance().font;
        float scale = Math.min(1, hub * 1.65f / Math.max(1, font.width(label)));
        graphics.pose().pushMatrix();
        graphics.pose().translate(layout.x(), layout.y()).scale(scale);
        int textColor = whiteRounded ? WhiteRoundedUi.color(focused ? WhiteRoundedUi.ON_PRIMARY_CONTAINER : WhiteRoundedUi.INK) : DefaultUiTheme.DARK.ink();
        graphics.text(font, label, -font.width(label) / 2, -9 / 2, fade(textColor, opacity), !whiteRounded);
        graphics.pose().popMatrix();
    }

    static void sector(GuiGraphicsExtractor graphics, WheelLayout layout, float radius, float start, float end,
                       boolean enabled, boolean active, boolean gear, boolean gearSelected, float opacity) {
        boolean whiteRounded = isWhiteRounded();
        int fill, rim, gearFill;
        if (whiteRounded) {
            fill = active ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY_CONTAINER) : WhiteRoundedUi.color(enabled ? 0xF5FFFFFF : 0xCCF1F3F4);
            rim = active ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : WhiteRoundedUi.color(enabled ? WhiteRoundedUi.OUTLINE : 0x99DADCE0);
            gearFill = WhiteRoundedUi.color(gearSelected ? WhiteRoundedUi.PRIMARY : WhiteRoundedUi.SURFACE_CONTAINER_HIGH);
        } else {
            fill = active ? DefaultUiTheme.DARK.selected() : enabled ? 0xFF202020 : 0xB0181818;
            rim = active ? DefaultUiTheme.DARK.accent() : enabled ? DefaultUiTheme.DARK.edge() : 0x805C5C5C;
            gearFill = gearSelected ? 0xFF686868 : 0xFF393939;
        }

        Pie.draw(graphics, layout.x(), layout.y(), layout.hubRadius() + 1, radius, start, end, fade(fill, opacity));
        Pie.draw(graphics, layout.x(), layout.y(), radius - (active ? 3 : whiteRounded ? 1.3f : 1.5f), radius, start, end, fade(rim, opacity), .45f);
        if (gear) Pie.draw(graphics, layout.x(), layout.y(), layout.hubRadius() + 1, radius * .50f, start, end, fade(gearFill, opacity));
    }

    static void faders(GuiGraphicsExtractor graphics, int centerX, int centerY, int color) {
        graphics.fill(centerX - 5, centerY - 3, centerX + 5, centerY - 2, color);
        graphics.fill(centerX - 2, centerY - 4, centerX, centerY - 1, color);
        graphics.fill(centerX - 5, centerY + 2, centerX + 5, centerY + 3, color);
        graphics.fill(centerX + 1, centerY + 1, centerX + 3, centerY + 4, color);
    }

    static void slotIcon(GuiGraphicsExtractor graphics, int centerX, int centerY, WheelCatalog.Entry entry, boolean preset, int slot, float opacity) {
        int ink = fade(accent(), opacity);
        if (preset || entry != null && entry.configOnly()) { faders(graphics, centerX, centerY, ink); return; }
        if (entry != null && entry.key().startsWith("#")) {
            if (entry.key().equals("#return")) {
                graphics.fill(centerX - 4, centerY, centerX + 5, centerY + 2, ink);
                graphics.fill(centerX + 3, centerY - 4, centerX + 5, centerY, ink);
                for (int step = 0; step < 3; step++) graphics.fill(centerX - 5 + step, centerY - step, centerX - 4 + step, centerY + 2 + step, ink);
            } else {
                graphics.fill(centerX - 5, centerY - 4, centerX - 1, centerY - 2, ink);
                graphics.outline(centerX - 5, centerY - 2, 11, 7, ink);
            }
        } else if (entry == null) {
            for (int step = 0; step < 5; step++) graphics.fill(centerX - 2 + step, centerY - 4 + step, centerX - 1 + step, centerY + 5 - step, ink);
        } else if (isWhiteRounded()) {
            RoundedRect.fill(graphics, centerX - 7, centerY - 6, 14.0F, 12.0F, 4.0F, fade(WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER), opacity));
            RoundedRect.outline(graphics, centerX - 7, centerY - 6, 14.0F, 12.0F, 4.0F, 0.9F, fade(WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY_CONTAINER), opacity));
            var font = Minecraft.getInstance().font;
            graphics.text(font, KEYS[slot], centerX - font.width(KEYS[slot]) / 2, centerY - 4, ink, false);
        } else {
            graphics.fill(centerX - 7, centerY - 6, centerX + 7, centerY + 6, fade(0xFF404040, opacity));
            graphics.centeredText(Minecraft.getInstance().font, KEYS[slot], centerX, centerY - 4, ink);
        }
    }

    static Button button(int left, int top, int width, Component label, Runnable action, boolean primary) {
        return new Button(left, top, width, 16, label, ignored -> action.run(), Supplier::get) {
            @Override public void extractContents(GuiGraphicsExtractor graphics) {
                if (isWhiteRounded()) {
                    WhiteRoundedUi.drawPillButton(graphics, Minecraft.getInstance().font, getX(), getY(), getWidth(), getHeight(), getMessage(),
                            primary, active, isHighlighted(), isFocused(), alpha);
                    return;
                }

                boolean selected = active && isHighlighted();
                var theme = DefaultUiTheme.DARK;
                graphics.fill(getX(), getY(), getRight(), getBottom(), fade(selected || primary && active ? theme.accent() : active ? theme.edge() : theme.cell(), alpha));
                graphics.fill(getX() + 1, getY() + 1, getRight() - 1, getBottom() - 1,
                        fade(primary && active ? (selected ? theme.accent() : theme.ink()) : selected ? theme.selected() : theme.cell(), alpha));
                extractScrollingStringOverContents(graphics.textRendererForWidget(this, HoveredTextEffects.NONE),
                        getMessage().copy().withColor(!active ? theme.muted() : primary ? theme.surface() : theme.ink()), 2);
            }
        };
    }

    static ConfigCheckBox choice(Component label, Consumer<Boolean> action, boolean radio) {
        return new ConfigCheckBox(0, 0, label, action) {
            @Override protected int labelOffset() { return radio ? 14 : super.labelOffset(); }

            @Override protected int disabledTextColor() { return muted() & 0xFFFFFF; }

            @Override protected int textColor() {
                // ConfigCheckBox supplies the alpha channel.
                return isWhiteRounded() ? WhiteRoundedUi.color(WhiteRoundedUi.INK) & 0xFFFFFF : 0xFFFFFF;
            }

            @Override protected void drawIndicator(GuiGraphicsExtractor graphics, boolean checked, int tint) {
                int left = getX(), top = getY();
                if (isWhiteRounded()) {
                    int rowBg = isHighlighted() ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER)
                            : checked ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY_CONTAINER) : WhiteRoundedUi.card();
                    RoundedRect.fill(graphics, left, top - 1, getWidth() - 2, getHeight() + 2, 5.0F, fade(rowBg, alpha));
                    if (radio) WhiteRoundedUi.drawRadio(graphics, left + 7.0F, top + 6.0F, 4.0F, checked, isHighlighted(), active, alpha);
                    else WhiteRoundedUi.drawSwitch(graphics, left + 1, top + 2, 16, 9, checked, isHighlighted(), active, alpha);
                    return;
                }

                var theme = DefaultUiTheme.DARK;
                int color = fade(!active ? theme.edge() : checked || isHighlighted() ? theme.accent() : theme.muted(), alpha);
                graphics.fill(left, top - 1, getRight() - 2, getBottom() + 1, fade(isHighlighted() ? theme.selected() : checked ? 0xFF404040 : theme.cell(), alpha));
                if (radio) {
                    graphics.outline(left + 3, top + 2, 8, 8, color);
                    if (checked) graphics.fill(left + 5, top + 4, left + 9, top + 8, color);
                } else {
                    graphics.fill(left + 1, top + 3, left + 13, top + 10, fade(checked ? theme.selected() : theme.surface(), alpha));
                    int thumb = left + (checked ? 8 : 2);
                    graphics.fill(thumb, top + 4, thumb + 4, top + 9, color);
                }
            }
        };
    }

    static AnimationSlider slider(Component caption, double step, double min, double max, DoubleConsumer changed) {
        return new AnimationSlider(0, 0, caption, min, step, min, max, changed) {
            private Component previous;
            private int previousWidth, valueWidth;
            private String number, title;

            @Override public void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
                Font font = Minecraft.getInstance().font;
                if (previous != getMessage() || previousWidth != width) {
                    previous = getMessage(); previousWidth = width;
                    number = getValueString(); valueWidth = font.width(number);
                    int available = Math.max(1, width - valueWidth - 12);
                    String name = caption.getString().stripTrailing();
                    if (name.endsWith(":") || name.endsWith("：")) name = name.substring(0, name.length() - 1);
                    title = font.width(name) <= available ? name : font.plainSubstrByWidth(name, Math.max(0, available - font.width("…"))) + "…";
                }

                int left = getX(), top = getY(), track = top + height - 3;
                if (isWhiteRounded()) {
                    int titleColor = active ? WhiteRoundedUi.color(WhiteRoundedUi.INK) : WhiteRoundedUi.color(WhiteRoundedUi.INK_DISABLED);
                    int valueColor = active ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : WhiteRoundedUi.color(WhiteRoundedUi.INK_DISABLED);
                    graphics.text(font, title, left + 3, top, fade(titleColor, alpha), false);
                    graphics.text(font, number, getRight() - 3 - valueWidth, top, fade(valueColor, alpha), false);
                    WhiteRoundedUi.drawSlider(graphics, left + 4, getRight() - 4, track + 1, value, isHighlighted(), active, alpha);
                    return;
                }

                var theme = DefaultUiTheme.DARK;
                int thumb = left + 4 + (int)Math.round(value * (width - 8));
                graphics.text(font, title, left + 3, top, fade(active ? theme.ink() : theme.muted(), alpha), false);
                graphics.text(font, number, getRight() - 3 - valueWidth, top, fade(active ? theme.accent() : theme.muted(), alpha), false);
                graphics.fill(left + 4, track, getRight() - 3, track + 2, fade(theme.edge(), alpha));
                graphics.fill(left + 4, track, thumb, track + 2, fade(active ? theme.accent() : theme.muted(), alpha));
                graphics.fill(thumb - 2, track - 1, thumb + 2, track + 3, fade(isHighlighted() ? theme.ink() : theme.muted(), alpha));
            }
        };
    }
}
