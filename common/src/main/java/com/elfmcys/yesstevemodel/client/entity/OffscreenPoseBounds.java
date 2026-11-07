package com.elfmcys.yesstevemodel.client.entity;

import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;

import java.util.List;

/** Bounds for geometry whose callers have proved unit bone scales and zero bone translations. */
public final class OffscreenPoseBounds {
    private OffscreenPoseBounds() {}

    /**
     * A sphere about the model origin, in blocks, covering every rotation of every bone.
     * This does not certify animation expressions, renderer scales, held items or external layers.
     * Unknown, cyclic and nonfinite geometry returns NaN so callers retain the normal pose rate.
     */
    public static double rotationOnlyRadius(GeoModel model) {
        if (model == null || model.bakedBones == null || model.bakedBones.isEmpty()) return Double.NaN;
        List<GeoModel.BakedBone> bones = model.bakedBones;
        int count = bones.size();
        double[] pivotDistances = new double[count];
        double[] ancestorOffsets = new double[count];
        byte[] visited = new byte[count];
        int[] path = new int[count];

        for (int index = 0; index < count; index++) {
            GeoModel.BakedBone bone = bones.get(index);
            if (bone == null || bone.parentIdx < -1 || bone.parentIdx >= count || bone.cubes == null
                    || !Float.isFinite(bone.pivotX) || !Float.isFinite(bone.pivotY) || !Float.isFinite(bone.pivotZ)
                    || !Float.isFinite(bone.rotX) || !Float.isFinite(bone.rotY) || !Float.isFinite(bone.rotZ)) {
                return Double.NaN;
            }
            pivotDistances[index] = 2 * length(bone.pivotX, bone.pivotY, bone.pivotZ) / 16;
        }

        // Parents need not precede children. Walk iteratively so a deep valid hierarchy cannot
        // exhaust the Java stack, and reject a cycle before trusting any of its offsets.
        for (int start = 0; start < count; start++) {
            if (visited[start] == 2) continue;
            int depth = 0;
            int index = start;
            while (index != -1 && visited[index] == 0) {
                visited[index] = 1;
                path[depth++] = index;
                index = bones.get(index).parentIdx;
            }
            if (index != -1 && visited[index] == 1) return Double.NaN;
            double offset = index == -1 ? 0 : ancestorOffsets[index];
            while (depth > 0) {
                index = path[--depth];
                offset += pivotDistances[index];
                ancestorOffsets[index] = offset;
                visited[index] = 2;
            }
        }

        double radius = 0;
        boolean hasVertices = false;
        for (int index = 0; index < count; index++) {
            for (GeoModel.BakedCube cube : bones.get(index).cubes) {
                if (cube == null || cube.quads == null) return Double.NaN;
                for (GeoModel.BakedQuad quad : cube.quads) {
                    if (quad == null || !finite(quad.positions, 12) || !finite(quad.uvs, 8)
                            || !finite(quad.normal, 3)) return Double.NaN;
                    for (int vertex = 0; vertex < 12; vertex += 3) {
                        // |p + R(v - p)| <= |v| + 2|p|; apply it for the bone and every ancestor.
                        double distance = length(quad.positions[vertex], quad.positions[vertex + 1],
                                quad.positions[vertex + 2]) + ancestorOffsets[index];
                        radius = Math.max(radius, distance);
                        hasVertices = true;
                    }
                }
            }
        }
        if (!hasVertices || !Double.isFinite(radius)) return Double.NaN;
        // Keep float transform roundoff away from the culling boundary, even for deep hierarchies.
        return Math.nextUp(radius * (1 + count * 0.0001) + 0.01);
    }

    private static double length(float x, float y, float z) {
        return Math.sqrt((double) x * x + (double) y * y + (double) z * z);
    }

    private static boolean finite(float[] values, int expectedLength) {
        if (values == null || values.length != expectedLength) return false;
        for (float value : values) if (!Float.isFinite(value)) return false;
        return true;
    }
}
