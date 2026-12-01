package com.elfmcys.yesstevemodel.geckolib3.geo;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Bounded, nestable scratch leases. No entity/model references survive a draw. */
final class MeshRenderScratch implements AutoCloseable {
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
    final int[] ancestors;
    final boolean[] calculated, visible, childrenVisible;
    private final long bytes;
    private final boolean pooled;
    private boolean inUse;

    private MeshRenderScratch(int bones, boolean pooled) {
        this.pooled = pooled;
        this.bytes = bytesFor(bones);
        matrices = new Matrix4f[bones];
        ancestors = new int[bones];
        for (int i = 0; i < bones; i++) matrices[i] = new Matrix4f();
        calculated = new boolean[bones];
        visible = new boolean[bones];
        childrenVisible = new boolean[bones];
    }

    // Includes conservative object/array overhead as well as every retained primitive element.
    private static long bytesFor(int bones) {
        return 1024L + bones * 164L;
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
        Arrays.fill(best.calculated, 0, bones, false);
        return best;
    }

    @Override
    public void close() {
        if (!pooled) return;
        synchronized (MeshRenderScratch.class) {
            inUse = false;
        }
    }
}
