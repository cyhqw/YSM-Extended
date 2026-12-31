package com.elfmcys.yesstevemodel.geckolib3.geo;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Bounded, nestable scratch leases. No entity/model references survive a draw. */
final class MeshRenderScratch implements AutoCloseable {
    static final long MAX_BYTES = 32L * 1024 * 1024;
    private static final int RETAINED_COMPONENTS = 8192;
    private static final float[] EMPTY = new float[0];
    private static final List<MeshRenderScratch> POOL = new ArrayList<>();
    private static long retainedBytes;

    final Matrix4f identity = new Matrix4f();
    final Matrix4f globalBone = new Matrix4f();
    final Matrix4f projectedBone = new Matrix4f();
    final Matrix3f localNormal = new Matrix3f();
    final Matrix3f globalNormal = new Matrix3f();
    private final Vector4f position = new Vector4f();
    private float[] transformed = EMPTY, projected = EMPTY;
    final Vector3f normal = new Vector3f();
    final Matrix4f[] matrices, resolved;
    final int[] ancestors;
    final boolean[] visible, childrenVisible;
    private final long bytes;
    private final boolean pooled;
    private boolean inUse;

    private MeshRenderScratch(int bones, boolean pooled) {
        this.pooled = pooled;
        this.bytes = bytesFor(bones);
        matrices = new Matrix4f[bones];
        ancestors = new int[bones];
        for (int i = 0; i < bones; i++) matrices[i] = new Matrix4f();
        resolved = new Matrix4f[bones];
        visible = new boolean[bones];
        childrenVisible = new boolean[bones];
    }

    // Includes conservative object/array overhead as well as every retained primitive element.
    private static long bytesFor(int bones) {
        return 1024L + bones * 172L + 2L * RETAINED_COMPONENTS * Float.BYTES;
    }

    static synchronized MeshRenderScratch acquire(int bones) {
        long needed = bytesFor(bones);
        if (needed > MAX_BYTES) return new MeshRenderScratch(bones, false);
        MeshRenderScratch best = null;
        for (MeshRenderScratch candidate : POOL) {
            if (!candidate.inUse && candidate.matrices.length >= bones
                    && (best == null || candidate.bytes < best.bytes)) best = candidate;
        }
        if (best == null) {
            for (int i = POOL.size() - 1; retainedBytes + needed > MAX_BYTES && i >= 0; i--) {
                MeshRenderScratch candidate = POOL.get(i);
                if (!candidate.inUse) {
                    retainedBytes -= candidate.bytes;
                    POOL.remove(i);
                }
            }
            if (retainedBytes + needed > MAX_BYTES) return new MeshRenderScratch(bones, false);
            best = new MeshRenderScratch(bones, true);
            POOL.add(best);
            retainedBytes += best.bytes;
        }
        best.inUse = true;
        Arrays.fill(best.resolved, 0, bones, null);
        return best;
    }

    float[] transform(float[] points, Matrix4fc pose) {
        if (transformed.length < points.length) transformed = new float[points.length];
        transformInto(points, pose, transformed);
        return transformed;
    }

    void transformInto(float[] points, Matrix4fc pose, float[] target) {
        for (int i = 0; i < points.length; i += 3) {
            position.set(points[i], points[i + 1], points[i + 2], 1f).mul(pose);
            target[i] = position.x;
            target[i + 1] = position.y;
            target[i + 2] = position.z;
        }
    }

    // Culling uses homogeneous x, y, w. Keep the same stride as the original xyz triples.
    float[] project(float[] points, Matrix4fc projection) {
        if (projected.length < points.length) projected = new float[points.length];
        for (int i = 0; i < points.length; i += 3) {
            position.set(points[i], points[i + 1], points[i + 2], 1f).mul(projection);
            projected[i] = position.x;
            projected[i + 1] = position.y;
            projected[i + 2] = position.w;
        }
        return projected;
    }

    @Override
    public void close() {
        if (!pooled) return;
        if (transformed.length > RETAINED_COMPONENTS) transformed = EMPTY;
        if (projected.length > RETAINED_COMPONENTS) projected = EMPTY;
        synchronized (MeshRenderScratch.class) {
            inUse = false;
        }
    }
}
