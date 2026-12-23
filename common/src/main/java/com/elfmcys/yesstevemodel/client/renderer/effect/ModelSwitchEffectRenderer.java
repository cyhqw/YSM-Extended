package com.elfmcys.yesstevemodel.client.renderer.effect;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Renders the model-switch effect in a single additive lightning pass:
 * a brief rising ring of luminous white flames that shrouds the character and clears past the head,
 * followed by monochrome white dissipating embers.
 */
public final class ModelSwitchEffectRenderer {
    private static final float TAU = (float) (Math.PI * 2.0);
    private static final int RING_SEGMENTS = 16;
    private static final int TONGUE_COUNT = 14;

    private static final float[] RING_COS = new float[RING_SEGMENTS + 1];
    private static final float[] RING_SIN = new float[RING_SEGMENTS + 1];

    // Normalized vertical profile for the 3-band occlusion shroud (bottom -> core -> core -> top)
    private static final float[] VEIL_T = {0.0f, 0.24f, 0.72f, 1.0f};
    private static final float[] VEIL_ALPHA = {0.0f, 0.92f, 0.88f, 0.0f};

    // Normalized vertical profile for each 3-segment rising flame tongue
    private static final float[] TONGUE_T = {0.0f, 0.34f, 0.72f, 1.0f};
    private static final float[] TONGUE_WIDTH = {0.58f, 1.00f, 0.50f, 0.05f};
    private static final float[] TONGUE_ALPHA = {0.0f, 0.96f, 0.62f, 0.0f};

    static {
        for (int i = 0; i <= RING_SEGMENTS; i++) {
            float angle = TAU * i / RING_SEGMENTS;
            RING_COS[i] = (float) Math.cos(angle);
            RING_SIN[i] = (float) Math.sin(angle);
        }
    }

    private ModelSwitchEffectRenderer() {}

    public static void submit(ModelSwitchEffectSnapshot snapshot, PoseStack pose,
                              SubmitNodeCollector nodes, CameraRenderState camera) {
        float age = snapshot.ageSeconds();
        if (age <= 0.0f || age >= ModelSwitchEffectTimeline.TOTAL_DURATION) return;
        Quaternionf cameraOrientation = camera == null || camera.orientation == null
                ? new Quaternionf() : new Quaternionf(camera.orientation);
        nodes.submitCustomGeometry(pose, RenderTypes.lightning(),
                (submissionPose, consumer) -> render(snapshot, cameraOrientation, submissionPose, consumer));
    }

    private static void render(ModelSwitchEffectSnapshot snapshot, Quaternionf cameraOrientation,
                               PoseStack.Pose pose, VertexConsumer consumer) {
        float age = snapshot.ageSeconds();
        if (age < ModelSwitchEffectTimeline.GROUND_DURATION) {
            submitGroundRing(snapshot, pose, consumer);
        }
        if (age < ModelSwitchEffectTimeline.FLAME_DURATION) {
            submitOcclusionVeil(snapshot, pose, consumer);
            submitFlameTongues(snapshot, pose, consumer);
        }
        if (age >= ModelSwitchEffectTimeline.EMIT_START) {
            submitParticles(snapshot, cameraOrientation, pose, consumer);
        }
    }

    private static void submitGroundRing(ModelSwitchEffectSnapshot snapshot, PoseStack.Pose pose,
                                         VertexConsumer consumer) {
        float age = snapshot.ageSeconds();
        float envelope = ModelSwitchEffectTimeline.groundEnvelope(age);
        if (envelope <= 0.002f) return;
        float grow = 0.84f + 0.34f * ModelSwitchEffectTimeline.easeOutCubic(age / ModelSwitchEffectTimeline.GROUND_DURATION);
        float inner = snapshot.radius() * grow * 0.72f;
        float outer = snapshot.radius() * grow * 1.18f;
        float y = snapshot.bottomY() + 0.045f;
        float cx = snapshot.centerX();
        float cz = snapshot.centerZ();
        float innerI = 0.72f * envelope;
        for (int i = 0; i < RING_SEGMENTS; i++) {
            float c0 = RING_COS[i], s0 = RING_SIN[i];
            float c1 = RING_COS[i + 1], s1 = RING_SIN[i + 1];
            quad(consumer, pose,
                    cx + inner * c0, y, cz + inner * s0,
                    cx + outer * c0, y, cz + outer * s0,
                    cx + outer * c1, y, cz + outer * s1,
                    cx + inner * c1, y, cz + inner * s1,
                    innerI, 0.0f, 0.0f, innerI);
        }
    }

