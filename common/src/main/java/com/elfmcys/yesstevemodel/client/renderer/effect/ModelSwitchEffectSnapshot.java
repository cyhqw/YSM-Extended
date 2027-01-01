package com.elfmcys.yesstevemodel.client.renderer.effect;

/** The submitted pose already places the origin at the player's feet. */
public record ModelSwitchEffectSnapshot(float ageSeconds, long seed, float height, float radius) {
    public ModelSwitchEffectSnapshot {
        if (!Float.isFinite(ageSeconds) || !Float.isFinite(height) || !Float.isFinite(radius)
                || height <= 0.0f || radius <= 0.0f) {
            throw new IllegalArgumentException("Invalid model switch effect bounds");
        }
    }
}
