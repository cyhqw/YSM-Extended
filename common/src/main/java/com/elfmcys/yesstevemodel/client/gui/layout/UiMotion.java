package com.elfmcys.yesstevemodel.client.gui.layout;

/** Real-time, interruptible motion. Sampling never advances the animation. */
public final class UiMotion {
    private double from, target;
    private long started, duration;

    public UiMotion(double initial) { from = target = initial; }

    public void to(double next, long milliseconds, long now) {
        if (next == target) return;
        from = value(now);
        target = next;
        started = now;
        duration = Math.max(0, milliseconds);
    }

    public double value(long now) {
        if (duration == 0) return target;
        double progress = Math.clamp((double) (now - started) / duration, 0, 1);
        // Cubic ease-out reaches its exact endpoint, unlike an asymptotic spring.
        return from + (target - from) * (1 - Math.pow(1 - progress, 3));
    }
}
