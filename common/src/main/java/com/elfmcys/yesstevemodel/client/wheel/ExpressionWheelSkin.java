package com.elfmcys.yesstevemodel.client.wheel;

import com.elfmcys.yesstevemodel.client.gui.button.AnimationSlider;
import com.elfmcys.yesstevemodel.client.gui.button.ConfigCheckBox;
import com.elfmcys.yesstevemodel.gpu.Pie;
import com.elfmcys.yesstevemodel.gui.DefaultUiTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

import static com.elfmcys.yesstevemodel.client.wheel.ClassicActionConfigPanel.fade;

final class ExpressionWheelSkin {
    static final int SURFACE = DefaultUiTheme.DARK.surface(), CELL = DefaultUiTheme.DARK.cell(), EDGE = DefaultUiTheme.DARK.edge();
    static final int ACCENT = DefaultUiTheme.DARK.accent(), INK = DefaultUiTheme.DARK.ink(), MUTED = DefaultUiTheme.DARK.muted(), SELECTED = DefaultUiTheme.DARK.selected();

    private ExpressionWheelSkin() {}

    static void outerPlate(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom, int color) {
        graphics.fill(left + 2, top, right - 2, top + 1, color);
        graphics.fill(left, top + 1, right, bottom - 1, color);
        graphics.fill(left + 2, bottom - 1, right - 2, bottom, color);
    }

    static void hub(GuiGraphicsExtractor graphics, WheelLayout layout, Component label, double heading, boolean pointing, boolean focused, float opacity) {
        float hub = layout.hubRadius();
        int surface = focused ? SELECTED : SURFACE;
        Pie.draw(graphics, layout.x(), layout.y(), 0, hub, 0, Pie.tau, fade(surface, opacity));
        Pie.draw(graphics, layout.x(), layout.y(), hub - 1.5f, hub, 0, Pie.tau, fade(focused ? ACCENT : EDGE, opacity));
        if (pointing) Pie.draw(graphics, layout.x(), layout.y(), hub - 2.5f, hub, (float)heading - .31f, (float)heading + .31f, fade(ACCENT, opacity));
        var font = Minecraft.getInstance().font;
        float scale = Math.min(1, hub * 1.65f / Math.max(1, font.width(label)));
        graphics.pose().pushMatrix();
        graphics.pose().translate(layout.x(), layout.y()).scale(scale);
        graphics.centeredText(font, label, 0, -font.lineHeight / 2, fade(INK, opacity));
        graphics.pose().popMatrix();
    }

    static void sector(GuiGraphicsExtractor graphics, WheelLayout layout, float radius, float start, float end,
                       boolean enabled, boolean active, boolean gear, boolean gearSelected, float opacity) {
        int fill = active ? SELECTED : enabled ? 0xFF202020 : 0xB0181818;
        Pie.draw(graphics, layout.x(), layout.y(), layout.hubRadius() + 1, radius, start, end, fade(fill, opacity));
        Pie.draw(graphics, layout.x(), layout.y(), radius - (active ? 3 : 1.5f), radius, start, end,
                fade(active ? ACCENT : enabled ? EDGE : 0x805C5C5C, opacity), .45f);
        if (gear) Pie.draw(graphics, layout.x(), layout.y(), layout.hubRadius() + 1, radius * .50f, start, end,
                fade(gearSelected ? 0xFF686868 : 0xFF393939, opacity));
    }

    static void faders(GuiGraphicsExtractor graphics, int centerX, int centerY, int color) {
        graphics.fill(centerX - 5, centerY - 3, centerX + 5, centerY - 2, color);
        graphics.fill(centerX - 2, centerY - 4, centerX, centerY - 1, color);
        graphics.fill(centerX - 5, centerY + 2, centerX + 5, centerY + 3, color);
        graphics.fill(centerX + 1, centerY + 1, centerX + 3, centerY + 4, color);
    }

