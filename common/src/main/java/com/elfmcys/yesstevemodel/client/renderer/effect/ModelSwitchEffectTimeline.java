package com.elfmcys.yesstevemodel.client.renderer.effect;

/**
 * Frame-rate independent timing and deterministic particle parameters for the model switch effect.
 *
 * <p>Phases:
 * <ul>
 *   <li>0.00s - 0.30s: Character white-in / white-out flash.</li>
 *   <li>0.00s - 0.48s: Rising ring of white flames that briefly shrouds the character and clears past the head.</li>
 *   <li>0.12s - 1.20s: Monochrome white embers detaching upward and dissipating.</li>
 * </ul>
 */
public final class ModelSwitchEffectTimeline {
    public static final float TICKS_PER_SECOND = 20.0f;
    public static final float WHITE_FLASH_DURATION = 0.30f;
    public static final float FLAME_DURATION = 0.48f;
    public static final float GROUND_DURATION = 0.28f;
    public static final float TOTAL_DURATION = 1.20f;
    public static final float EMIT_START = 0.12f;
    public static final float EMIT_END = 0.42f;
    public static final int PARTICLE_COUNT = 24;
    public static final float PARTICLE_DRAG = 2.6f;

    private static final float TAU = (float) (Math.PI * 2.0);
    private static final long GOLDEN_GAMMA = 0x9E3779B97F4A7C15L;

    private ModelSwitchEffectTimeline() {}

    /** Smooth white-in / white-out character flash over ~0.30s. */
    public static float whiteFlash(float age) {
        if (age <= 0.0f || age >= WHITE_FLASH_DURATION) return 0.0f;
        float fadeIn = smoothstep(0.0f, 0.08f, age);
        float fadeOut = 1.0f - smoothstep(0.14f, WHITE_FLASH_DURATION, age);
        return fadeIn * fadeOut;
    }

    /** Overall brightness of the rising flame shroud. Reaches zero at FLAME_DURATION. */
    public static float flameEnvelope(float age) {
        if (age <= 0.0f || age >= FLAME_DURATION) return 0.0f;
        float fadeIn = smoothstep(0.0f, 0.04f, age);
        float fadeOut = 1.0f - smoothstep(0.24f, FLAME_DURATION, age);
        return fadeIn * fadeOut;
    }

    /** Normalized height of the flame front (exceeds 1.0 so it sweeps past the head). */
    public static float flameHead(float age) {
        if (age <= 0.0f) return 0.0f;
        return easeOutCubic(clamp01(age / 0.22f)) * 1.32f;
    }

    /** Normalized height of the flame base lifting off the feet to clear past the head. */
    public static float flameTail(float age) {
        if (age <= 0.14f) return 0.0f;
        return smoothstep(0.14f, 0.46f, age) * 1.32f;
    }

    /** Brief ignition glow around the feet as the flame ring starts. */
    public static float groundEnvelope(float age) {
        if (age <= 0.0f || age >= GROUND_DURATION) return 0.0f;
        return smoothstep(0.0f, 0.035f, age) * (1.0f - smoothstep(0.10f, GROUND_DURATION, age));
    }

    public static float clamp01(float value) {
        return Math.clamp(value, 0.0f, 1.0f);
    }

    public static float easeOutCubic(float t) {
        float inv = 1.0f - clamp01(t);
        return 1.0f - inv * inv * inv;
    }

    public static float smoothstep(float edge0, float edge1, float value) {
        if (edge1 <= edge0) return value >= edge1 ? 1.0f : 0.0f;
        float t = clamp01((value - edge0) / (edge1 - edge0));
        return t * t * (3.0f - 2.0f * t);
    }

    /** Deterministic parameters for one monochrome dissipating particle. */
    public static Particle particle(long seed, int index) {
        float delay = EMIT_START + (EMIT_END - EMIT_START) * unit(seed, index, 0);
        float life = Math.min(0.42f + 0.36f * unit(seed, index, 1), TOTAL_DURATION - delay);
        float angle = TAU * unit(seed, index, 2);
        float spawnRadius = 0.86f + 0.22f * unit(seed, index, 3);
        float height = 0.18f + 0.96f * unit(seed, index, 4);
        float outwardSpeed = 0.18f + 0.32f * unit(seed, index, 5);
        float riseSpeed = 0.30f + 0.34f * unit(seed, index, 6);
        float swirl = (unit(seed, index, 7) - 0.5f) * 1.10f;
        float size = 0.65f + 0.65f * unit(seed, index, 8);
        float brightness = 0.72f + 0.28f * unit(seed, index, 9);
        return new Particle(delay, life, angle, spawnRadius, height, outwardSpeed, riseSpeed,
                swirl, size, brightness);
    }

    public static float unit(long seed, int index, int salt) {
        long mixed = mix64(seed + GOLDEN_GAMMA * (index * 12L + salt + 1L));
        return (mixed >>> 40) * (1.0f / 16777216.0f);
    }

    public static long mix64(long value) {
        long z = value + GOLDEN_GAMMA;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    public record Particle(float delay, float life, float angle, float spawnRadius, float height,
                           float outwardSpeed, float riseSpeed, float swirl, float size,
                           float brightness) {
        public float end() {
            return delay + life;
        }

        public float localAge(float age) {
            return age - delay;
        }

        public boolean isAlive(float age) {
            float local = localAge(age);
            return local >= 0.0f && local < life;
        }

        /** Decelerating distance travelled after emission. */
        public float travel(float age) {
            float local = Math.clamp(localAge(age), 0.0f, life);
            return (1.0f - (float) Math.exp(-PARTICLE_DRAG * local)) / PARTICLE_DRAG;
        }

        public float fade(float age) {
            float local = localAge(age);
            if (local < 0.0f || local >= life) return 0.0f;
            float fadeIn = smoothstep(0.0f, 0.05f, local);
            float fadeOut = 1.0f - smoothstep(life * 0.35f, life, local);
            return fadeIn * fadeOut * brightness;
        }

        public float sizeScale(float age) {
            float local = Math.clamp(localAge(age), 0.0f, life);
            return 1.0f - 0.65f * smoothstep(life * 0.25f, life, local);
        }
    }
}
