package com.elfmcys.yesstevemodel.client.renderer.effect;

/**
 * Immutable per-frame description handed from entity extraction to deferred rendering.
 * Bounds are in the entity render pose's local space; nothing here refers to a live entity.
 */
public record ModelSwitchEffectSnapshot(float ageSeconds, long seed,
                                        float centerX, float bottomY, float centerZ,
                                        float height, float radius) {
    public ModelSwitchEffectSnapshot {
        if (!Float.isFinite(ageSeconds) || !Float.isFinite(centerX) || !Float.isFinite(bottomY)
                || !Float.isFinite(centerZ) || !Float.isFinite(height) || !Float.isFinite(radius)
                || height <= 0.0f || radius <= 0.0f) {
            throw new IllegalArgumentException("Invalid model switch effect bounds");
        }
    }
}
