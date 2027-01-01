package com.elfmcys.yesstevemodel.client.wheel;

public record WheelLayout(int x, int y, int radius, boolean quick) {
    public static final int SLOTS = 8;
    public static final double ANGLE = Math.TAU / SLOTS;
    public static WheelLayout fit(int width, int height, boolean quick) {
        int radius = Math.max(10, Math.min(102, Math.min((height - 80) / 2, (int)(width * (quick ? .40 : .23)) - 4)));
        return new WheelLayout(quick ? width / 2 : Math.min((int)(width * .76), width - radius - 4), height / 2, radius, quick);
    }
    public static int pages(int count) { return Math.max(1, (count + SLOTS - 1) / SLOTS); }
    public float hubRadius() { return radius * .27f; }
    public boolean inHub(double mouseX, double mouseY) {
        double dx = mouseX - x, dy = mouseY - y, hub = hubRadius();
        return dx * dx + dy * dy < hub * hub;
    }
    public int sector(double mouseX, double mouseY) {
        double dx = mouseX - x, dy = mouseY - y;
        if (inHub(mouseX, mouseY) || (!quick && dx * dx + dy * dy > radius * radius)) return -1;
        return Math.floorMod((int)Math.floor(Math.atan2(dy, dx) / ANGLE), SLOTS);
    }
    public boolean inner(double mouseX, double mouseY) { return Math.hypot(mouseX - x, mouseY - y) < radius * .50; }
}
