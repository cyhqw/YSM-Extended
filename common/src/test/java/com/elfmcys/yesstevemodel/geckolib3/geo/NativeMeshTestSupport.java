package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import org.mockito.MockMakers;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Records native callbacks without running them until the test's draw phase. */
public final class NativeMeshTestSupport {
    private NativeMeshTestSupport() {}

    public record Submission(PoseStack.Pose pose, RenderType type,
                             SubmitNodeCollector.CustomGeometryRenderer renderer) {}

    public static final class DeferredSubmissions {
        public final List<Submission> entries = new ArrayList<>();
        public final OrderedSubmitNodeCollector nodes = mock(OrderedSubmitNodeCollector.class,
                withSettings().mockMaker(MockMakers.PROXY));

        public DeferredSubmissions() {
            doAnswer(call -> {
                PoseStack source = call.getArgument(0);
                PoseStack snapshot = new PoseStack();
                snapshot.last().pose().set(source.last().pose());
                snapshot.last().normal().set(source.last().normal());
                entries.add(new Submission(snapshot.last(), call.getArgument(1), call.getArgument(2)));
                return null;
            }).when(nodes).submitCustomGeometry(any(), any(), any());
        }

        public List<RenderType> types() {
            return entries.stream().map(Submission::type).toList();
        }

        public void draw(Function<RenderType, VertexConsumer> buffers) {
            entries.forEach(entry -> entry.renderer().render(entry.pose(), buffers.apply(entry.type())));
        }

        public void reset() {
            entries.clear();
            clearInvocations(nodes);
        }
    }

    public record Vertex(float x, float y, float z, int color, float u, float v,
                         int overlay, int light, float nx, float ny, float nz) {}

    public static final class Collector implements VertexConsumer {
        public final List<Vertex> vertices;
        public long vertexCount;
        private float x, y, z, u, v;
        private int color, overlay, light;

        public Collector() { this(true); }
        public Collector(boolean record) { vertices = record ? new ArrayList<>() : null; }

        public void reset() {
            vertexCount = 0;
            if (vertices != null) vertices.clear();
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            this.x = x;
            this.y = y;
            this.z = z;
            return this;
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return setColor((a & 255) << 24 | (r & 255) << 16 | (g & 255) << 8 | b & 255);
        }

        @Override
        public VertexConsumer setColor(int color) { this.color = color; return this; }
        @Override
        public VertexConsumer setUv(float u, float v) { this.u = u; this.v = v; return this; }
        @Override
        public VertexConsumer setUv1(int u, int v) { overlay = u | v << 16; return this; }
        @Override
        public VertexConsumer setUv2(int u, int v) { light = u | v << 16; return this; }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            vertexCount++;
            if (vertices != null) vertices.add(new Vertex(this.x, this.y, this.z, color, u, v,
                    overlay, light, x, y, z));
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) { return this; }
    }

    public static void assertVertices(List<Vertex> expected, List<Vertex> actual) {
        assertEquals(expected.size(), actual.size(), "vertex count");
        for (int i = 0; i < expected.size(); i++) {
            Vertex left = expected.get(i), right = actual.get(i);
            String vertex = "vertex " + i;
            // Native extraction and submission split the affine transform; tolerate only float rounding.
            assertEquals(left.x(), right.x(), 0.00001f, vertex + " x");
            assertEquals(left.y(), right.y(), 0.00001f, vertex + " y");
            assertEquals(left.z(), right.z(), 0.00001f, vertex + " z");
            assertEquals(left.color(), right.color(), vertex + " color");
            assertEquals(left.u(), right.u(), vertex + " u");
            assertEquals(left.v(), right.v(), vertex + " v");
            assertEquals(left.overlay(), right.overlay(), vertex + " overlay");
            assertEquals(left.light(), right.light(), vertex + " light");
            assertEquals(left.nx(), right.nx(), 0.00001f, vertex + " nx");
            assertEquals(left.ny(), right.ny(), 0.00001f, vertex + " ny");
            assertEquals(left.nz(), right.nz(), 0.00001f, vertex + " nz");
        }
    }
}
