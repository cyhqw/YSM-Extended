package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.client.texture.TextureAlpha;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix3f;
import org.joml.Matrix3fc;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/** Owned geometry: safe after an animation advances or its scratch lease is returned. */
public final class PreparedModelMesh {
    private static final int CULLABLE = 1;
    // Limit unused tail capacity in each retained draw to less than 25 KiB.
    private static final int CHUNK_VERTICES = 1024;
    private static final int VERTEX_FLOATS = 5;
    private static final int NORMAL_OFFSET = 4 * VERTEX_FLOATS;
    private static final int QUAD_FLOATS = NORMAL_OFFSET + 3;

    private final List<Chunk> chunks;
    private final int overlay;
    private final float red, green, blue, alpha;
    private final int vertexCount;
    private final int alphaPasses;
    private final boolean sharedFaces;
    private volatile Bounds bounds;

    private PreparedModelMesh(List<Chunk> chunks, int overlay, float red, float green, float blue, float alpha,
            int alphaPasses, boolean sharedFaces) {
        this.chunks = List.copyOf(chunks);
        this.overlay = overlay;
        this.red = red;
        this.green = green;
        this.blue = blue;
        this.alpha = alpha;
        this.alphaPasses = alphaPasses;
        this.sharedFaces = sharedFaces;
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

    /** Model-space bounds of the frozen vertices, computed on first use and cached. */
    public Bounds bounds() {
        Bounds result = bounds;
        if (result == null) {
            result = Bounds.of(chunks);
            bounds = result;
        }
        return result;
    }

    boolean hasSharedFaces() {
        return sharedFaces;
    }

    int alphaPasses() {
        return alphaPasses;
    }

    /** Captures the matrices that belong to this submission before the host reuses its pose stack. */
    record SubmissionPose(Matrix4fc position, Matrix3fc normal, Matrix4fc projected) {
        static SubmissionPose capture(PoseStack.Pose pose, Matrix4fc projection, boolean disableCulling) {
            Matrix4f position = new Matrix4f(pose.pose());
            Matrix4f projected = disableCulling || projection == null ? null : new Matrix4f(projection).mul(position);
            return new SubmissionPose(position, new Matrix3f(pose.normal()), projected);
        }
    }

    PreparedModelMesh transformed(SubmissionPose pose) {
        Builder result = new Builder(vertexCount, overlay, red, green, blue, alpha);
        transform(pose, 0, result);
        return result.build();
    }

    void emitTransformed(VertexConsumer consumer, SubmissionPose pose, int pass) {
        transform(pose, pass, (x, y, z, u, v, light, nx, ny, nz, flags) -> consumer.addVertex(x, y, z)
                .setColor(red, green, blue, alpha).setUv(u, v).setOverlay(overlay).setLight(light).setNormal(nx, ny, nz));
    }

    private void transform(SubmissionPose pose, int pass, JavaModelRenderer.VertexSink sink) {
        Matrix4fc projectedPose = pose.projected();
        Vector4f p1 = new Vector4f(), p2 = new Vector4f(), p3 = new Vector4f(), position = new Vector4f();
        Vector3f normal = new Vector3f();
        for (Chunk chunk : chunks) {
            for (int quad = 0, base = 0; quad < chunk.count / 4; quad++, base += QUAD_FLOATS) {
                int flags = chunk.flags[quad];
                if (pass != 0 && (flags & pass) == 0) continue;
                if ((flags & CULLABLE) != 0 && projectedPose != null) {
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
                    project(position, chunk.vertices, offset, pose.position());
                    sink.vertex(position.x, position.y, position.z,
                            chunk.vertices[offset + 3], chunk.vertices[offset + 4], chunk.lights[quad],
                            normal.x, normal.y, normal.z, flags & TextureAlpha.BOTH_PASSES);
                }
            }
        }
    }

    private static void project(Vector4f result, float[] vertices, int offset, Matrix4fc transform) {
        result.set(vertices[offset], vertices[offset + 1], vertices[offset + 2], 1.0f).mul(transform);
    }

    public void emit(VertexConsumer consumer) {
        emitPass(consumer, 0);
    }

    void emitPass(VertexConsumer consumer, int pass) {
        emit(consumer, red, green, blue, alpha, pass);
    }

    void emitOutline(VertexConsumer consumer, int argb) {
        emit(consumer, ((argb >>> 16) & 255) / 255.0f, ((argb >>> 8) & 255) / 255.0f,
                (argb & 255) / 255.0f, ((argb >>> 24) & 255) / 255.0f, 0);
    }

    private void emit(VertexConsumer consumer, float r, float g, float b, float a, int pass) {
        for (Chunk chunk : chunks) {
            for (int quad = 0, base = 0; quad < chunk.count / 4; quad++, base += QUAD_FLOATS) {
                if (pass != 0 && (chunk.flags[quad] & pass) == 0) continue;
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

    static int quadFlags(boolean cullable, int passes) {
        return cullable ? passes | CULLABLE : passes;
    }

    private record Chunk(float[] vertices, int[] lights, byte[] flags, int count) {}

    public record Bounds(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
        private static final Bounds EMPTY = new Bounds(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);

        private static Bounds of(List<Chunk> chunks) {
            float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
            float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
            for (Chunk chunk : chunks) {
                float[] vertices = chunk.vertices();
                for (int quad = 0, base = 0; quad < chunk.count() / 4; quad++, base += QUAD_FLOATS) {
                    for (int corner = 0; corner < 4; corner++) {
                        int offset = base + corner * VERTEX_FLOATS;
                        float x = vertices[offset], y = vertices[offset + 1], z = vertices[offset + 2];
                        minX = Math.min(minX, x);
                        minY = Math.min(minY, y);
                        minZ = Math.min(minZ, z);
                        maxX = Math.max(maxX, x);
                        maxY = Math.max(maxY, y);
                        maxZ = Math.max(maxZ, z);
                    }
                }
            }
            if (!Float.isFinite(minX) || !Float.isFinite(maxX)) return EMPTY;
            return new Bounds(minX, minY, minZ, maxX, maxY, maxZ);
        }

        public boolean isValid() {
            return Float.isFinite(minX) && Float.isFinite(minY) && Float.isFinite(minZ)
                    && Float.isFinite(maxX) && Float.isFinite(maxY) && Float.isFinite(maxZ)
                    && maxX >= minX && maxY >= minY && maxZ >= minZ;
        }

        public float centerX() {
            return (minX + maxX) * 0.5f;
        }

        public float centerZ() {
            return (minZ + maxZ) * 0.5f;
        }

        public float height() {
            return maxY - minY;
        }

        public float horizontalRadius() {
            float centerX = centerX(), centerZ = centerZ();
            float dx = (maxX - minX) * 0.5f, dz = (maxZ - minZ) * 0.5f;
            return (float) Math.sqrt(dx * dx + dz * dz);
        }
    }

    static final class Builder implements JavaModelRenderer.VertexSink {
        private final List<Chunk> chunks = new ArrayList<>();
        private final int overlay;
        private final float red, green, blue, alpha;
        private float[] vertices;
        private int[] lights;
        private byte[] flags;
        private int alphaPasses;
        private boolean sharedFaces;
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
                float nx, float ny, float nz, int quadFlags) {
            if (vertices == null) {
                if (built) throw new IllegalStateException("Mesh builder already frozen");
                if (remainingCapacity == 0) throw new IllegalStateException("Vertex capacity exceeded");
                int capacity = (int) Math.min(chunkCapacity, remainingCapacity);
                chunkCapacity = Math.min(chunkCapacity * 2, CHUNK_VERTICES);
                int quads = capacity / 4;
                vertices = new float[quads * QUAD_FLOATS];
                lights = new int[quads];
                flags = new byte[quads];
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
                flags[quad] = (byte) quadFlags;
                int passes = quadFlags & TextureAlpha.BOTH_PASSES;
                alphaPasses |= passes;
                sharedFaces |= passes == TextureAlpha.BOTH_PASSES;
                lights[quad] = light;
            }
            if (++count == lights.length * 4) {
                chunks.add(new Chunk(vertices, lights, flags, count));
                vertices = null;
                lights = null;
                flags = null;
                count = 0;
            }
        }

        PreparedModelMesh build() {
            if (built) throw new IllegalStateException("Mesh builder already frozen");
            if (count % 4 != 0) throw new IllegalStateException("Incomplete mesh quad");
            built = true;
            if (count > 0) {
                // Transfer the owned arrays and their valid length; deferred draws never see a reused buffer.
                chunks.add(new Chunk(vertices, lights, flags, count));
                vertices = null;
                lights = null;
                flags = null;
                count = 0;
            }
            return new PreparedModelMesh(chunks, overlay, red, green, blue, alpha, alphaPasses, sharedFaces);
        }
    }
}