    /** Continuous closed cylinder of bright white light that briefly shrouds the character and rises past the head. */
    private static void submitOcclusionVeil(ModelSwitchEffectSnapshot snapshot, PoseStack.Pose pose,
                                            VertexConsumer consumer) {
        float age = snapshot.ageSeconds();
        float envelope = ModelSwitchEffectTimeline.flameEnvelope(age);
        if (envelope <= 0.002f) return;
        float head = ModelSwitchEffectTimeline.flameHead(age);
        float tail = ModelSwitchEffectTimeline.flameTail(age);
        float span = head - tail;
        if (span <= 0.01f) return;

        float cx = snapshot.centerX();
        float cz = snapshot.centerZ();
        float bottomY = snapshot.bottomY();
        float height = snapshot.height();
        float baseRadius = snapshot.radius() * 0.98f;

        for (int band = 0; band < 3; band++) {
            float v0 = tail + span * VEIL_T[band];
            float v1 = tail + span * VEIL_T[band + 1];
            float y0 = bottomY + height * v0;
            float y1 = bottomY + height * v1;
            float r0 = baseRadius * (1.0f - 0.16f * ModelSwitchEffectTimeline.smoothstep(0.85f, 1.35f, v0));
            float r1 = baseRadius * (1.0f - 0.16f * ModelSwitchEffectTimeline.smoothstep(0.85f, 1.35f, v1));
            float i0 = envelope * VEIL_ALPHA[band];
            float i1 = envelope * VEIL_ALPHA[band + 1];
            if (i0 <= 0.002f && i1 <= 0.002f) continue;

            for (int seg = 0; seg < RING_SEGMENTS; seg++) {
                float c0 = RING_COS[seg], s0 = RING_SIN[seg];
                float c1 = RING_COS[seg + 1], s1 = RING_SIN[seg + 1];
                quad(consumer, pose,
                        cx + r0 * c0, y0, cz + r0 * s0,
                        cx + r0 * c1, y0, cz + r0 * s1,
                        cx + r1 * c1, y1, cz + r1 * s1,
                        cx + r1 * c0, y1, cz + r1 * s0,
                        i0, i0, i1, i1);
            }
        }
    }

