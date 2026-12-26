package com.elfmcys.yesstevemodel.client.renderer.effect;

import com.elfmcys.yesstevemodel.client.renderer.effect.ModelSwitchEffectTimeline.Point;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A tapered white stroke with a soft edge and a few motes left in its wake. */
public final class ModelSwitchEffectRenderer {
    private static final int SEGMENTS = 28;
    private static final float[] EDGE = {-1.0f, -0.19f, 0.0f, 0.19f, 1.0f};
    private static final float[] BRIGHTNESS = {0.0f, 0.13f, 0.82f, 0.13f, 0.0f};

    private ModelSwitchEffectRenderer() {}

    public static void submit(ModelSwitchEffectSnapshot snapshot, PoseStack pose,
                              SubmitNodeCollector nodes, CameraRenderState camera) {
        Quaternionf orientation = camera == null || camera.orientation == null
                ? new Quaternionf() : new Quaternionf(camera.orientation);
        nodes.submitCustomGeometry(pose, RenderTypes.lightning(), (submitted, consumer) -> {
            drawStroke(snapshot, submitted, consumer);
            drawMotes(snapshot, orientation, submitted, consumer);
        });
    }

    private static void drawStroke(ModelSwitchEffectSnapshot snapshot, PoseStack.Pose pose, VertexConsumer consumer) {
        float age = snapshot.ageSeconds();
        float intensity = ModelSwitchEffectTimeline.strokeIntensity(age);
        if (intensity <= 0.0f) return;
        float tail = Math.max(0.0f, age - ModelSwitchEffectTimeline.TRAIL_DURATION);
        float head = Math.min(age, ModelSwitchEffectTimeline.SWEEP_DURATION);
        Section previous = section(snapshot, tail, 0.0f, intensity);
        for (int i = 1; i <= SEGMENTS; i++) {
            float t = (float) i / SEGMENTS;
            Section next = section(snapshot, tail + (head - tail) * t, t, intensity);
            for (int edge = 0; edge < EDGE.length - 1; edge++) {
                // The lightning pipeline culls back faces. The stroke wraps around the player.
                strip(pose, consumer, previous, next, edge);
                strip(pose, consumer, next, previous, edge);
            }
            previous = next;
        }
    }

    private static Section section(ModelSwitchEffectSnapshot snapshot, float time, float t, float intensity) {
        Point point = ModelSwitchEffectTimeline.path(snapshot.seed(), time);
        float taper = ModelSwitchEffectTimeline.smoothstep(0.0f, 0.72f, t)
                * (1.0f - ModelSwitchEffectTimeline.smoothstep(0.72f, 1.0f, t));
        float width = snapshot.height() * 0.042f * taper * intensity;
        return new Section(point.x() * snapshot.radius(), point.y() * snapshot.height(), point.z() * snapshot.radius(),
                point.x() * width * 0.45f, width, point.z() * width * 0.45f, taper * intensity);
    }

    private static void strip(PoseStack.Pose pose, VertexConsumer consumer, Section from, Section to, int edge) {
        from.vertex(pose, consumer, edge);
        to.vertex(pose, consumer, edge);
        to.vertex(pose, consumer, edge + 1);
        from.vertex(pose, consumer, edge + 1);
    }

    private record Section(float x, float y, float z, float dx, float dy, float dz, float intensity) {
        void vertex(PoseStack.Pose pose, VertexConsumer consumer, int edge) {
            float offset = EDGE[edge];
            float white = intensity * BRIGHTNESS[edge];
            consumer.addVertex(pose, x + dx * offset, y + dy * offset, z + dz * offset)
                    .setColor(white, white, white, 1.0f);
        }
    }

    private static void drawMotes(ModelSwitchEffectSnapshot snapshot, Quaternionf orientation,
                                  PoseStack.Pose pose, VertexConsumer consumer) {
        Vector3f right = orientation.transform(new Vector3f(1, 0, 0));
        Vector3f up = orientation.transform(new Vector3f(0, 1, 0));
        Vector3f center = new Vector3f();
        for (int i = 0; i < ModelSwitchEffectTimeline.MOTE_COUNT; i++) {
            var mote = ModelSwitchEffectTimeline.mote(snapshot.seed(), i);
            float progress = mote.progress(snapshot.ageSeconds());
            float white = mote.intensity(progress);
            if (white <= 0.0f) continue;
            Point origin = ModelSwitchEffectTimeline.path(snapshot.seed(), mote.birth());
            float drift = progress * (2.0f - progress);
            float radius = snapshot.radius() * (1.0f + 0.19f * drift);
            float y = snapshot.height() * (origin.y() + mote.rise() * drift);
            pose.pose().transformPosition(origin.x() * radius, y, origin.z() * radius, center);
            float size = snapshot.height() * mote.size() * (1.0f - 0.55f * progress);
            // Two camera-facing halves share a bright center and fade to zero at the tips.
            halfDiamond(consumer, center, right, up, size, white);
            halfDiamond(consumer, center, right, up, -size, white);
        }
    }

    private static void halfDiamond(VertexConsumer consumer, Vector3f center, Vector3f right, Vector3f up,
                                    float size, float white) {
        tip(consumer, center, up, size);
        tip(consumer, center, right, -size * 0.56f);
        consumer.addVertex(center.x, center.y, center.z).setColor(white, white, white, 1.0f);
        tip(consumer, center, right, size * 0.56f);
    }

    private static void tip(VertexConsumer consumer, Vector3f center, Vector3f axis, float extent) {
        consumer.addVertex(center.x + axis.x * extent, center.y + axis.y * extent, center.z + axis.z * extent)
                .setColor(0.0f, 0.0f, 0.0f, 1.0f);
    }
}