    static void slotIcon(GuiGraphicsExtractor graphics, int centerX, int centerY, WheelCatalog.Entry entry, boolean preset, int slot, float opacity) {
        int ink = fade(ACCENT, opacity);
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
        } else {
            graphics.fill(centerX - 7, centerY - 6, centerX + 7, centerY + 6, fade(0xFF404040, opacity));
            graphics.centeredText(Minecraft.getInstance().font, KEYS[slot], centerX, centerY - 4, ink);
        }
    }

    private static final String[] KEYS = {"1", "2", "3", "4", "5", "6", "7", "8"};

    static Button button(int left, int top, int width, Component label, Runnable action, boolean primary) {
        return new Button(left, top, width, 16, label, ignored -> action.run(), java.util.function.Supplier::get) {
            @Override public void extractContents(GuiGraphicsExtractor graphics) {
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        float partial = graphics.partialTicks();
                boolean selected = active && isHighlighted();
                graphics.fill(getX(), getY(), getRight(), getBottom(), fade(selected || primary && active ? ACCENT : active ? EDGE : CELL, alpha));
                graphics.fill(getX() + 1, getY() + 1, getRight() - 1, getBottom() - 1, fade(primary && active ? (selected ? ACCENT : INK) : selected ? SELECTED : CELL, alpha));
                extractScrollingStringOverContents(graphics.textRendererForWidget(this, GuiGraphicsExtractor.HoveredTextEffects.NONE), getMessage().copy().withColor(!active ? MUTED : primary ? SURFACE : INK), 2);
            }
        };
    }

    static ConfigCheckBox choice(Component label, Consumer<Boolean> action, boolean radio) {
        return new ConfigCheckBox(0, 0, label, action) {
            @Override protected int disabledTextColor() { return MUTED & 0xFFFFFF; }
            @Override protected void drawIndicator(GuiGraphicsExtractor graphics, boolean checked, int tint) {
                int left = getX(), top = getY();
                int color = fade(!active ? EDGE : checked || isHighlighted() ? ACCENT : MUTED, alpha);
                graphics.fill(left, top - 1, getRight() - 2, getBottom() + 1, fade(isHighlighted() ? SELECTED : checked ? 0xFF404040 : CELL, alpha));
                if (radio) {
                    graphics.outline(left + 3, top + 2, 8, 8, color);
                    if (checked) graphics.fill(left + 5, top + 4, left + 9, top + 8, color);
                } else {
                    graphics.fill(left + 1, top + 3, left + 13, top + 10, fade(checked ? SELECTED : SURFACE, alpha));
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
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        float partial = graphics.partialTicks();
                var font = Minecraft.getInstance().font;
                if (previous != getMessage() || previousWidth != width) {
                    previous = getMessage(); previousWidth = width;
                    number = getValueString(); valueWidth = font.width(number);
                    int available = Math.max(1, width - valueWidth - 12);
                    String name = caption.getString().stripTrailing();
                    if (name.endsWith(":") || name.endsWith("：")) name = name.substring(0, name.length() - 1);
                    title = font.width(name) <= available ? name : font.plainSubstrByWidth(name, Math.max(0, available - font.width("…"))) + "…";
                }
                int left = getX(), top = getY(), track = top + height - 3;
                int thumb = left + 4 + (int)Math.round(value * (width - 8));
                graphics.text(font, title, left + 3, top, fade(active ? INK : MUTED, alpha), false);
                graphics.text(font, number, getRight() - 3 - valueWidth, top, fade(active ? ACCENT : MUTED, alpha), false);
                graphics.fill(left + 4, track, getRight() - 3, track + 2, fade(EDGE, alpha));
                graphics.fill(left + 4, track, thumb, track + 2, fade(active ? ACCENT : MUTED, alpha));
                graphics.fill(thumb - 2, track - 1, thumb + 2, track + 3, fade(isHighlighted() ? INK : MUTED, alpha));
            }
        };
    }
}