    /** Ring of tapered flame tongues sweeping upward around the character and burning out above the head. */
    private static void submitFlameTongues(ModelSwitchEffectSnapshot snapshot, PoseStack.Pose pose,
                                           VertexConsumer consumer) {
        float age = snapshot.ageSeconds();
        long seed = snapshot.seed();
        float cx = snapshot.centerX();
        float cz = snapshot.centerZ();
        float bottomY = snapshot.bottomY();
        float height = snapshot.height();
        float radius = snapshot.radius() * 1.05f;
        float baseHalfWidth = (TAU * radius / TONGUE_COUNT) * 0.68f;
        float step = TAU / TONGUE_COUNT;

        for (int t = 0; t < TONGUE_COUNT; t++) {
            float timeOffset = (ModelSwitchEffectTimeline.unit(seed, t, 0) - 0.5f) * 0.055f;
            float localAge = age + timeOffset;
            float envelope = ModelSwitchEffectTimeline.flameEnvelope(localAge);
            if (envelope <= 0.002f) continue;

            float peakScale = 0.94f + 0.18f * ModelSwitchEffectTimeline.unit(seed, t, 1);
            float head = ModelSwitchEffectTimeline.flameHead(localAge) * peakScale;
            float tail = ModelSwitchEffectTimeline.flameTail(localAge) * peakScale;
            float span = head - tail;
            if (span <= 0.02f) continue;

            float baseAngle = t * step + (ModelSwitchEffectTimeline.unit(seed, t, 2) - 0.5f) * step * 0.42f;
            float widthScale = 0.80f + 0.42f * ModelSwitchEffectTimeline.unit(seed, t, 3);
            float swayPhase = TAU * ModelSwitchEffectTimeline.unit(seed, t, 4);
            float swayAmp = baseHalfWidth * (0.28f + 0.24f * ModelSwitchEffectTimeline.unit(seed, t, 5));
            float sway = (float) Math.sin(age * 16.0f + swayPhase) * swayAmp;

            float ca = (float) Math.cos(baseAngle);
            float sa = (float) Math.sin(baseAngle);
            // Tangent vector perpendicular to radial direction in XZ plane
            float tx = -sa;
            float tz = ca;

            for (int seg = 0; seg < 3; seg++) {
                float u0 = TONGUE_T[seg];
                float u1 = TONGUE_T[seg + 1];
                float v0 = tail + span * u0;
                float v1 = tail + span * u1;
                float y0 = bottomY + height * v0;
                float y1 = bottomY + height * v1;

                float r0 = radius * (1.0f - 0.22f * ModelSwitchEffectTimeline.smoothstep(0.80f, 1.45f, v0));
                float r1 = radius * (1.0f - 0.22f * ModelSwitchEffectTimeline.smoothstep(0.80f, 1.45f, v1));
                float hw0 = baseHalfWidth * widthScale * TONGUE_WIDTH[seg];
                float hw1 = baseHalfWidth * widthScale * TONGUE_WIDTH[seg + 1];
                float sw0 = sway * u0 * u0;
                float sw1 = sway * u1 * u1;

                float mx0 = cx + r0 * ca + tx * sw0;
                float mz0 = cz + r0 * sa + tz * sw0;
                float mx1 = cx + r1 * ca + tx * sw1;
                float mz1 = cz + r1 * sa + tz * sw1;

                float i0 = envelope * TONGUE_ALPHA[seg];
                float i1 = envelope * TONGUE_ALPHA[seg + 1];
                if (i0 <= 0.002f && i1 <= 0.002f) continue;

                quad(consumer, pose,
                        mx0 - tx * hw0, y0, mz0 - tz * hw0,
                        mx0 + tx * hw0, y0, mz0 + tz * hw0,
                        mx1 + tx * hw1, y1, mz1 + tz * hw1,
                        mx1 - tx * hw1, y1, mz1 - tz * hw1,
                        i0, i0, i1, i1);
            }
        }
    }

