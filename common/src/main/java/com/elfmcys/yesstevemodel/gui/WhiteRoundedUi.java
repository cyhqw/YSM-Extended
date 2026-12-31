package com.elfmcys.yesstevemodel.gui;

import com.elfmcys.yesstevemodel.client.gui.layout.UiMotion;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.gpu.Pie;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

public final class WhiteRoundedUi {
    public static final int SURFACE = 0xFFF8F9FA;
    public static final int SURFACE_CARD = 0xFFFFFFFF;
    public static final int SURFACE_CONTAINER = 0xFFF1F3F4;
    public static final int SURFACE_CONTAINER_HIGH = 0xFFE8EAED;
    public static final int SURFACE_HOVER = 0xFFE8F0FE;
    public static final int OUTLINE = 0xFFDADCE0;
    public static final int OUTLINE_VARIANT = 0xFFE8EAED;
    public static final int OUTLINE_STRONG = 0xFF747775;
    public static final int INK = 0xFF202124;
    public static final int INK_SECONDARY = 0xFF5F6368;
    public static final int INK_DISABLED = 0xFF9AA0A6;
    public static final int PRIMARY = 0xFF1A73E8;
    public static final int PRIMARY_HOVER = 0xFF1765CC;
    public static final int PRIMARY_CONTAINER = 0xFFD2E3FC;
    public static final int ON_PRIMARY = 0xFFFFFFFF;
    public static final int ON_PRIMARY_CONTAINER = 0xFF174EA6;
    public static final int ACCENT_BLUE = 0xFF4285F4;
    public static final int ACCENT_RED = 0xFFEA4335;
    public static final int ACCENT_YELLOW = 0xFFFBBC04;
    public static final int ACCENT_GREEN = 0xFF34A853;
    public static final int DANGER = 0xFFD93025;
    public static final int DANGER_HOVER = 0xFFC5221F;
    public static final int DANGER_CONTAINER = 0xFFFCE8E6;
    public static final int SUCCESS = 0xFF1E8E3E;
    public static final int WARNING = 0xFFF9AB00;
    public static final int WARNING_DARK = 0xFFE37400;

    public static final int MODERN_SURFACE = 0xCC0F172A;
    public static final int MODERN_SURFACE_CARD = 0xB31E293B;
    public static final int MODERN_SURFACE_CONTAINER = 0x99233448;
    public static final int MODERN_SURFACE_CONTAINER_HIGH = 0xCC334155;
    public static final int MODERN_SURFACE_HOVER = 0xCC334155;
    public static final int MODERN_OUTLINE = 0x4D94A3B8;
    public static final int MODERN_OUTLINE_VARIANT = 0x66334155;
    public static final int MODERN_OUTLINE_STRONG = 0x99CBD5E1;
    public static final int MODERN_INK = 0xFFF8FAFC;
    public static final int MODERN_INK_SECONDARY = 0xFFCBD5E1;
    public static final int MODERN_INK_DISABLED = 0xFF64748B;
    public static final int MODERN_PRIMARY = 0xFF3B82F6;
    public static final int MODERN_PRIMARY_HOVER = 0xFF60A5FA;
    public static final int MODERN_PRIMARY_CONTAINER = 0x803B82F6;
    public static final int MODERN_ON_PRIMARY = 0xFFFFFFFF;
    public static final int MODERN_ON_PRIMARY_CONTAINER = 0xFFDBEAFE;
    public static final int MODERN_ACCENT_BLUE = 0xFF38BDF8;
    public static final int MODERN_ACCENT_RED = 0xFFF87171;
    public static final int MODERN_ACCENT_YELLOW = 0xFFFBBF24;
    public static final int MODERN_ACCENT_GREEN = 0xFF34D399;
    public static final int MODERN_DANGER = 0xFFF87171;
    public static final int MODERN_DANGER_HOVER = 0xFFFCA5A5;
    public static final int MODERN_DANGER_CONTAINER = 0x33F87171;
    public static final int MODERN_SUCCESS = 0xFF34D399;
    public static final int MODERN_WARNING = 0xFFFBBF24;
    public static final int MODERN_WARNING_DARK = 0xFFF59E0B;
    public static final int MODERN_HOVER_HALO = 0x283B82F6;
    public static final int MODERN_RADIO_HALO = 0x243B82F6;
    public static final int MODERN_BACKDROP = 0x80101828;
    private static final int TEXT_INSET = 6;

