package com.elfmcys.yesstevemodel.gui;

import com.elfmcys.yesstevemodel.config.GeneralConfig;

public record DefaultUiTheme(int surface, int cell, int toolbar, int control, int selected, int popup,
                             int edge, int softEdge, int ink, int muted, int accent, int primary, int onPrimary, int disabledInk) {
    public static final DefaultUiTheme DARK = new DefaultUiTheme(
            0xFF141414, 0xFF2A2A2A, 0xFF202020, 0xFF393939, 0xFF515151, 0xFF111111,
            0xFF737373, 0xFF565656, 0xFFF2F2F2, 0xFFBDBDBD, 0xFFFFFFFF, 0xFFD2D2D2, 0xFF141414, 0xFF929292);

    public static DefaultUiTheme configured() {
        return DARK.withTransparency(GeneralConfig.PANEL_TRANSPARENCY.get());
    }

    private DefaultUiTheme withTransparency(double percent) {
        double amount = Math.clamp(percent, 0, GeneralConfig.MAX_PANEL_TRANSPARENCY) / 100;
        if (amount == 0) return this;
        double rowAmount = Math.min(0.44, amount * 1.15);
        return new DefaultUiTheme(fade(surface, amount), fade(cell, rowAmount), fade(toolbar, rowAmount * 0.85),
                fade(control, rowAmount * 0.65), fade(selected, rowAmount * 0.45), popup,
                edge, softEdge, ink, 0xFFE0E0E0, accent, primary, onPrimary, disabledInk);
    }

    private static int fade(int color, double transparency) {
        return ((int)Math.round(255 * (1 - transparency)) << 24) | (color & 0xFFFFFF);
    }

    public int cell(boolean isSelected, boolean hover) {
        return isSelected ? selected : hover ? control : cell;
    }
}