    /** Monochrome white dissipating sparks drifting upward after the flame ring clears. */
    private static void submitParticles(ModelSwitchEffectSnapshot snapshot, Quaternionf cameraOrientation,
                                        PoseStack.Pose pose, VertexConsumer consumer) {
        float age = snapshot.ageSeconds();
        long seed = snapshot.seed();

        Vector3f right = cameraOrientation.transform(new Vector3f(1.0f, 0.0f, 0.0f));
        Vector3f up = cameraOrientation.transform(new Vector3f(0.0f, 1.0f, 0.0f));
        Matrix3f inversePose = new Matrix3f(pose.pose()).invert();
        right.mul(inversePose);
        up.mul(inversePose);
        if (right.lengthSquared() < 1.0e-8f) right.set(1.0f, 0.0f, 0.0f); else right.normalize();
        if (up.lengthSquared() < 1.0e-8f) up.set(0.0f, 1.0f, 0.0f); else up.normalize();

        float cx = snapshot.centerX();
        float cz = snapshot.centerZ();
        float bottomY = snapshot.bottomY();
        float height = snapshot.height();
        float radius = snapshot.radius();
        float baseSize = Math.clamp(radius * 0.068f, 0.024f, 0.058f);

        for (int i = 0; i < ModelSwitchEffectTimeline.PARTICLE_COUNT; i++) {
            float delay = ModelSwitchEffectTimeline.EMIT_START
                    + (ModelSwitchEffectTimeline.EMIT_END - ModelSwitchEffectTimeline.EMIT_START)
                    * ModelSwitchEffectTimeline.unit(seed, i, 0);
            float local = age - delay;
            if (local < 0.0f) continue;
            float life = Math.min(0.42f + 0.36f * ModelSwitchEffectTimeline.unit(seed, i, 1),
                    ModelSwitchEffectTimeline.TOTAL_DURATION - delay);
            if (local >= life) continue;

            float fadeIn = ModelSwitchEffectTimeline.smoothstep(0.0f, 0.05f, local);
            float fadeOut = 1.0f - ModelSwitchEffectTimeline.smoothstep(life * 0.35f, life, local);
            float brightness = 0.72f + 0.28f * ModelSwitchEffectTimeline.unit(seed, i, 9);
            float intensity = fadeIn * fadeOut * brightness;
            if (intensity <= 0.002f) continue;

            float travel = (1.0f - (float) Math.exp(-ModelSwitchEffectTimeline.PARTICLE_DRAG * local))
                    / ModelSwitchEffectTimeline.PARTICLE_DRAG;
            float angle = TAU * ModelSwitchEffectTimeline.unit(seed, i, 2)
                    + (ModelSwitchEffectTimeline.unit(seed, i, 7) - 0.5f) * 1.10f * 2.5f * travel;
            float spawnRadius = 0.86f + 0.22f * ModelSwitchEffectTimeline.unit(seed, i, 3);
            float outwardSpeed = 0.18f + 0.32f * ModelSwitchEffectTimeline.unit(seed, i, 5);
            float radial = radius * (spawnRadius + outwardSpeed * travel);

            float spawnHeight = 0.18f + 0.96f * ModelSwitchEffectTimeline.unit(seed, i, 4);
            float riseSpeed = 0.30f + 0.34f * ModelSwitchEffectTimeline.unit(seed, i, 6);
            float x = cx + radial * (float) Math.cos(angle);
            float z = cz + radial * (float) Math.sin(angle);
            float y = bottomY + height * (spawnHeight + riseSpeed * travel);

            float sizeUnit = 0.65f + 0.65f * ModelSwitchEffectTimeline.unit(seed, i, 8);
            float sizeScale = 1.0f - 0.65f * ModelSwitchEffectTimeline.smoothstep(life * 0.25f, life, local);
            float s = baseSize * sizeUnit * sizeScale;

            quad(consumer, pose,
                    x + right.x * s, y + right.y * s, z + right.z * s,
                    x + up.x * s, y + up.y * s, z + up.z * s,
                    x - right.x * s, y - right.y * s, z - right.z * s,
                    x - up.x * s, y - up.y * s, z - up.z * s,
                    intensity, intensity, intensity, intensity);
        }
    }

    /** Both windings keep the geometry visible with the lightning pipeline's face culling. */
    private static void quad(VertexConsumer consumer, PoseStack.Pose pose,
                             float x0, float y0, float z0, float x1, float y1, float z1,
                             float x2, float y2, float z2, float x3, float y3, float z3,
                             float i0, float i1, float i2, float i3) {
        vertex(consumer, pose, x0, y0, z0, i0);
        vertex(consumer, pose, x1, y1, z1, i1);
        vertex(consumer, pose, x2, y2, z2, i2);
        vertex(consumer, pose, x3, y3, z3, i3);
        vertex(consumer, pose, x3, y3, z3, i3);
        vertex(consumer, pose, x2, y2, z2, i2);
        vertex(consumer, pose, x1, y1, z1, i1);
        vertex(consumer, pose, x0, y0, z0, i0);
    }

    private static void vertex(VertexConsumer consumer, PoseStack.Pose pose,
                               float x, float y, float z, float intensity) {
        float i = Math.max(0.0f, intensity);
        consumer.addVertex(pose, x, y, z).setColor(i, i, i, 1.0f);
    }
}