    private WhiteRoundedUi() {
    }

    public static boolean active() {
        return GeneralConfig.isRoundedUi();
    }

    public static int card() {
        return MODERN_SURFACE_CARD;
    }

    /** Maps legacy widget colors to the rounded palette. */
    public static int color(int color) {
        return active() ? roundedColor(color) : color;
    }

    private static int roundedColor(int color) {
        return switch (color) {
            case SURFACE -> MODERN_SURFACE;
            case SURFACE_CONTAINER -> MODERN_SURFACE_CONTAINER;
            case OUTLINE_VARIANT -> MODERN_OUTLINE_VARIANT; // Shared with SURFACE_CONTAINER_HIGH.
            case SURFACE_HOVER -> MODERN_SURFACE_HOVER;
            case OUTLINE -> MODERN_OUTLINE;
            case OUTLINE_STRONG -> MODERN_OUTLINE_STRONG;
            case INK -> MODERN_INK;
            case INK_SECONDARY -> MODERN_INK_SECONDARY;
            case INK_DISABLED -> MODERN_INK_DISABLED;
            case PRIMARY -> MODERN_PRIMARY;
            case PRIMARY_HOVER -> MODERN_PRIMARY_HOVER;
            case PRIMARY_CONTAINER -> MODERN_PRIMARY_CONTAINER;
            case ON_PRIMARY_CONTAINER -> MODERN_ON_PRIMARY_CONTAINER;
            case ACCENT_BLUE -> MODERN_ACCENT_BLUE;
            case ACCENT_RED -> MODERN_ACCENT_RED;
            case ACCENT_YELLOW -> MODERN_ACCENT_YELLOW;
            case ACCENT_GREEN -> MODERN_ACCENT_GREEN;
            case DANGER -> MODERN_DANGER;
            case DANGER_HOVER -> MODERN_DANGER_HOVER;
            case DANGER_CONTAINER -> MODERN_DANGER_CONTAINER;
            case SUCCESS -> MODERN_SUCCESS;
            case WARNING -> MODERN_WARNING;
            case WARNING_DARK -> MODERN_WARNING_DARK;
            case 0xF5FFFFFF -> 0xCC1E293B;
            case 0xF2FFFFFF -> 0xCC1E293B;
            case 0xCCF1F3F4 -> 0x66233448;
            case 0x99DADCE0 -> 0x4D64748B;
            case 0x80F1F3F4 -> 0x801E293B;
            case 0x55202124 -> MODERN_BACKDROP;
            case 0x00F1F3F4 -> 0x000F172A;
            case 0x00D93025 -> 0x00F87171;
            case 0x005F6368 -> 0x00CBD5E1;
            case 0x551A73E8 -> 0x4D3B82F6;
            case 0x334285F4 -> 0x333B82F6;
            case 0x445F6368 -> 0x4D94A3B8;
            default -> color;
        };
    }

    public static int frosted(int rgbColor) {
        double raw = GeneralConfig.PANEL_TRANSPARENCY == null ? 0.0 : GeneralConfig.PANEL_TRANSPARENCY.get();
        double transparency = Math.clamp(raw, 0.0, GeneralConfig.MAX_PANEL_TRANSPARENCY) / 100.0;
        int base = color(rgbColor == SURFACE_CARD ? MODERN_SURFACE_CARD : rgbColor);
        int alpha = (int)Math.round((base >>> 24) * (1.0 - transparency * 0.5));
        return Math.clamp(alpha, 0, 255) << 24 | base & 0xFFFFFF;
    }

    public static int withAlpha(int color, float opacity) {
        int alpha = Math.clamp(Math.round((color >>> 24) * opacity), 0, 255);
        return alpha << 24 | color & 0xFFFFFF;
    }

    public static void drawButtonHighlight(GuiGraphicsExtractor g, AbstractWidget button, float opacity) {
        if (!button.active || opacity <= 0) return;
        if (active()) {
            RoundedRect.pill(g, button.getX(), button.getY(), button.getWidth(), button.getHeight(),
                    withAlpha(MODERN_PRIMARY, 0.26F * opacity));
        } else {
            g.fill(button.getX(), button.getY(), button.getRight(), button.getBottom(), withAlpha(0x33FFFFFF, opacity));
        }
    }

    public static final class SelectionBar {
        private static final float THICKNESS = 2.5F;
        private final UiMotion hover = new UiMotion(0);

