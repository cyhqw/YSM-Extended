package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.client.texture.TextureAlpha;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.FastColor.ARGB32;
import org.joml.Matrix3f;
import org.joml.Matrix3fc;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** A deferred draw owns either frozen bone matrices or already transformed CPU geometry. */
public final class PreparedModelMesh {
    private volatile List<Part> parts;
    final SkinPose skin;
    private final int overlay, color;
    private final int vertexCount, alphaPasses;
    private final boolean sharedTransforms;
    private volatile Bounds bounds;

    PreparedModelMesh(List<Part> parts, int overlay, int color) {
        this.skin = null;
        this.parts = List.copyOf(parts);
        this.overlay = overlay;
        this.color = color;
        int faces = 0, passes = 0;
        boolean shared = false;
        for (Part part : parts) {
            faces = Math.addExact(faces, part.visibleFaces());
            passes |= part.alphaPasses;
            // Even disjoint faces of one bone may share the same indexed points.
            shared |= part.alphaPasses == TextureAlpha.BOTH_PASSES;
        }
        vertexCount = Math.multiplyExact(faces, 4);
        alphaPasses = passes;
        sharedTransforms = shared;
    }

    PreparedModelMesh(SkinPose skin) {
        this.skin = skin;
        overlay = skin.overlay;
        color = skin.color;
        vertexCount = skin.vertexCount();
        alphaPasses = TextureAlpha.BOTH_PASSES;
        sharedTransforms = true;
    }

    // Outlines, external collectors and fallback draws require a CPU view of the same pose.
    private List<Part> parts() {
        List<Part> result = parts;
        if (result == null) {
            result = skin.cpuParts();
            parts = result;
        }
        return result;
    }

    static int packColor(float red, float green, float blue, float alpha) {
        // Match VertexConsumer.setColor(float, float, float, float) exactly.
        return ARGB32.color((int) (alpha * 255f), (int) (red * 255f), (int) (green * 255f), (int) (blue * 255f));
    }

    public boolean isEmpty() { return vertexCount == 0; }
    public int vertexCount() { return vertexCount; }
    boolean hasSharedTransforms() { return sharedTransforms; }
    int alphaPasses() { return alphaPasses; }

    /** Model-space bounds of the frozen vertices, computed on first use and cached. */
    public Bounds bounds() {
        Bounds result = bounds;
        if (result == null) {
            result = Bounds.of(parts());
            bounds = result;
        }
        return result;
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
        List<Part> parts = parts();
        var transformed = new ArrayList<Part>(parts.size());
        try (var scratch = MeshRenderScratch.acquire(0)) {
            for (Part part : parts) {
                Part result = part.transformed(pose, scratch);
                if (result != null) transformed.add(result);
            }
        }
        return new PreparedModelMesh(transformed, overlay, color);
    }

    void emitTransformed(VertexConsumer consumer, SubmissionPose pose, int pass) {
        try (var scratch = MeshRenderScratch.acquire(0)) {
            for (Part part : parts()) {
                if (pass == 0 || (part.alphaPasses & pass) != 0) {
                    part.emit(consumer, color, overlay, pass, pose, scratch);
                }
            }
        }
    }

    public void emit(VertexConsumer consumer) { emitPass(consumer, 0); }

    void emitPass(VertexConsumer consumer, int pass) {
        for (Part part : parts()) {
            if (pass == 0 || (part.alphaPasses & pass) != 0) {
                part.emit(consumer, color, overlay, pass, null, null);
            }
        }
    }

    void emitOutline(VertexConsumer consumer, int argb) {
        for (Part part : parts()) part.emit(consumer, argb, overlay, 0, null, null);
    }

