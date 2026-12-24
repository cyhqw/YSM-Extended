package com.elfmcys.yesstevemodel.gui;

import com.elfmcys.yesstevemodel.config.GeneralConfig;

public record DefaultUiTheme(GeneralConfig.UiStyle style, int surface, int cell, int toolbar, int control, int selected,
                             int popup, int edge, int softEdge, int ink, int muted, int accent, int primary, int onPrimary,
                             int disabledInk) {
    public static final DefaultUiTheme DARK = new DefaultUiTheme(GeneralConfig.UiStyle.DEFAULT,
            0xFF141414, 0xFF2A2A2A, 0xFF202020, 0xFF393939, 0xFF515151, 0xFF111111,
            0xFF737373, 0xFF565656, 0xFFF2F2F2, 0xFFBDBDBD, 0xFFFFFFFF, 0xFFD2D2D2, 0xFF141414, 0xFF929292);
    public static final DefaultUiTheme ROUNDED = new DefaultUiTheme(GeneralConfig.UiStyle.ROUNDED,
            WhiteRoundedUi.MODERN_SURFACE, WhiteRoundedUi.MODERN_SURFACE_CARD, WhiteRoundedUi.MODERN_SURFACE_CONTAINER,
            WhiteRoundedUi.MODERN_SURFACE_CONTAINER, WhiteRoundedUi.MODERN_PRIMARY_CONTAINER, WhiteRoundedUi.MODERN_SURFACE_CARD,
            WhiteRoundedUi.MODERN_OUTLINE, 0x3D94A3B8, WhiteRoundedUi.MODERN_INK, WhiteRoundedUi.MODERN_INK_SECONDARY,
            WhiteRoundedUi.MODERN_PRIMARY, WhiteRoundedUi.MODERN_PRIMARY, WhiteRoundedUi.MODERN_ON_PRIMARY,
            WhiteRoundedUi.MODERN_INK_DISABLED);

    public boolean isRounded() {
        return style == GeneralConfig.UiStyle.ROUNDED;
    }

    private record Settings(DefaultUiTheme base, double transparency, DefaultUiTheme theme) {}
    private static volatile Settings lastSettings;

    public static DefaultUiTheme palette() {
        return GeneralConfig.isRoundedUi() ? ROUNDED : DARK;
    }

    public static DefaultUiTheme configured() {
        double transparency = GeneralConfig.PANEL_TRANSPARENCY == null ? 0.0 : GeneralConfig.PANEL_TRANSPARENCY.get();
        DefaultUiTheme base = palette();
        Settings current = lastSettings;
        if (current == null || current.base != base || current.transparency != transparency) {
            current = new Settings(base, transparency, base.withTransparency(transparency));
            lastSettings = current;
        }
        return current.theme;
    }

    private DefaultUiTheme withTransparency(double percent) {
        double amount = Math.clamp(percent, 0.0, GeneralConfig.MAX_PANEL_TRANSPARENCY) / 100.0;
        if (amount == 0.0) return this;
        int surface = this.surface;
        int cell = this.cell;
        int toolbar = this.toolbar;
        int control = this.control;
        int selected = this.selected;
        int popup = this.popup;
        int muted = this.muted;
        if (isRounded()) {
            double cellFade = Math.min(0.7, amount * 0.35);
            surface = fadeAlpha(surface, Math.min(0.8, amount * 0.5));
            cell = fadeAlpha(cell, cellFade);
            toolbar = fadeAlpha(toolbar, cellFade);
            control = fadeAlpha(control, cellFade);
            selected = fadeAlpha(selected, Math.min(0.7, amount * 0.25));
            popup = fadeAlpha(popup, cellFade);
        } else {
            double rowAmount = Math.min(0.44, amount * 1.15);
            surface = fade(surface, amount);
            cell = fade(cell, rowAmount);
            toolbar = fade(toolbar, rowAmount * 0.85);
            control = fade(control, rowAmount * 0.65);
            selected = fade(selected, rowAmount * 0.45);
            muted = 0xFFE0E0E0;
        }
        return new DefaultUiTheme(this.style, surface, cell, toolbar, control, selected, popup,
                this.edge, this.softEdge, this.ink, muted, this.accent, this.primary, this.onPrimary, this.disabledInk);
    }

    private static int fade(int color, double transparency) {
        return ((int)Math.round(255 * (1 - transparency)) << 24) | (color & 0xFFFFFF);
    }

    private static int fadeAlpha(int color, double transparency) {
        int alpha = (int)Math.round((color >>> 24) * (1 - transparency));
        return Math.clamp(alpha, 0, 255) << 24 | (color & 0xFFFFFF);
    }

    public int cell(boolean isSelected, boolean hover) {
        if (isSelected) return selected;
        if (!hover) return cell;
        return isRounded() ? WhiteRoundedUi.MODERN_SURFACE_HOVER : control;
    }
}
