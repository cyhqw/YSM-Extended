package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Owned geometry: safe after an animation advances or its scratch lease is returned. */
public final class PreparedModelMesh {
    private static final int CHUNK_VERTICES = 4096;

    private final List<Chunk> chunks;
    private final int overlay;
    private final float red, green, blue, alpha;
    private final int vertexCount;

    private PreparedModelMesh(List<Chunk> chunks, int overlay, float red, float green, float blue, float alpha) {
        this.chunks = List.copyOf(chunks);
        this.overlay = overlay;
        this.red = red;
        this.green = green;
        this.blue = blue;
        this.alpha = alpha;
        this.vertexCount = chunks.stream().mapToInt(Chunk::count).reduce(0, Math::addExact);
    }

    static PreparedModelMesh copyOf(float[] vertices, int[] lights, boolean[] cullable, int count,
            int overlay, float red, float green, float blue, float alpha) {
        List<Chunk> chunks = count == 0 ? List.of() : List.of(new Chunk(
                Arrays.copyOf(vertices, count * 8), Arrays.copyOf(lights, count),
                Arrays.copyOf(cullable, (count + 3) / 4), count));
        return new PreparedModelMesh(chunks, overlay, red, green, blue, alpha);
    }

    public boolean isEmpty() {
        return vertexCount == 0;
    }

    static PreparedModelMesh copyNative(java.nio.ByteBuffer source, int start, int capacity, int count,
                                       int overlay, float r, float g, float b, float a) {
        if (count < 0 || count > capacity || count % 4 != 0) throw new IllegalArgumentException("Invalid native vertex count");
        float[] vertices = new float[Math.multiplyExact(count, 8)];
        int[] lights = new int[count];
        boolean[] cullable = new boolean[count / 4];
        com.elfmcys.yesstevemodel.client.nativecpu.NativeModelBridge.copyMesh(
                source, start, capacity, vertices, lights, cullable);
        return new PreparedModelMesh(count == 0 ? List.of() : List.of(new Chunk(vertices, lights, cullable, count)), overlay, r, g, b, a);
    }

    public int vertexCount() {
        return vertexCount;
    }

    /** Applies the submission pose once, not once per alpha pass or deferred callback. */
    PreparedModelMesh transformed(PoseStack.Pose pose, Matrix4fc projection, boolean disableCulling) {
        Builder result = new Builder(vertexCount, overlay, red, green, blue, alpha);
        Matrix4f projectedPose = projection == null ? null : new Matrix4f(projection).mul(pose.pose());
        Vector4f p1 = new Vector4f(), p2 = new Vector4f(), p3 = new Vector4f(), position = new Vector4f();
        Vector3f normal = new Vector3f();
        for (Chunk chunk : chunks) {
            int count = Math.min(chunk.count, chunk.lights.length);
            for (int quad = 0; quad < (count + 3) / 4; quad++) {
                int first = quad * 4;
                int offset = first * 8;
                if (chunk.cullable[quad] && !disableCulling && projectedPose != null) {
                    project(p1, chunk.vertices, offset, projectedPose);
                    project(p2, chunk.vertices, offset + 8, projectedPose);
                    project(p3, chunk.vertices, offset + 16, projectedPose);
                    float determinant = p1.x * (p2.y * p3.w - p3.y * p2.w)
                            - p2.x * (p1.y * p3.w - p3.y * p1.w)
                            + p3.x * (p1.y * p2.w - p2.y * p1.w);
                    if (determinant <= 0.0f) continue;
                }
                for (int vertex = first; vertex < Math.min(first + 4, count); vertex++, offset += 8) {
                    project(position, chunk.vertices, offset, pose.pose());
                    normal.set(chunk.vertices[offset + 5], chunk.vertices[offset + 6], chunk.vertices[offset + 7])
                            .mul(pose.normal()).normalize();
                    result.vertex(position.x, position.y, position.z,
                            chunk.vertices[offset + 3], chunk.vertices[offset + 4], chunk.lights[vertex],
                            normal.x, normal.y, normal.z, false);
                }
            }
        }
        return result.build();
    }

