package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.client.nativecpu.NativeGeometry;
import com.elfmcys.yesstevemodel.client.nativecpu.NativeModelBridge;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.util.LightCoordsUtil;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/** One native call per part; the returned mesh owns a bulk copy of the reusable output. */
final class RustMeshRenderer {
    private static final List<Scratch> POOL = new ArrayList<>();
    private static long retained;
    private static final long MAX_BYTES = 32L * 1024 * 1024;

    static PreparedModelMesh prepare(PoseStack.Pose pose, NativeGeometry geometry, float[] params, float[] states,
                                    int part, int light, int overlay, float r, float g, float b, float a) {
        int bones = geometry.bones(), vertices = geometry.vertices();
        if (params.length < bones * 12) throw new IllegalArgumentException("Incomplete bone parameters");
        int inputBytes = Math.toIntExact(100L + bones * 64L);
        int outputBytes = Math.toIntExact(bones * 88L + vertices * 36L + vertices / 4L);
        try (Scratch scratch = acquire(inputBytes, outputBytes)) {
            ByteBuffer input = scratch.input;
            input.clear();
            pose.pose().get(0, input);
            pose.normal().get(64, input);
            input.position(100);
            input.asFloatBuffer().put(params, 0, bones * 12);
            input.position(100 + bones * 48);
            for (int i = 0; i < bones * 4; i++) input.putFloat(states != null && i < states.length ? states[i] : 0);
            int count = NativeModelBridge.prepareMesh(geometry.buffer(), input, scratch.output, part, light, LightCoordsUtil.FULL_BRIGHT);
            if (states != null) {
                scratch.output.position(bones * 72);
                int stateCount = Math.min(bones * 4, states.length);
                // Java updates a locator only when all three coordinates fit in its state slot.
                if (stateCount % 4 < 3) stateCount -= stateCount % 4;
                scratch.output.asFloatBuffer().get(states, 0, stateCount);
            }
            return PreparedModelMesh.copyNative(scratch.output, bones * 88, vertices, count, overlay, r, g, b, a);
        }
    }

    private static synchronized Scratch acquire(int input, int output) {
        for (Scratch candidate : POOL) {
            if (!candidate.inUse && candidate.input.capacity() >= input && candidate.output.capacity() >= output) {
                candidate.inUse = true;
                return candidate;
            }
        }
        long needed = (long) input + output;
        for (int i = POOL.size() - 1; retained + needed > MAX_BYTES && i >= 0; i--) {
            Scratch candidate = POOL.get(i);
            if (!candidate.inUse) {
                retained -= candidate.bytes();
                POOL.remove(i);
            }
        }
        Scratch created = new Scratch(input, output);
        if (needed <= MAX_BYTES - retained) {
            POOL.add(created);
            retained += needed;
        }
        return created;
    }

    private static final class Scratch implements AutoCloseable {
        final ByteBuffer input, output;
        boolean inUse = true;
        Scratch(int input, int output) {
            this.input = ByteBuffer.allocateDirect(input).order(ByteOrder.LITTLE_ENDIAN);
            this.output = ByteBuffer.allocateDirect(output).order(ByteOrder.LITTLE_ENDIAN);
        }
        long bytes() { return (long) input.capacity() + output.capacity(); }
        public void close() { synchronized (RustMeshRenderer.class) { inUse = false; } }
    }
}
