package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.client.texture.TextureAlpha;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.device.GpuOutOfMemoryException;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Static quad data in model space. A batch only numbers bones that actually have geometry. */
final class GpuSkinMesh implements AutoCloseable {
    static final int BATCH_SIZE = 128;
    private static final int VERTEX_BYTES = 36;
    private static final int CULLABLE = 1 << 16;

    private static long allocatedBytes;

    static long allocatedBytes() {
        return allocatedBytes;
    }

    record Key(GeoModel.BakedMesh mesh, int textureIndex) {
        long vertexBytes() {
            long faces = 0;
            for (BakedGeometry geometry : mesh.bones) {
                if (textureIndex < 0) {
                    faces += geometry.faceCount();
                    continue;
                }
                // Only faces sampling both alpha classes appear in both ranges.
                for (int offset : geometry.alphaOffsets) faces += Integer.bitCount(mesh.alphaPasses(offset, textureIndex));
            }
            return faces * 4 * VERTEX_BYTES;
        }
    }
    record Range(int baseVertex, int indexCount) {}
    record Batch(int[] bones, Range opaque, Range transparent) {
        boolean visible(SkinPose skin) {
            for (int index : bones) {
                if (skin.bone(index) != null) return true;
            }
            return false;
        }
    }

    final GpuBuffer vertices;
    final List<Batch> batches;
    long lastUsed;

    private GpuSkinMesh(GpuBuffer vertices, List<Batch> batches) {
        allocatedBytes += vertices.size();
        this.vertices = vertices;
        this.batches = batches;
    }

    static GpuSkinMesh upload(Key key, int bytes) {
        int[] indices = new int[key.mesh.bones.size()];
        int count = 0;
        for (int i = 0; i < indices.length; i++) {
            BakedGeometry geometry = key.mesh.bones.get(i);
            if (geometry.faceCount() == 0) continue;
            indices[count++] = i;
        }
        boolean split = key.textureIndex >= 0;
        ByteBuffer data = MemoryUtil.memByteBufferSafe(MemoryUtil.nmemAlloc(bytes), bytes);
        if (data == null) throw new GpuOutOfMemoryException("Could not allocate the YSM mesh staging buffer");
        try {
            List<Batch> batches = new ArrayList<>();
            int maxIndices = 0;
            for (int first = 0; first < count; first += BATCH_SIZE) {
                int[] bones = Arrays.copyOfRange(indices, first, Math.min(first + BATCH_SIZE, count));
                Range opaque = append(data, key, bones, split ? TextureAlpha.OPAQUE_PASS : 0);
                Range transparent = split ? append(data, key, bones, TextureAlpha.TRANSPARENT_PASS) : opaque;
                maxIndices = Math.max(maxIndices, Math.max(opaque.indexCount, transparent.indexCount));
                if (opaque.indexCount != 0 || transparent.indexCount != 0) batches.add(new Batch(bones, opaque, transparent));
            }
            // Allocate outside the render pass. The shared buffer can grow again before execution.
            RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS).getBuffer(maxIndices);
            var device = RenderSystem.getDevice();
            var vertices = device.createBuffer(() -> "YSM static model", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, bytes);
            try {
                device.createCommandEncoder().writeToBuffer(vertices.slice(), data.flip());
                return new GpuSkinMesh(vertices, batches);
            } catch (RuntimeException | Error failure) {
                // A staging allocation can fail after the destination buffer has been created.
                vertices.close();
                throw failure;
            }
        } finally {
            MemoryUtil.memFree(data);
        }
    }

    private static Range append(ByteBuffer data, Key key, int[] bones, int pass) {
        int first = data.position() / VERTEX_BYTES;
        for (int slot = 0; slot < bones.length; slot++) {
            BakedGeometry geometry = key.mesh.bones.get(bones[slot]);
            for (int face = 0; face < geometry.faceCount(); face++) {
                if (pass != 0 && (key.mesh.alphaPasses(geometry.alphaOffsets[face], key.textureIndex) & pass) == 0) continue;
                int flags = (geometry.flags[face] & BakedGeometry.CULLABLE) != 0 ? slot | CULLABLE : slot;
                int normal = face * 3;
                for (int corner = face * 4; corner < face * 4 + 4; corner++) {
                    int point = geometry.corners[corner];
                    data.putFloat(geometry.positions[point]).putFloat(geometry.positions[point + 1]).putFloat(geometry.positions[point + 2]);
                    data.putFloat(geometry.uvs[corner * 2]).putFloat(geometry.uvs[corner * 2 + 1]);
                    data.putFloat(geometry.normals[normal]).putFloat(geometry.normals[normal + 1]).putFloat(geometry.normals[normal + 2]);
                    data.putInt(flags);
                }
            }
        }
        int faces = (data.position() / VERTEX_BYTES - first) / 4;
        return new Range(first, faces * 6);
    }

    @Override
    public void close() {
        if (vertices.isClosed()) return;
        allocatedBytes -= vertices.size();
        vertices.close();
    }
}