    private static void project(Vector4f result, float[] vertices, int offset, Matrix4fc transform) {
        result.set(vertices[offset], vertices[offset + 1], vertices[offset + 2], 1.0f).mul(transform);
    }

    public void emit(VertexConsumer consumer) {
        emit(consumer, red, green, blue, alpha);
    }

    void emitOutline(VertexConsumer consumer, int argb) {
        emit(consumer, ((argb >>> 16) & 255) / 255.0f, ((argb >>> 8) & 255) / 255.0f,
                (argb & 255) / 255.0f, ((argb >>> 24) & 255) / 255.0f);
    }

    private void emit(VertexConsumer consumer, float r, float g, float b, float a) {
        for (Chunk chunk : chunks) {
            int count = Math.min(chunk.count, chunk.lights.length);
            for (int vertex = 0, offset = 0; vertex < count; vertex++, offset += 8) {
                consumer.addVertex(chunk.vertices[offset], chunk.vertices[offset + 1], chunk.vertices[offset + 2])
                        .setColor(r, g, b, a).setUv(chunk.vertices[offset + 3], chunk.vertices[offset + 4])
                        .setOverlay(overlay).setLight(chunk.lights[vertex])
                        .setNormal(chunk.vertices[offset + 5], chunk.vertices[offset + 6], chunk.vertices[offset + 7]);
            }
        }
    }

    private record Chunk(float[] vertices, int[] lights, boolean[] cullable, int count) {}

    /** Oversized models use owned chunks instead of growing the retained scratch pool. */
    static final class Builder implements JavaModelRenderer.VertexSink {
        private final List<Chunk> chunks = new ArrayList<>();
        private final int overlay;
        private final float red, green, blue, alpha;
        private float[] vertices;
        private int[] lights;
        private boolean[] cullable;
        private int count;
        private long remainingCapacity;
        private boolean built;

        Builder(long maximumVertices, int overlay, float red, float green, float blue, float alpha) {
            if (maximumVertices < 0) throw new IllegalArgumentException("Negative vertex capacity");
            this.remainingCapacity = maximumVertices;
            this.overlay = overlay;
            this.red = red;
            this.green = green;
            this.blue = blue;
            this.alpha = alpha;
        }

        @Override
        public void vertex(float x, float y, float z, float u, float v, int light,
                float nx, float ny, float nz, boolean cull) {
            if (vertices == null) {
                if (built) throw new IllegalStateException("Mesh builder already frozen");
                if (remainingCapacity == 0) throw new IllegalStateException("Vertex capacity exceeded");
                int capacity = (int) Math.min(CHUNK_VERTICES, remainingCapacity);
                vertices = new float[capacity * 8];
                lights = new int[capacity];
                cullable = new boolean[(capacity + 3) / 4];
                remainingCapacity -= capacity;
            }
            int offset = count * 8;
            vertices[offset] = x;
            vertices[offset + 1] = y;
            vertices[offset + 2] = z;
            vertices[offset + 3] = u;
            vertices[offset + 4] = v;
            vertices[offset + 5] = nx;
            vertices[offset + 6] = ny;
            vertices[offset + 7] = nz;
            cullable[count / 4] = cull;
            lights[count++] = light;
            if (count == lights.length) {
                chunks.add(new Chunk(vertices, lights, cullable, count));
                vertices = null;
                lights = null;
                cullable = null;
                count = 0;
            }
        }

        PreparedModelMesh build() {
            if (built) throw new IllegalStateException("Mesh builder already frozen");
            built = true;
            if (count > 0) {
                // Transfer the owned arrays and their valid length; deferred draws never see a reused buffer.
                chunks.add(new Chunk(vertices, lights, cullable, count));
                vertices = null;
                lights = null;
                cullable = null;
                count = 0;
            }
            return new PreparedModelMesh(chunks, overlay, red, green, blue, alpha);
        }
    }
}
