package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Bounded, nestable scratch leases. No entity/model references survive a draw. */
final class MeshRenderScratch implements AutoCloseable, JavaModelRenderer.VertexSink {
    static final long MAX_BYTES = 32L * 1024 * 1024;
    private static final List<MeshRenderScratch> POOL = new ArrayList<>();
    private static long retainedBytes;

    final Matrix4f identity = new Matrix4f();
    final Matrix4f globalBone = new Matrix4f();
    final Matrix4f projectedBone = new Matrix4f();
    final Matrix3f localNormal = new Matrix3f();
    final Matrix3f globalNormal = new Matrix3f();
    final Vector4f p1 = new Vector4f(), p2 = new Vector4f(), p3 = new Vector4f();
    final Vector4f position = new Vector4f();
    final Vector3f normal = new Vector3f();
    final Matrix4f[] matrices;
    final boolean[] calculated, visible, childrenVisible;
    private final float[] vertices;
    private final int[] lights;
    private final boolean[] cullable;
    private final long bytes;
    private final boolean pooled;
    private boolean inUse;
    private int vertexCount;

    private MeshRenderScratch(int bones, int vertices, boolean pooled) {
        this.pooled = pooled;
        this.bytes = bytesFor(bones, vertices);
        matrices = new Matrix4f[bones];
        for (int i = 0; i < bones; i++) matrices[i] = new Matrix4f();
        calculated = new boolean[bones];
        visible = new boolean[bones];
        childrenVisible = new boolean[bones];
        this.vertices = new float[vertices * 8];
        lights = new int[vertices];
        cullable = new boolean[(vertices + 3) / 4];
    }

    // Includes conservative object/array overhead as well as every retained primitive element.
    static long bytesFor(int bones, int vertices) {
        return 1024L + Math.max(0, bones) * 160L + Math.max(0, vertices) * 36L
                + (Math.max(0, vertices) + 3L) / 4L;
    }

    static synchronized MeshRenderScratch acquire(int bones, int vertices) {
        if (bones < 0 || vertices < 0 || bytesFor(bones, vertices) > MAX_BYTES) return null;
        MeshRenderScratch best = null;
        for (MeshRenderScratch candidate : POOL) {
            if (!candidate.inUse && candidate.matrices.length >= bones && candidate.lights.length >= vertices
                    && (best == null || candidate.bytes < best.bytes)) best = candidate;
        }
        if (best == null) {
            long needed = bytesFor(bones, vertices);
            for (int i = POOL.size() - 1; retainedBytes + needed > MAX_BYTES && i >= 0; i--) {
                MeshRenderScratch candidate = POOL.get(i);
                if (!candidate.inUse) {
                    retainedBytes -= candidate.bytes;
                    POOL.remove(i);
                }
            }
            if (retainedBytes + needed > MAX_BYTES) return null;
            best = new MeshRenderScratch(bones, vertices, true);
            POOL.add(best);
            retainedBytes += best.bytes;
        }
        best.inUse = true;
        best.reset();
        return best;
    }

    /** Oversized/nested draws retain the original transient Java fallback, without caching it. */
    static MeshRenderScratch transientMatrices(int bones) {
        return new MeshRenderScratch(bones, 0, false);
    }

    private void reset() {
        Arrays.fill(calculated, false);
        identity.identity();
        vertexCount = 0;
    }

    void vertex(float x, float y, float z, float u, float v, int light, float nx, float ny, float nz) {
        vertex(x, y, z, u, v, light, nx, ny, nz, false);
    }

    @Override
    public void vertex(float x, float y, float z, float u, float v, int light,
            float nx, float ny, float nz, boolean cull) {
        int offset = vertexCount * 8;
        vertices[offset] = x;
        vertices[offset + 1] = y;
        vertices[offset + 2] = z;
        vertices[offset + 3] = u;
        vertices[offset + 4] = v;
        vertices[offset + 5] = nx;
        vertices[offset + 6] = ny;
        vertices[offset + 7] = nz;
        cullable[vertexCount / 4] = cull;
        lights[vertexCount++] = light;
    }

    PreparedModelMesh freeze(int overlay, float r, float g, float b, float a) {
        return PreparedModelMesh.copyOf(vertices, lights, cullable, vertexCount, overlay, r, g, b, a);
    }

    void emit(VertexConsumer consumer, int overlay, float r, float g, float b, float a) {
        for (int i = 0, offset = 0; i < vertexCount; i++, offset += 8) {
            consumer.addVertex(vertices[offset], vertices[offset + 1], vertices[offset + 2])
                    .setColor(r, g, b, a).setUv(vertices[offset + 3], vertices[offset + 4])
                    .setOverlay(overlay).setLight(lights[i])
                    .setNormal(vertices[offset + 5], vertices[offset + 6], vertices[offset + 7]);
        }
    }

    @Override
    public void close() {
        if (!pooled) return;
        synchronized (MeshRenderScratch.class) {
            inUse = false;
        }
    }
}