    /** All faces of a bone share its light. A missing skin table means both passes. */
    record Part(BakedGeometry geometry, float[] positions, float[] normals, int light,
                byte[] facePasses, int alphaPasses, BitSet culled) {
        static Part unposed(BakedGeometry geometry, int light) {
            return new Part(geometry, geometry.positions, geometry.normals, light, null, TextureAlpha.BOTH_PASSES, null);
        }

        static Part capture(BakedGeometry geometry, GeoModel.BakedMesh model, int textureIndex, int light,
                            Matrix4fc pose, Matrix3fc normal, MeshRenderScratch scratch) {
            float[] positions = new float[geometry.positions.length];
            float[] normals = new float[geometry.normals.length];
            scratch.transformInto(geometry.positions, pose, positions);
            byte[] passes = textureIndex < 0 ? null : new byte[geometry.faceCount()];
            int combined = 0;
            for (int face = 0; face < geometry.faceCount(); face++) {
                transformNormal(geometry.normals, normals, face * 3, normal, scratch.normal);
                int flags = model.alphaPasses(geometry.alphaOffsets[face], textureIndex);
                if (passes != null) passes[face] = (byte) flags;
                combined |= flags;
            }
            return new Part(geometry, positions, normals, light, passes, combined, null);
        }

        int visibleFaces() {
            return geometry.faceCount() - (culled == null ? 0 : culled.cardinality());
        }

        private int passes(int face) {
            return facePasses == null ? TextureAlpha.BOTH_PASSES : facePasses[face];
        }

        private static void transformNormal(float[] source, float[] target, int index, Matrix3fc matrix, Vector3f vector) {
            vector.set(source[index], source[index + 1], source[index + 2]).mul(matrix).normalize();
            target[index] = vector.x;
            target[index + 1] = vector.y;
            target[index + 2] = vector.z;
        }

        private float[] project(SubmissionPose pose, MeshRenderScratch scratch) {
            return geometry.hasCullable && pose.projected != null ? scratch.project(positions, pose.projected) : null;
        }

        private boolean isCulled(int face, float[] projected) {
            if (culled != null && culled.get(face)) return true;
            if (projected == null || (geometry.flags[face] & BakedGeometry.CULLABLE) == 0) return false;
            int a = geometry.corners[face * 4];
            int b = geometry.corners[face * 4 + 1];
            int c = geometry.corners[face * 4 + 2];
            float determinant = projected[a] * (projected[b + 1] * projected[c + 2] - projected[c + 1] * projected[b + 2])
                    - projected[b] * (projected[a + 1] * projected[c + 2] - projected[c + 1] * projected[a + 2])
                    + projected[c] * (projected[a + 1] * projected[b + 2] - projected[b + 1] * projected[a + 2]);
            return determinant <= 0.0f;
        }

        Part transformed(SubmissionPose pose, MeshRenderScratch scratch) {
            float[] projected = project(pose, scratch);
            BitSet hidden = null;
            int combined = 0;
            float[] worldNormals = new float[normals.length];
            for (int face = 0; face < geometry.faceCount(); face++) {
                if (isCulled(face, projected)) {
                    if (hidden == null) hidden = new BitSet(geometry.faceCount());
                    hidden.set(face);
                    continue;
                }
                transformNormal(normals, worldNormals, face * 3, pose.normal, scratch.normal);
                combined |= passes(face);
            }
            if (hidden != null && hidden.cardinality() == geometry.faceCount()) return null;
            float[] worldPositions = new float[positions.length];
            scratch.transformInto(positions, pose.position, worldPositions);
            return new Part(geometry, worldPositions, worldNormals, light, facePasses, combined, hidden);
        }

        void emit(VertexConsumer consumer, int color, int overlay, int pass, SubmissionPose pose, MeshRenderScratch scratch) {
            float[] projected = pose == null ? null : project(pose, scratch);
            float[] points = pose == null ? positions : scratch.transform(positions, pose.position);
            for (int face = 0; face < geometry.faceCount(); face++) {
                if (pass != 0 && (passes(face) & pass) == 0) continue;
                if (isCulled(face, projected)) continue;
                int n = face * 3;
                float nx = normals[n], ny = normals[n + 1], nz = normals[n + 2];
                if (pose != null) {
                    Vector3f normal = scratch.normal.set(nx, ny, nz).mul(pose.normal).normalize();
                    nx = normal.x;
                    ny = normal.y;
                    nz = normal.z;
                }
                for (int corner = face * 4, end = corner + 4; corner < end; corner++) {
                    int point = geometry.corners[corner];
                    consumer.addVertex(points[point], points[point + 1], points[point + 2], color,
                            geometry.uvs[corner * 2], geometry.uvs[corner * 2 + 1], overlay, light, nx, ny, nz);
                }
            }
        }
    }

    public record Bounds(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
        private static final Bounds EMPTY = new Bounds(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);

        private static Bounds of(List<Part> parts) {
            float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY, minZ = Float.POSITIVE_INFINITY;
            float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY, maxZ = Float.NEGATIVE_INFINITY;
            for (Part part : parts) {
                boolean trimmed = part.culled != null;
                int size = trimmed ? part.geometry.corners.length : part.positions.length / 3;
                for (int i = 0; i < size; i++) {
                    if (trimmed && part.culled.get(i / 4)) continue;
                    int offset = trimmed ? part.geometry.corners[i] : i * 3;
                    float x = part.positions[offset], y = part.positions[offset + 1], z = part.positions[offset + 2];
                    minX = Math.min(minX, x);
                    minY = Math.min(minY, y);
                    minZ = Math.min(minZ, z);
                    maxX = Math.max(maxX, x);
                    maxY = Math.max(maxY, y);
                    maxZ = Math.max(maxZ, z);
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
            float dx = (maxX - minX) * 0.5f, dz = (maxZ - minZ) * 0.5f;
            return (float) Math.sqrt(dx * dx + dz * dz);
        }
    }
}
