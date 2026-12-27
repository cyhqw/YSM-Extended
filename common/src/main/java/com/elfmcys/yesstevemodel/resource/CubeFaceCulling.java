package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;

/** Identifies inverted cuboids before invisible faces are removed during baking. */
public final class CubeFaceCulling {
    private CubeFaceCulling() {}

    public static boolean hasInvertedFaces(RawYsmModel.RawCube cube) {
        // A single plane (or an arbitrary open mesh) has no reliable inside/outside.
        if (cube.faces.size() != 6) return false;

        double centerX = 0, centerY = 0, centerZ = 0;
        double minX = Double.POSITIVE_INFINITY, minY = minX, minZ = minX;
        double maxX = Double.NEGATIVE_INFINITY, maxY = maxX, maxZ = maxX;
        double coordinateUlp = 0;
        for (var face : cube.faces) {
            float[] points = face.positions;
            for (int p = 0; p < points.length; p += 3) {
                float x = points[p], y = points[p + 1], z = points[p + 2];
                if (!Float.isFinite(x) || !Float.isFinite(y) || !Float.isFinite(z)) return false;
                centerX += x;
                centerY += y;
                centerZ += z;
                minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                minZ = Math.min(minZ, z); maxZ = Math.max(maxZ, z);
                coordinateUlp = Math.max(coordinateUlp, Math.max(Math.ulp(x), Math.max(Math.ulp(y), Math.ulp(z))));
            }
        }
        centerX /= 24;
        centerY /= 24;
        centerZ /= 24;
        double extent = Math.max(maxX - minX, Math.max(maxY - minY, maxZ - minZ));
        double tolerance = Math.max(extent * 1e-5, coordinateUlp * 4);

        int inwardFaces = 0;
        for (int i = 0; i < 6; i++) {
            var face = cube.faces.get(i);
            double nx = face.normal[0], ny = face.normal[1], nz = face.normal[2];
            double normalLength = Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (!Double.isFinite(normalLength) || normalLength == 0) continue;
            double x = 0, y = 0, z = 0;
            float[] points = face.positions;
            for (int p = 0; p < points.length; p += 3) {
                x += points[p]; y += points[p + 1]; z += points[p + 2];
            }
            double distance = ((x / 4 - centerX) * nx + (y / 4 - centerY) * ny + (z / 4 - centerZ) * nz) / normalLength;
            if (distance >= -tolerance) continue;

            // Authored normals also describe collapsed side faces. Using them preserves
            // inverted flat cuboids that a signed-volume test would classify as zero.
            // Require an opposing inward pair, not one noisy or malformed normal.
            for (int j = 0; j < i; j++) {
                if ((inwardFaces & (1 << j)) == 0) continue;
                float[] other = cube.faces.get(j).normal;
                double otherLength = Math.sqrt((double) other[0] * other[0] + (double) other[1] * other[1] + (double) other[2] * other[2]);
                double alignment = (nx * other[0] + ny * other[1] + nz * other[2]) / (normalLength * otherLength);
                if (alignment < -0.999) return true;
            }
            inwardFaces |= 1 << i;
        }
        return false;
    }
}
