package com.elfmcys.yesstevemodel.client.wheel;

import com.elfmcys.yesstevemodel.gui.UiIcon;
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
        return DefaultUiTheme.configured().surface();
    }

    static int cell() {
        return DefaultUiTheme.configured().cell();
    }

    static int edge() {
        return DefaultUiTheme.palette().edge();
    }

    static int accent() {
        return DefaultUiTheme.palette().accent();
    }

    static int ink() {
        return DefaultUiTheme.palette().ink();
    }

    static int muted() {
        return DefaultUiTheme.configured().muted();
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

    static void hub(GuiGraphicsExtractor graphics, WheelLayout layout, DefaultUiTheme theme, Component label,
                    double heading, boolean pointing, boolean focused, float opacity) {
        float hub = layout.hubRadius();
        boolean whiteRounded = theme.isRounded();
        int fill = focused ? theme.selected() : theme.surface();
        int rim = focused ? theme.accent() : theme.edge();
        if (whiteRounded) Pie.draw(graphics, layout.x(), layout.y() + 1.5f, 0, hub + 2, 0, Pie.tau, fade(0x28000000, opacity), 2.5f);
        Pie.draw(graphics, layout.x(), layout.y(), 0, hub, 0, Pie.tau, fade(fill, opacity));
        Pie.draw(graphics, layout.x(), layout.y(), hub - 1.5f, hub, 0, Pie.tau, fade(rim, opacity));
        if (pointing) Pie.draw(graphics, layout.x(), layout.y(), hub - 3, hub, (float)heading - .31f, (float)heading + .31f, fade(theme.accent(), opacity));
        var font = Minecraft.getInstance().font;
        float scale = Math.min(1, hub * 1.65f / Math.max(1, font.width(label)));
        graphics.pose().pushMatrix();
        graphics.pose().translate(layout.x(), layout.y()).scale(scale);
        int textColor = whiteRounded && focused ? WhiteRoundedUi.MODERN_ON_PRIMARY_CONTAINER : theme.ink();
        graphics.text(font, label, -font.width(label) / 2, -9 / 2, fade(textColor, opacity), !whiteRounded);
        graphics.pose().popMatrix();
    }

    static void sector(GuiGraphicsExtractor graphics, WheelLayout layout, DefaultUiTheme theme, float radius, float start, float end,
                       boolean enabled, boolean active, boolean gear, boolean gearSelected, float opacity) {
        int fill = active ? theme.selected() : enabled ? theme.cell() : theme.toolbar();
        int rim = active ? theme.accent() : enabled ? theme.edge() : theme.softEdge();
        float innerRadius = layout.hubRadius() + 1;
        if (gear) {
            float gearRadius = radius * .50f;
            int gearFill = gearSelected ? (theme.primary() & 0xFFFFFF) | (theme.control() & 0xFF000000) : theme.control();
            Pie.draw(graphics, layout.x(), layout.y(), innerRadius, gearRadius, start, end, fade(gearFill, opacity));
            innerRadius = gearRadius;
        }
        Pie.draw(graphics, layout.x(), layout.y(), innerRadius, radius, start, end, fade(fill, opacity));
        float rimWidth = active ? 3 : theme.isRounded() ? 1.3f : 1.5f;
        Pie.draw(graphics, layout.x(), layout.y(), radius - rimWidth, radius, start, end, fade(rim, opacity), .45f);
    }

    static void faders(GuiGraphicsExtractor graphics, int centerX, int centerY, int color) {
        UiIcon.SLIDERS.draw(graphics, centerX - 6, centerY - 6, 12, color);
    }

    static void slotIcon(GuiGraphicsExtractor graphics, int centerX, int centerY, WheelCatalog.Entry entry, boolean preset, int slot, float opacity) {
        int ink = fade(accent(), opacity);
        if (preset || entry != null && entry.configOnly()) { faders(graphics, centerX, centerY, ink); return; }
        if (entry != null && entry.key().startsWith("#")) {
            UiIcon icon = entry.key().equals("#return") ? UiIcon.BACK : UiIcon.FOLDER;
            icon.draw(graphics, centerX - 6, centerY - 6, 12, ink);
        } else if (entry == null) {
            UiIcon.PLAY.draw(graphics, centerX - 5, centerY - 5, 10, ink);
        } else {
            var font = Minecraft.getInstance().font;
            graphics.text(font, KEYS[slot], centerX - font.width(KEYS[slot]) / 2, centerY - 4, ink, !isWhiteRounded());
        }
    }

    static Button button(int left, int top, int width, Component label, Runnable action, boolean primary) {
        return button(left, top, width, label, action, primary, null);
    }

    static Button button(int left, int top, int width, Component label, Runnable action, boolean primary, UiIcon icon) {
        return new Button(left, top, width, 16, label, ignored -> action.run(), Supplier::get) {
            @Override public void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
                if (isWhiteRounded()) {
                    WhiteRoundedUi.drawPillButton(graphics, Minecraft.getInstance().font, getX(), getY(), getWidth(), getHeight(), icon == null ? getMessage() : Component.empty(),
                            primary, active, isHoveredOrFocused(), isFocused(), alpha);
                    if (icon != null) drawIcon(graphics, WhiteRoundedUi.color(active ? WhiteRoundedUi.PRIMARY : WhiteRoundedUi.INK_DISABLED));
                    return;
                }

                boolean selected = active && isHoveredOrFocused();
                var theme = DefaultUiTheme.configured();
                graphics.fill(getX(), getY(), getRight(), getBottom(),
                        fade(primary && active ? (selected ? theme.accent() : theme.ink()) : selected ? theme.selected() : theme.cell(), alpha));
                graphics.outline(getX(), getY(), getWidth(), getHeight(), fade(selected || primary && active ? theme.accent() : active ? theme.edge() : theme.cell(), alpha));
                if (icon != null) {
                    drawIcon(graphics, active ? theme.ink() : theme.muted());
                    return;
                }
                extractScrollingStringOverContents(graphics.textRendererForWidget(this, HoveredTextEffects.NONE),
                        getMessage().copy().withColor(!active ? theme.muted() : primary ? theme.surface() : theme.ink()), 2);
            }

            private void drawIcon(GuiGraphicsExtractor graphics, int color) {
                icon.draw(graphics, getX() + (getWidth() - 12) / 2, getY() + 2, 12, fade(color, alpha));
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
                    int rowBg = isHoveredOrFocused() ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER)
                            : checked ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY_CONTAINER) : WhiteRoundedUi.card();
                    RoundedRect.fill(graphics, left, top - 1, getWidth() - 2, getHeight() + 2, 5.0F, fade(rowBg, alpha));
                    if (radio) WhiteRoundedUi.drawRadio(graphics, left + 7.0F, top + 6.0F, 4.0F, checked, isHoveredOrFocused(), active, alpha);
                    else WhiteRoundedUi.drawSwitch(graphics, left + 1, top + 2, 16, 9, checked, isHoveredOrFocused(), active, alpha);
                    return;
                }

                var theme = DefaultUiTheme.configured();
                int color = fade(!active ? theme.edge() : checked || isHoveredOrFocused() ? theme.accent() : theme.muted(), alpha);
                graphics.fill(left, top - 1, getRight() - 2, getBottom() + 1, fade(isHoveredOrFocused() ? theme.selected() : checked ? theme.control() : theme.cell(), alpha));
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

            @Override public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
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
                    WhiteRoundedUi.drawSlider(graphics, left + 4, getRight() - 4, track + 1, value, isHoveredOrFocused(), active, alpha);
                    return;
                }

                var theme = DefaultUiTheme.DARK;
                int thumb = left + 4 + (int)Math.round(value * (width - 8));
                graphics.text(font, title, left + 3, top, fade(active ? theme.ink() : theme.muted(), alpha), false);
                graphics.text(font, number, getRight() - 3 - valueWidth, top, fade(active ? theme.accent() : theme.muted(), alpha), false);
                graphics.fill(left + 4, track, getRight() - 3, track + 2, fade(theme.edge(), alpha));
                graphics.fill(left + 4, track, thumb, track + 2, fade(active ? theme.accent() : theme.muted(), alpha));
                graphics.fill(thumb - 2, track - 1, thumb + 2, track + 3, fade(isHoveredOrFocused() ? theme.ink() : theme.muted(), alpha));
            }
        };
    }
}
