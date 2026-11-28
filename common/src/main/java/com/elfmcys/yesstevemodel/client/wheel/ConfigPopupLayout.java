package com.elfmcys.yesstevemodel.client.wheel;

record ConfigPopupLayout(int left, int top, int width, int header, int rows, int scroll, boolean overlapsWheel) {
    static final int ROW = 17, FOOTER = 23, INSET = 8;

    static int panelWidth(int width) { return Math.max(1, Math.min(222, width - width / 2 - 6)); }
    static int columns(int contentWidth, int labelWidth, int count) {
        return Math.max(1, Math.min(count, contentWidth / (18 + labelWidth)));
    }

    static ConfigPopupLayout fit(int width, int height, WheelLayout wheel, int anchorY, int header, int count, int scroll) {
        int safeLeft = width / 2, panelWidth = panelWidth(width);
        int wheelLeft = wheel.x() - wheel.radius(), wheelRight = wheel.x() + wheel.radius();
        int left = width - 6 - panelWidth;
        if (wheelRight + 8 + panelWidth <= width - 6) left = wheelRight + 8;
        else if (wheelLeft - 8 - panelWidth >= safeLeft) left = wheelLeft - 8 - panelWidth;
        int rows = Math.max(1, Math.min(count, (height - 12 - header - FOOTER) / ROW));
        int bottom = height - 6 - (rows * ROW + header + FOOTER);
        int top = Math.clamp(anchorY - header - rows * ROW / 2, 6, Math.max(6, bottom));
        return new ConfigPopupLayout(left, top, panelWidth, header, rows, Math.clamp(scroll, 0, Math.max(0, count - rows)), left < wheelRight && left + panelWidth > wheelLeft);
    }
    int height() { return header + ROW * rows + FOOTER; }
    static final class Motion {
        private double from;
        private long start;
        private boolean opening;
        Motion(long now) { start = now; opening = true; }
        double value(long now, boolean reduced) {
            double target = opening ? 1 : 0;
            if (from == target || reduced) return target;
            double time = Math.clamp((now - start) / ((opening ? 160e6 : 120e6) * Math.abs(target - from)), 0, 1);
            return target + (from - target) * Math.pow(1 - time, 3);
        }
        void toward(boolean open, long now, boolean reduced) {
            if (open == opening) return;
            from = value(now, reduced); start = now; opening = open;
        }
        boolean closing() { return !opening; }
    }
}
