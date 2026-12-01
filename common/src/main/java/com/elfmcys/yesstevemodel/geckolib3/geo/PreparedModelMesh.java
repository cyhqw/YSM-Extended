package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/** Owned geometry: safe after an animation advances or its scratch lease is returned. */
public final class PreparedModelMesh {
    private static final int CHUNK_VERTICES = 4096;
    private static final int VERTEX_FLOATS = 5;
    private static final int NORMAL_OFFSET = 4 * VERTEX_FLOATS;
    private static final int QUAD_FLOATS = NORMAL_OFFSET + 3;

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
        int count = 0;
        for (Chunk chunk : chunks) count = Math.addExact(count, chunk.count);
        this.vertexCount = count;
    }

    public boolean isEmpty() {
        return vertexCount == 0;
    }

    public int vertexCount() {
        return vertexCount;
    }

    /** Applies the submission pose once, not once per alpha pass or deferred callback. */
    PreparedModelMesh transformed(PoseStack.Pose pose, Matrix4fc projection, boolean disableCulling) {
        Builder result = new Builder(vertexCount, overlay, red, green, blue, alpha);
        Matrix4f projectedPose = disableCulling || projection == null ? null : new Matrix4f(projection).mul(pose.pose());
        Vector4f p1 = new Vector4f(), p2 = new Vector4f(), p3 = new Vector4f(), position = new Vector4f();
        Vector3f normal = new Vector3f();
        for (Chunk chunk : chunks) {
            for (int quad = 0, base = 0; quad < chunk.count / 4; quad++, base += QUAD_FLOATS) {
                if (chunk.cullable[quad] && projectedPose != null) {
                    project(p1, chunk.vertices, base, projectedPose);
                    project(p2, chunk.vertices, base + VERTEX_FLOATS, projectedPose);
                    project(p3, chunk.vertices, base + 2 * VERTEX_FLOATS, projectedPose);
                    float determinant = p1.x * (p2.y * p3.w - p3.y * p2.w)
                            - p2.x * (p1.y * p3.w - p3.y * p1.w)
                            + p3.x * (p1.y * p2.w - p2.y * p1.w);
                    if (determinant <= 0.0f) continue;
                }
                int normalOffset = base + NORMAL_OFFSET;
                normal.set(chunk.vertices[normalOffset], chunk.vertices[normalOffset + 1], chunk.vertices[normalOffset + 2])
                        .mul(pose.normal()).normalize();
                for (int offset = base; offset < normalOffset; offset += VERTEX_FLOATS) {
                    project(position, chunk.vertices, offset, pose.pose());
                    result.vertex(position.x, position.y, position.z,
                            chunk.vertices[offset + 3], chunk.vertices[offset + 4], chunk.lights[quad],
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
            for (int quad = 0, base = 0; quad < chunk.count / 4; quad++, base += QUAD_FLOATS) {
                int normal = base + NORMAL_OFFSET;
                for (int offset = base; offset < normal; offset += VERTEX_FLOATS) {
                    consumer.addVertex(chunk.vertices[offset], chunk.vertices[offset + 1], chunk.vertices[offset + 2])
                            .setColor(r, g, b, a).setUv(chunk.vertices[offset + 3], chunk.vertices[offset + 4])
                            .setOverlay(overlay).setLight(chunk.lights[quad])
                            .setNormal(chunk.vertices[normal], chunk.vertices[normal + 1], chunk.vertices[normal + 2]);
                }
            }
        }
    }

    private record Chunk(float[] vertices, int[] lights, boolean[] cullable, int count) {}

    static final class Builder implements JavaModelRenderer.VertexSink {
        private final List<Chunk> chunks = new ArrayList<>();
        private final int overlay;
        private final float red, green, blue, alpha;
        private float[] vertices;
        private int[] lights;
        private boolean[] cullable;
        private int count;
        private long remainingCapacity;
        private int chunkCapacity = CHUNK_VERTICES;
        private boolean built;

        Builder(int overlay, float red, float green, float blue, float alpha) {
            this(Integer.MAX_VALUE & ~3, overlay, red, green, blue, alpha);
            chunkCapacity = 64;
        }

        Builder(long maximumVertices, int overlay, float red, float green, float blue, float alpha) {
            if (maximumVertices < 0 || maximumVertices % 4 != 0) throw new IllegalArgumentException("Invalid quad capacity");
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
                int capacity = (int) Math.min(chunkCapacity, remainingCapacity);
                chunkCapacity = Math.min(chunkCapacity * 2, CHUNK_VERTICES);
                int quads = capacity / 4;
                vertices = new float[quads * QUAD_FLOATS];
                lights = new int[quads];
                cullable = new boolean[quads];
                remainingCapacity -= capacity;
            }
            int quad = count / 4, corner = count % 4;
            int base = quad * QUAD_FLOATS;
            int offset = base + corner * VERTEX_FLOATS;
            vertices[offset] = x;
            vertices[offset + 1] = y;
            vertices[offset + 2] = z;
            vertices[offset + 3] = u;
            vertices[offset + 4] = v;
            if (corner == 0) {
                vertices[base + NORMAL_OFFSET] = nx;
                vertices[base + NORMAL_OFFSET + 1] = ny;
                vertices[base + NORMAL_OFFSET + 2] = nz;
                cullable[quad] = cull;
                lights[quad] = light;
            }
            if (++count == lights.length * 4) {
                chunks.add(new Chunk(vertices, lights, cullable, count));
                vertices = null;
                lights = null;
                cullable = null;
                count = 0;
            }
        }

        PreparedModelMesh build() {
            if (built) throw new IllegalStateException("Mesh builder already frozen");
            if (count % 4 != 0) throw new IllegalStateException("Incomplete mesh quad");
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
