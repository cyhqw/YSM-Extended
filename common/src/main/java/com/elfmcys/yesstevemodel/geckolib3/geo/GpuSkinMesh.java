package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.client.texture.TextureAlpha;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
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

    final int vao;
    final int vertices;
    final int maxIndices;
    final List<Batch> batches;
    long lastUsed;

    private GpuSkinMesh(int vao, int vertices, int maxIndices, List<Batch> batches) {
        this.vao = vao;
        this.vertices = vertices;
        this.maxIndices = maxIndices;
        this.batches = batches;
    }

    static GpuSkinMesh upload(Key key, int bytes, int program) {
        int[] indices = new int[key.mesh.bones.size()];
        int count = 0;
        for (int i = 0; i < indices.length; i++) {
            BakedGeometry geometry = key.mesh.bones.get(i);
            if (geometry.faceCount() == 0) continue;
            indices[count++] = i;
        }
        boolean split = key.textureIndex >= 0;
        ByteBuffer data = MemoryUtil.memByteBufferSafe(MemoryUtil.nmemAlloc(bytes), bytes);
        if (data == null) return null;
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
            int vao = GL30.glGenVertexArrays();
            int buffer = GL15.glGenBuffers();
            boolean ready = false;
            try {
                GL30.glBindVertexArray(vao);
                GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
                GL15.glBufferData(GL15.GL_ARRAY_BUFFER, data.flip(), GL15.GL_STATIC_DRAW);
                if (GL15.glGetBufferParameteri(GL15.GL_ARRAY_BUFFER, GL15.GL_BUFFER_SIZE) != bytes) return null;
                bindAttribute(program, "Position", 3, 0);
                bindAttribute(program, "UV0", 2, 12);
                bindAttribute(program, "Normal", 3, 20);
                int bone = attribute(program, "Bone");
                GL30.glVertexAttribIPointer(bone, 1, GL11.GL_UNSIGNED_INT, VERTEX_BYTES, 32L);
                ready = true;
                return new GpuSkinMesh(vao, buffer, maxIndices, batches);
            } finally {
                if (!ready) {
                    GL30.glDeleteVertexArrays(vao);
                    GL15.glDeleteBuffers(buffer);
                }
            }
        } finally {
            MemoryUtil.memFree(data);
        }
    }

    private static int attribute(int program, String name) {
        int location = GL20.glGetAttribLocation(program, name);
        if (location < 0) throw new IllegalStateException("Missing skin shader attribute " + name);
        GL20.glEnableVertexAttribArray(location);
        return location;
    }

    private static void bindAttribute(int program, String name, int components, long offset) {
        GL20.glVertexAttribPointer(attribute(program, name), components, GL11.GL_FLOAT, false, VERTEX_BYTES, offset);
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
        GL30.glDeleteVertexArrays(vao);
        GL15.glDeleteBuffers(vertices);
    }
}
