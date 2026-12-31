package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import org.joml.Matrix3f;
import org.joml.Matrix3fc;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

import java.util.ArrayList;
import java.util.List;

/** Bone indices stay stable when layers change visibility or a hand uses only part of a model. */
final class SkinPose {
    record Bone(Matrix4fc position, Matrix3fc normal, int light) {}

    final GeoModel.BakedMesh geometry;
    final int textureIndex, overlay, color;
    private final Bone[] bones;
    private int vertices;

    private SkinPose(GeoModel.BakedMesh geometry, int textureIndex, int overlay, int color) {
        this.geometry = geometry;
        this.textureIndex = textureIndex;
        this.overlay = overlay;
        this.color = color;
        bones = new Bone[geometry.bones.size()];
    }

    int vertexCount() { return vertices; }
    Bone bone(int index) { return bones[index]; }

    List<PreparedModelMesh.Part> cpuParts() {
        var parts = new ArrayList<PreparedModelMesh.Part>();
        try (var scratch = MeshRenderScratch.acquire(0)) {
            for (int i = 0; i < bones.length; i++) {
                Bone bone = bones[i];
                if (bone == null) continue;
                parts.add(PreparedModelMesh.Part.capture(geometry.bones.get(i), geometry, textureIndex,
                        bone.light, bone.position, bone.normal, scratch));
            }
        }
        return List.copyOf(parts);
    }

    static final class Builder {
        private final GeoModel.BakedMesh geometry;
        private final int textureIndex, overlay, color;
        private final SkinPose skin;
        private final List<PreparedModelMesh.Part> parts;

        Builder(GeoModel model, int textureIndex, int overlay, int color, boolean gpu) {
            this.geometry = model.bakedMesh();
            this.textureIndex = geometry.hasAlphaPasses(textureIndex) ? textureIndex : -1;
            this.overlay = overlay;
            this.color = color;
            skin = gpu ? new SkinPose(geometry, this.textureIndex, overlay, color) : null;
            parts = gpu ? null : new ArrayList<>();
        }

        void add(int index, int light, MeshRenderScratch scratch) {
            BakedGeometry part = geometry.bones.get(index);
            if (skin == null) {
                parts.add(PreparedModelMesh.Part.capture(part, geometry, textureIndex, light,
                        scratch.globalBone, scratch.globalNormal, scratch));
            } else {
                skin.bones[index] = new Bone(new Matrix4f(scratch.globalBone), new Matrix3f(scratch.globalNormal), light);
                skin.vertices = Math.addExact(skin.vertices, part.corners.length);
            }
        }

        void share(int index, Builder source) {
            if (skin == null) {
                parts.add(source.parts.getLast());
            } else {
                skin.bones[index] = source.skin.bones[index];
                skin.vertices = Math.addExact(skin.vertices, geometry.bones.get(index).corners.length);
            }
        }

        PreparedModelMesh build() {
            return skin == null ? new PreparedModelMesh(parts, overlay, color) : new PreparedModelMesh(skin);
        }
    }
}
