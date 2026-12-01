package com.elfmcys.yesstevemodel.geckolib3.util;

public class TicksInterpolator implements IInterpolable {

    private final float tickDuration;

    public TicksInterpolator(float seconds) {
        float ticks = seconds * 20.0f;
        this.tickDuration = Float.isFinite(ticks) && ticks > 0.0f ? ticks : 0.0f;
    }

    @Override
    public float interpolate(float f) {
        if (this.tickDuration != 0.0f) {
            return f / this.tickDuration;
        }
        return 1.0f;
    }

    @Override
    public float getProgress() {
        return this.tickDuration;
    }
}