        public void drawVertical(GuiGraphicsExtractor g, int x, int y, int height, boolean selected, boolean highlighted) {
            draw(g, x + 2, y + 4, THICKNESS, height - 8, selected, highlighted);
        }

        public void drawHorizontal(GuiGraphicsExtractor g, int x, int bottom, int width, boolean selected, boolean highlighted) {
            draw(g, x, bottom - THICKNESS - 1, width, THICKNESS, selected, highlighted);
        }

        private void draw(GuiGraphicsExtractor g, float x, float y, float width, float height, boolean selected, boolean highlighted) {
            long now = Util.getMillis();
            hover.to(highlighted && !selected ? 1 : 0, 120, now);
            float opacity = selected ? 1.0F : 0.38F * (float) hover.value(now);
            if (opacity > 0) {
                RoundedRect.pill(g, x, y, width, height, withAlpha(MODERN_PRIMARY, opacity));
            }
        }
    }

    public static void drawPanel(GuiGraphicsExtractor g, int x, int y, int w, int h, int surface, float opacity) {
        drawCard(g, x, y, w, h, 10.0F, 3, surface, MODERN_OUTLINE, opacity);
    }

    public static void drawStage(GuiGraphicsExtractor g, int x, int y, int w, int h, int surface, double directoryProgress) {
        // The preview becomes a full directory panel when entering model disable mode.
        int fill = withAlpha(surface, (float) (0.72 + 0.28 * directoryProgress));
        int border = withAlpha(MODERN_OUTLINE, (float) (0.55 + 0.45 * directoryProgress));
        drawCard(g, x, y, w, h, 10.0F, 2, fill, border);
    }

    public static void drawCard(GuiGraphicsExtractor g, int x, int y, int w, int h, float radius, int elevation, int fill, int border) {
        drawCard(g, x, y, w, h, radius, elevation, fill, border, 1.0F);
    }

    public static void drawCard(GuiGraphicsExtractor g, int x, int y, int w, int h, float radius, int elevation, int fill, int border, float opacity) {
        if (active()) {
            fill = fill == SURFACE_CARD ? MODERN_SURFACE_CARD : roundedColor(fill);
            border = border == SURFACE_CARD ? MODERN_SURFACE_CARD : roundedColor(border);
        }

        if (elevation > 0) {
            RoundedRect.shadow(g, x, y, w, h, radius, elevation, opacity);
        }

        RoundedRect.fill(g, x, y, w, h, radius, withAlpha(fill, opacity));
        if (border >>> 24 > 0) {
            RoundedRect.outline(g, x, y, w, h, radius, 1.0F, withAlpha(border, opacity));
        }
    }

    public static void drawPillButton(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, Component label, boolean primary, boolean active, boolean highlighted, boolean focused, float alpha) {
        drawPillButton(g, font, x, y, w, h, label, primary, active, highlighted, focused, alpha, 0);
    }

    public static void drawPillButton(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, Component label,
                                      boolean primary, boolean active, boolean highlighted, boolean focused, float alpha, int idleFill) {
        int border = 0;
        int fill;
        int ink;
        if (idleFill != 0 && !primary && (!active || !highlighted)) {
            fill = withAlpha(idleFill, alpha);
            ink = withAlpha(active ? MODERN_INK : MODERN_INK_DISABLED, alpha);
        } else if (!active) {
            fill = withAlpha(color(SURFACE_CONTAINER), alpha);
            border = withAlpha(color(OUTLINE_VARIANT), alpha);
            ink = withAlpha(color(INK_DISABLED), alpha);
        } else if (primary) {
            fill = withAlpha(color(highlighted ? PRIMARY_HOVER : PRIMARY), alpha);
            ink = withAlpha(ON_PRIMARY, alpha);
        } else {
            fill = withAlpha(highlighted ? color(SURFACE_HOVER) : card(), alpha);
            border = withAlpha(color(highlighted ? PRIMARY : OUTLINE), alpha);
            ink = withAlpha(color(highlighted ? ON_PRIMARY_CONTAINER : PRIMARY), alpha);
        }

        if (active && primary && highlighted) {
            RoundedRect.shadow(g, x, y, w, h, h * 0.5F, 1, alpha);
        }

        RoundedRect.pill(g, x, y, w, h, fill);
        if (border >>> 24 > 0) {
            RoundedRect.pillOutline(g, x, y, w, h, 1.0F, border);
        }

        if (active && focused && Minecraft.getInstance().getLastInputType().isKeyboard()) {
            RoundedRect.pillOutline(g, x - 1, y - 1, w + 2, h + 2, 1.2F, withAlpha(color(PRIMARY), alpha));
        }

        String text = fitText(font, label.getString(), Math.max(1, w - 10));
        g.text(font, text, x + (w - font.width(text)) / 2, y + (h - 9) / 2 + 1, ink, false);
    }

