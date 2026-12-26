package com.elfmcys.yesstevemodel.client.renderer.effect;

/** The stroke and its drifting motes share one path, sampled in seconds. */
public final class ModelSwitchEffectTimeline {
    public static final float TICKS_PER_SECOND = 20.0f;
    static final float SWEEP_DURATION = 0.36f;
    static final float TRAIL_DURATION = 0.18f;
    static final int MOTE_COUNT = 8;
    private static final float MAX_MOTE_LIFE = 0.39f;
    public static final float TOTAL_DURATION = SWEEP_DURATION + MAX_MOTE_LIFE;

    private static final float TAU = (float) (Math.PI * 2.0);
    private static final long GOLDEN_GAMMA = 0x9E3779B97F4A7C15L;

    private ModelSwitchEffectTimeline() {}

    static float strokeIntensity(float age) {
        return smoothstep(0.0f, 0.075f, age)
                * (1.0f - smoothstep(SWEEP_DURATION - 0.06f, SWEEP_DURATION + TRAIL_DURATION, age));
    }

    /** Normalized radius and height relative to the player's feet. */
    static Point path(long seed, float time) {
        float t = Math.clamp(time / SWEEP_DURATION, 0.0f, 1.0f);
        float progress = t * (1.35f - 0.35f * t);
        float angle = TAU * (unit(seed, 0) + 1.12f * progress);
        float radius = 0.78f + 0.22f * (float) Math.sin(Math.PI * progress);
        return new Point(radius * (float) Math.cos(angle), 0.07f + 0.88f * progress,
                radius * (float) Math.sin(angle));
    }

    static Mote mote(long seed, int index) {
        int offset = 1 + index * 4;
        float birth = SWEEP_DURATION * (index + 0.25f + 0.5f * unit(seed, offset)) / MOTE_COUNT;
        float life = MAX_MOTE_LIFE - 0.14f * unit(seed, offset + 1);
        float rise = 0.06f + 0.10f * unit(seed, offset + 2);
        float size = 0.012f + 0.011f * unit(seed, offset + 3);
        return new Mote(birth, life, rise, size);
    }

    static float smoothstep(float start, float end, float value) {
        float t = Math.clamp((value - start) / (end - start), 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    private static float unit(long seed, int index) {
        long mixed = mix64(seed + GOLDEN_GAMMA * index);
        return (mixed >>> 40) * (1.0f / 16777216.0f);
    }

    public static long mix64(long value) {
        long z = value + GOLDEN_GAMMA;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    record Point(float x, float y, float z) {}

    record Mote(float birth, float life, float rise, float size) {
        float progress(float age) {
            return Math.clamp((age - birth) / life, 0.0f, 1.0f);
        }

        float intensity(float progress) {
            return smoothstep(0.0f, 0.2f, progress) * (1.0f - smoothstep(0.24f, 1.0f, progress));
        }
    }
}
