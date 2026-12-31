package com.elfmcys.yesstevemodel.geckolib3.geo;

import it.unimi.dsi.fastutil.bytes.ByteArrayList;
import it.unimi.dsi.fastutil.floats.FloatArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import org.joml.Vector3f;

/** Immutable geometry shared by every pose of one bone. Corners store offsets into xyz triples. */
public final class BakedGeometry {
    public static final BakedGeometry EMPTY = new BakedGeometry(new Builder());
    static final int CULLABLE = 1;
    private static final int TRANSLUCENT = 2;

    final float[] positions;
    final int[] corners;
    final float[] uvs;
    final float[] normals;
    final int[] alphaOffsets;
    final byte[] flags;
    final boolean hasCullable;

    private BakedGeometry(Builder builder) {
        positions = builder.positions.toFloatArray();
        corners = builder.corners.toIntArray();
        uvs = builder.uvs.toFloatArray();
        normals = builder.normals.toFloatArray();
        alphaOffsets = builder.alphaOffsets.toIntArray();
        flags = builder.flags.toByteArray();
        hasCullable = builder.hasCullable;
    }

    public int faceCount() { return flags.length; }
    public int positionFloats() { return positions.length; }
    public float position(int offset) { return positions[offset]; }

    public boolean hasFiniteAttributes() {
        for (float value : uvs) if (!Float.isFinite(value)) return false;
        for (float value : normals) if (!Float.isFinite(value)) return false;
        return true;
    }

    public long estimatedBytes() {
        if (this == EMPTY) return 0;
        return 144L + flags.length + 4L * ((long) positions.length + corners.length + uvs.length
                + normals.length + alphaOffsets.length);
    }

    /** Index actual coordinates, including arbitrary quads and mirrored or collapsed cubes. */
    public static final class Builder {
        private final FloatArrayList positions = new FloatArrayList();
        private final IntArrayList corners = new IntArrayList();
        private final FloatArrayList uvs = new FloatArrayList();
        private final FloatArrayList normals = new FloatArrayList();
        private final IntArrayList alphaOffsets = new IntArrayList();
        private final ByteArrayList flags = new ByteArrayList();
        private final Object2IntOpenHashMap<Vector3f> offsets = new Object2IntOpenHashMap<>();
        private final Vector3f key = new Vector3f();
        private boolean hasCullable;

        public int faceCount() { return flags.size(); }

        public void addFace(float[] points, float[] normal, float[] textureCoords, boolean translucent, int alphaOffset) {
            for (int i = 0; i < 12; i += 3) {
                key.set(points[i], points[i + 1], points[i + 2]);
                int offset = offsets.getOrDefault(key, -1);
                if (offset < 0) {
                    offset = positions.size();
                    positions.addElements(offset, points, i, 3);
                    offsets.put(new Vector3f(key), offset);
                }
                corners.add(offset);
            }
            normals.addElements(normals.size(), normal);
            uvs.addElements(uvs.size(), textureCoords);
            flags.add((byte) (translucent ? TRANSLUCENT : 0));
            alphaOffsets.add(alphaOffset);
        }

        public void markCullable(int firstFace) {
            for (int face = firstFace; face < flags.size(); face++) {
                flags.set(face, (byte) (flags.getByte(face) | CULLABLE));
            }
            hasCullable |= firstFace < flags.size();
        }

        public boolean isZeroThickness(int firstFace) {
            int base = corners.getInt(firstFace * 4);
            int normal = firstFace * 3;
            for (int i = firstFace * 4; i < corners.size(); i++) {
                int point = corners.getInt(i);
                float dx = positions.getFloat(point) - positions.getFloat(base);
                float dy = positions.getFloat(point + 1) - positions.getFloat(base + 1);
                float dz = positions.getFloat(point + 2) - positions.getFloat(base + 2);
                float distance = dx * normals.getFloat(normal) + dy * normals.getFloat(normal + 1)
                        + dz * normals.getFloat(normal + 2);
                if (Math.abs(distance) > 1e-3f) return false;
            }
            return true;
        }

        public BakedGeometry build() {
            return flags.isEmpty() ? EMPTY : new BakedGeometry(this);
        }
    }
}
