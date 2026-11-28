package com.elfmcys.yesstevemodel.gui;

import com.elfmcys.yesstevemodel.config.GeneralConfig;

public record DefaultUiTheme(int surface, int cell, int toolbar, int control, int selected, int popup,
                             int edge, int softEdge, int ink, int muted, int accent, int primary, int onPrimary, int disabledInk) {
    public static final DefaultUiTheme DARK = new DefaultUiTheme(
            0xFF141414, 0xFF2A2A2A, 0xFF202020, 0xFF393939, 0xFF515151, 0xFF111111,
            0xFF737373, 0xFF565656, 0xFFF2F2F2, 0xFFBDBDBD, 0xFFFFFFFF, 0xFFD2D2D2, 0xFF141414, 0xFF929292);
    public static final DefaultUiTheme FROSTED_WHITE = new DefaultUiTheme(
            0xFFF6F8FA, 0xFFFFFFFF, 0xFFF4F6F8, 0xFFF4F6F8, 0xFFC6D1D8, 0xFFF3F6F8,
            0xFF626D75, 0xFF909CA4, 0xFF182229, 0xFF2E3B44, 0xFF14232D, 0xFF344751, 0xFFFFFFFF, 0xFF626D74);

    public static DefaultUiTheme configured() {
        var palette = GeneralConfig.WHITE_PANELS.get() ? FROSTED_WHITE : DARK;
        return palette.withTransparency(GeneralConfig.PANEL_TRANSPARENCY.get());
    }

    DefaultUiTheme withTransparency(double percent) {
        double amount = Math.clamp(percent, 0, GeneralConfig.MAX_PANEL_TRANSPARENCY) / 100;
        if (amount == 0) return this;
        double rowAmount = Math.min(this == DARK ? 0.44 : 0.60, amount * 1.15);
        return new DefaultUiTheme(fade(surface, amount), fade(cell, rowAmount), fade(toolbar, rowAmount * 0.85),
                fade(control, rowAmount * 0.65), fade(selected, rowAmount * 0.45), popup,
                edge, softEdge, ink, this == DARK ? 0xFFE0E0E0 : muted, accent, primary, onPrimary, disabledInk);
    }

    private static int fade(int color, double transparency) {
        return ((int)Math.round(255 * (1 - transparency)) << 24) | (color & 0xFFFFFF);
    }

    public int cell(boolean isSelected, boolean hover) {
        return isSelected ? selected : hover ? control : cell;
    }
}