    public static void drawSwitch(GuiGraphicsExtractor g, int left, int top, int width, int height, boolean on, boolean highlighted, boolean active, float alpha) {
        float r = height * 0.5F;
        int track = on ? (active ? color(PRIMARY) : color(PRIMARY_CONTAINER)) : color(SURFACE_CONTAINER_HIGH);
        int border = on ? (highlighted ? color(PRIMARY_HOVER) : 0) : (highlighted ? color(PRIMARY) : color(OUTLINE_STRONG));
        RoundedRect.fill(g, left, top, width, height, r, withAlpha(track, alpha));
        if (border != 0) {
            RoundedRect.outline(g, left, top, width, height, r, 1.0F, withAlpha(border, alpha));
        }

        float thumbR = on ? height * 0.36F : height * 0.28F;
        float cx = on ? left + width - r : left + r;
        float cy = top + r;
        if (highlighted && active) {
            disc(g, cx, cy, r + 2.0F, withAlpha(MODERN_HOVER_HALO, alpha));
        }

        int thumbColor = on ? ON_PRIMARY : (active ? color(INK_SECONDARY) : color(INK_DISABLED));
        disc(g, cx, cy, thumbR, withAlpha(thumbColor, alpha));
    }

    public static void drawRadio(GuiGraphicsExtractor g, float cx, float cy, float radius, boolean selected, boolean highlighted, boolean active, float alpha) {
        int ringColor = !active ? color(INK_DISABLED) : (!selected && !highlighted ? color(INK_SECONDARY) : color(PRIMARY));
        if (highlighted && active) {
            disc(g, cx, cy, radius + 2.5F, withAlpha(MODERN_RADIO_HALO, alpha));
        }

        Pie.draw(g, cx, cy, radius - 1.3F, radius, 0.0F, (float) (Math.PI * 2), withAlpha(ringColor, alpha));
        if (selected) {
            disc(g, cx, cy, radius * 0.52F, withAlpha(ringColor, alpha));
        }
    }

    public static void drawCheckboxMark(GuiGraphicsExtractor g, int x, int y, int size, boolean checked, boolean highlighted, boolean active, float alpha) {
        if (checked) {
            RoundedRect.fill(g, x, y, size, size, 2.5F, withAlpha(color(active ? PRIMARY : INK_DISABLED), alpha));
            UiIcon.CHECK.draw(g, x, y, size, withAlpha(ON_PRIMARY, alpha));
        } else {
            RoundedRect.fill(g, x, y, size, size, 2.5F, withAlpha(card(), alpha));
            RoundedRect.outline(g, x, y, size, size, 2.5F, 1.1F, withAlpha(color(highlighted ? PRIMARY : OUTLINE_STRONG), alpha));
        }
    }

    public static void drawSlider(GuiGraphicsExtractor g, int left, int right, int middle, double fraction, boolean highlighted, boolean active, float alpha) {
        int trackW = Math.max(1, right - left);
        int thumbX = left + (int)Math.round(Math.clamp(fraction, 0.0, 1.0) * trackW);
        RoundedRect.fill(g, left, middle - 1.5F, trackW, 3.0F, 1.5F, withAlpha(color(PRIMARY_CONTAINER), alpha));
        if (thumbX > left) {
            RoundedRect.fill(g, left, middle - 1.5F, thumbX - left, 3.0F, 1.5F, withAlpha(color(active ? PRIMARY : INK_DISABLED), alpha));
        }

        if (highlighted && active) {
            disc(g, thumbX, middle, 7.0F, withAlpha(MODERN_HOVER_HALO, alpha));
        }

        disc(g, thumbX, middle, highlighted ? 4.8F : 4.2F, withAlpha(color(active ? PRIMARY : INK_DISABLED), alpha));
        disc(g, thumbX, middle, 1.8F, withAlpha(ON_PRIMARY, alpha));
    }

    public static void drawIndeterminateBar(GuiGraphicsExtractor g, int x, int y, int width, int height, long elapsedMillis, float opacity) {
        float r = height * 0.5F;
        RoundedRect.fill(g, x, y, width, height, r, withAlpha(color(PRIMARY_CONTAINER), opacity));
        int pulseW = Math.max(12, width / 3);
        long cycle = elapsedMillis % 1400L;
        int end = (int)(cycle * (width + pulseW) / 1400L);
        int barL = x + Math.max(0, end - pulseW);
        int barR = x + Math.min(width, end);
        if (barR > barL) {
            int phase = (int)(elapsedMillis / 1400L % 4L);
            int accent = switch (phase) {
                case 0 -> ACCENT_BLUE;
                case 1 -> ACCENT_RED;
                case 2 -> ACCENT_YELLOW;
                default -> ACCENT_GREEN;
            };
            RoundedRect.fill(g, barL, y, barR - barL, height, r, withAlpha(color(accent), opacity));
        }
    }

    public static Button createActionButton(int x, int y, int w, int h, Component label, Runnable onPress, boolean primary) {
        if (!active()) {
            return Button.builder(label, b -> onPress.run()).bounds(x, y, w, h).build();
        }

        return new Button(x, y, w, h, label, b -> onPress.run(), Supplier::get) {
            @Override
            protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
                drawPillButton(g, Minecraft.getInstance().font, getX(), getY(), getWidth(), getHeight(), getMessage(), primary, active, isHoveredOrFocused(), isFocused(), alpha);
            }
        };
    }

    public static AbstractWidget createCheckbox(Font font, int x, int y, int maxWidth, Component label, boolean initial, boolean floatingPill, Consumer<Boolean> onChange) {
        if (!active()) {
            int width = font.width(label) + 21;
            if (maxWidth > 0) width = Math.min(width, maxWidth);
            return new IconCheckbox(x, y, width, 17, font, label, initial, false, onChange);
        }

        int textW = font.width(label);
        // The label starts after the mark (2 + 11 + 5). Longer labels are fitted when drawn.
        int width = textW + (floatingPill ? 27 : 22);
        if (maxWidth > 0) {
            width = Math.min(width, maxWidth);
        }

        return new IconCheckbox(x, y, width, 18, font, label, initial, floatingPill, onChange);
    }

    public static boolean isChecked(AbstractWidget widget) {
        if (widget instanceof Checkbox checkbox) {
            return checkbox.selected();
        }
        return widget instanceof IconCheckbox rounded && rounded.selected();
    }

    /** Implemented by text inputs that inset their text without moving the widget's own bounds. */
    public interface TextInset {
        int textInsetLeft();
        int textInsetTop();
    }

    /** Base for rounded text fields; EditBox recomputes its text origin through the inset mixin. */
    public abstract static class RoundedEditBox extends EditBox implements TextInset {
        protected RoundedEditBox(Font font, int x, int y, int width, int height, Component title) {
            super(font, x, y, width, height, title);
        }

        @Override
        public int textInsetLeft() {
            return TEXT_INSET;
        }

        @Override
        public int textInsetTop() {
            return Math.max(0, (getHeight() - 9) / 2);
        }

        @Override
        public int getInnerWidth() {
            return Math.max(1, getWidth() - textInsetLeft() * 2);
        }
    }

    public static void drawSearchHint(GuiGraphicsExtractor g, Font font, EditBox box, Component label, int tint) {
        int x = box.getX() + (active() ? 5 : 4);
        int middle = box.getY() + box.getHeight() / 2;
        UiIcon.SEARCH.draw(g, x, middle - 5, 10, tint);
        String hint = fitText(font, label.getString(), Math.max(1, box.getRight() - x - 16));
        g.text(font, hint, x + 12, middle - 4, tint, !active());
    }

    public static EditBox createSearchBox(Font font, int x, int y, int w, int h, Component title, boolean pill) {
        EditBox box = new RoundedEditBox(font, x, y, w, h, title) {
            @Override
            public boolean isBordered() {
                return false;
            }

            @Override
            public void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
                if (active()) {
                    float r = pill ? getHeight() * 0.5F : 4.0F;
                    int fill = isFocused() ? card() : color(SURFACE_CONTAINER);
                    int border = color(isFocused() ? PRIMARY : (isHovered() ? OUTLINE_STRONG : OUTLINE));
                    RoundedRect.fill(g, getX(), getY(), getWidth(), getHeight(), r, fill);
                    RoundedRect.outline(g, getX(), getY(), getWidth(), getHeight(), r, isFocused() ? 1.4F : 1.0F, border);
                } else {
                    DefaultUiTheme theme = DefaultUiTheme.configured();
                    int fill = isFocused() ? theme.cell() : theme.control();
                    int line = isFocused() ? theme.accent() : theme.softEdge();
                    g.fill(getX(), getY(), getRight(), getBottom(), fill);
                    g.fill(getX(), getBottom() - 1, getRight(), getBottom(), (fill & 0xFF000000) | (line & 0xFFFFFF));
                }
                super.extractWidgetRenderState(g, mouseX, mouseY, partialTick);
            }
        };
        box.setTextShadow(false);
        if (active()) {
            box.setTextColor(color(INK));
            box.setTextColorUneditable(color(INK_SECONDARY));
        }
        return box;
    }

    public static int lerpColor(int from, int to, float t) {
        int start = color(from);
        int end = color(to);
        float k = Math.clamp(t, 0.0F, 1.0F);
        return mixChannel(start, end, 24, k) << 24
            | mixChannel(start, end, 16, k) << 16
            | mixChannel(start, end, 8, k) << 8
            | mixChannel(start, end, 0, k);
    }

    private static int mixChannel(int from, int to, int shift, float t) {
        int a = (from >>> shift) & 0xFF;
        int b = (to >>> shift) & 0xFF;
        return Math.round(a + (b - a) * t);
    }

    public static String fitText(Font font, String text, int maxWidth) {
        if (font.width(text) <= maxWidth) {
            return text;
        }
        return font.plainSubstrByWidth(text, Math.max(0, maxWidth - font.width("…"))) + "…";
    }

    private static void disc(GuiGraphicsExtractor g, float cx, float cy, float radius, int argb) {
        Pie.draw(g, cx, cy, 0.0F, radius, 0.0F, (float) (Math.PI * 2), argb);
    }

    private static final class IconCheckbox extends AbstractButton {
        private final Font font;
        private final boolean floatingPill;
        private final Consumer<Boolean> onChange;
        private boolean state;

        IconCheckbox(int x, int y, int width, int height, Font font, Component label, boolean initial, boolean floatingPill, Consumer<Boolean> onChange) {
            super(x, y, width, height, label);
            this.font = font;
            this.floatingPill = floatingPill;
            this.onChange = onChange;
            this.state = initial;
        }

        public boolean selected() {
            return state;
        }

        @Override
        public void onPress(InputWithModifiers input) {
            state = !state;
            onChange.accept(state);
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {
            output.add(NarratedElementType.TITLE, createNarrationMessage());
            if (active) {
                String usage = isFocused() ? "narration.checkbox.usage.focused." : "narration.checkbox.usage.hovered.";
                output.add(NarratedElementType.USAGE, Component.translatable(usage + (state ? "uncheck" : "check")));
            }
        }

        @Override
        public void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
            int x = getX();
            int y = getY();
            int w = getWidth();
            int h = getHeight();
            if (!floatingPill && isHoveredOrFocused()) drawButtonHighlight(g, this, alpha);
            if (!WhiteRoundedUi.active()) {
                int tint = withAlpha(!active ? 0xFF999999 : isHoveredOrFocused() ? 0xFF91C9FF : 0xFFFFFFFF, alpha);
                (state ? UiIcon.SELECT_ALL : UiIcon.SQUARE).draw(g, x, y, 17, tint);
                String label = fitText(font, getMessage().getString(), Math.max(1, w - 21));
                g.text(font, label, x + 21, y + 4, tint, true);
                return;
            }
            if (floatingPill) {
                drawCard(g, x, y, w, h, h * 0.5F, 1, frosted(SURFACE_CARD), color(isHoveredOrFocused() ? PRIMARY : OUTLINE));
            }

            int boxSize = 11;
            int bx = x + (floatingPill ? 5 : 2);
            int by = y + (h - boxSize) / 2;
            drawCheckboxMark(g, bx, by, boxSize, state, isHoveredOrFocused(), active, alpha);
            int tx = bx + boxSize + 5;
            int maxTextW = Math.max(1, x + w - tx - (floatingPill ? 6 : 2));
            String text = fitText(font, getMessage().getString(), maxTextW);
            g.text(font, text, tx, y + (h - 9) / 2 + 1, color(active ? INK : INK_DISABLED), false);
        }
    }
}
