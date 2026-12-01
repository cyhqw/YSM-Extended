package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

final class FolderGeometryParser {
    private FolderGeometryParser() {}

    // Legacy main-geometry metadata is a fallback; the owning model assembly decides how to apply it.
    record Result(RawYsmModel.RawGeometry geometry, @Nullable JsonObject legacyMetadata) {}

    static Result parse(JsonObject root, int modelType, String hash) {
        JsonArray geometries = root.has("minecraft:geometry") ? root.getAsJsonArray("minecraft:geometry") : null;
        if (geometries == null || geometries.isEmpty()) return new Result(new RawYsmModel.RawGeometry(), null);

        JsonObject geoObj = geometries.get(0).getAsJsonObject();
        RawYsmModel.RawGeometry geo = new RawYsmModel.RawGeometry();
        geo.sha256 = hash;
        JsonObject legacyMetadata = null;

        geo.modelType = modelType;
        geo.unkFloat1 = 0.7f;
        geo.unkFloat2 = 0.7f;

        if (geoObj.has("description")) {
            JsonObject desc = geoObj.getAsJsonObject("description");
            geo.identifier = getStr(desc, "identifier", "");
            geo.textureWidth = (float) getDouble(desc, "texture_width", 64.0);
            geo.textureHeight = (float) getDouble(desc, "texture_height", 64.0);
            geo.visibleBoundsWidth = (float) getDouble(desc, "visible_bounds_width", 0);
            geo.visibleBoundsHeight = (float) getDouble(desc, "visible_bounds_height", 0);
            if (desc.has("visible_bounds_offset") && desc.get("visible_bounds_offset").isJsonArray()) {
                JsonArray offsetArr = desc.getAsJsonArray("visible_bounds_offset");
                geo.visibleBoundsOffset = new float[offsetArr.size()];
                for (int i = 0; i < offsetArr.size(); i++) geo.visibleBoundsOffset[i] = offsetArr.get(i).getAsFloat();
            } else {
                geo.visibleBoundsOffset = new float[0];
            }

            if (modelType == 1 && desc.has("ysm_extra_info")) { // legacy
                legacyMetadata = desc.getAsJsonObject("ysm_extra_info");
            }
        }

        if (geoObj.has("bones") && geoObj.get("bones").isJsonArray()) {
            CubeBaker baker = new CubeBaker();
            for (JsonElement boneElem : geoObj.getAsJsonArray("bones")) {
                if (!boneElem.isJsonObject()) continue;
                JsonObject bObj = boneElem.getAsJsonObject();
                RawYsmModel.RawBone bone = new RawYsmModel.RawBone();
                bone.name = getStr(bObj, "name", "");
                bone.parentName = getStr(bObj, "parent", "");

                if (bObj.has("pivot")) {
                    JsonArray pivot = bObj.getAsJsonArray("pivot");
                    bone.pivot = new float[]{-pivot.get(0).getAsFloat(), pivot.get(1).getAsFloat(), pivot.get(2).getAsFloat()};
                }
                if (bObj.has("rotation")) {
                    JsonArray rot = bObj.getAsJsonArray("rotation");
                    bone.rotation = new float[]{(float) -Math.toRadians(rot.get(0).getAsFloat()), (float) -Math.toRadians(rot.get(1).getAsFloat()), (float) Math.toRadians(rot.get(2).getAsFloat())};
                }

                float boneInflate = (float) getDouble(bObj, "inflate", 0.0);
                boolean boneMirror = getBool(bObj, "mirror", false);

                if (bObj.has("cubes") && bObj.get("cubes").isJsonArray()) {
                    for (JsonElement cElem : bObj.getAsJsonArray("cubes")) {
                        if (!cElem.isJsonObject()) continue;
                        JsonObject cObj = cElem.getAsJsonObject();
                        RawYsmModel.RawCube cube = new RawYsmModel.RawCube();

                        float inflate = cObj.has("inflate") ? cObj.get("inflate").getAsFloat() : boneInflate;
                        boolean mirror = cObj.has("mirror") ? cObj.get("mirror").getAsBoolean() : boneMirror;

                        float[] origin = getFloatArray(cObj, "origin", 3);
                        float[] size = getFloatArray(cObj, "size", 3);

                        float cx = -origin[0] - size[0] - inflate;
                        float cy = origin[1] - inflate;
                        float cz = origin[2] - inflate;
                        float cw = size[0] + inflate * 2;
                        float ch = size[1] + inflate * 2;
                        float cd = size[2] + inflate * 2;

                        Matrix4f cubeBakeMat = baker.pose.identity();
                        if (cObj.has("rotation") || cObj.has("pivot")) {
                            float[] cpvt = getFloatArray(cObj, "pivot", 3);
                            float[] crot = getFloatArray(cObj, "rotation", 3);
                            cubeBakeMat.translate(-cpvt[0] / 16f, cpvt[1] / 16f, cpvt[2] / 16f);
                            cubeBakeMat.rotateZ((float) Math.toRadians(crot[2]));
                            cubeBakeMat.rotateY((float) -Math.toRadians(crot[1]));
                            cubeBakeMat.rotateX((float) -Math.toRadians(crot[0]));
                            cubeBakeMat.translate(cpvt[0] / 16f, -cpvt[1] / 16f, -cpvt[2] / 16f);
                        }
                        JsonElement uv = cObj.get("uv");
                        if (uv != null && (uv.isJsonObject() || uv.isJsonArray())) {
                            baker.prepare(cx, cy, cz, cw, ch, cd);
                            if (uv.isJsonObject()) baker.faces(cube, uv.getAsJsonObject(), mirror, geo);
                            else baker.box(cube, uv.getAsJsonArray(), size, mirror, geo);
                        }
                        bone.cubes.add(cube);
                    }
                }
                geo.bones.add(bone);
            }
        }
        return new Result(geo, legacyMetadata);
    }

    private enum Side {
        NORTH("north", 0, 0, -1, 2, 6, 4, 0), SOUTH("south", 0, 0, 1, 7, 3, 1, 5),
        EAST("east", 1, 0, 0, 6, 7, 5, 4), WEST("west", -1, 0, 0, 3, 2, 0, 1),
        UP("up", 0, 1, 0, 3, 7, 6, 2), DOWN("down", 0, -1, 0, 0, 4, 5, 1);

        static final Side[] ORDER = values();
        final String key;
        final int normalX, normalY, normalZ;
        final int[] corners;

        Side(String key, int normalX, int normalY, int normalZ, int... corners) {
            this.key = key;
            this.normalX = normalX; this.normalY = normalY; this.normalZ = normalZ;
            this.corners = corners;
        }

        Side uvSide(boolean mirror) { return mirror && this == EAST ? WEST : mirror && this == WEST ? EAST : this; }
    }

    private static final class CubeBaker {
        final Matrix4f pose = new Matrix4f();
        final Matrix3f normalMatrix = new Matrix3f();
        final Vector3f normal = new Vector3f();
        final Vector4f[] corners = new Vector4f[8];

        CubeBaker() {
            for (int index = 0; index < corners.length; index++) corners[index] = new Vector4f();
        }

        void prepare(float x, float y, float z, float width, float height, float depth) {
            pose.normal(normalMatrix);
            for (int index = 0; index < corners.length; index++) {
                corners[index].set(((index & 4) == 0 ? x : x + width) / 16f,
                        ((index & 2) == 0 ? y : y + height) / 16f,
                        ((index & 1) == 0 ? z : z + depth) / 16f, 1f).mul(pose);
            }
        }

        void faces(RawYsmModel.RawCube cube, JsonObject faces, boolean mirror, RawYsmModel.RawGeometry geo) {
            for (Side side : Side.ORDER) {
                JsonObject face = faces.getAsJsonObject(side.uvSide(mirror).key);
                if (face == null) continue;
                JsonArray uv = face.getAsJsonArray("uv"), size = face.getAsJsonArray("uv_size");
                face(cube, side, mirror, geo, component(uv, 0), component(uv, 1), component(size, 0), component(size, 1));
            }
        }

        private static float component(JsonArray values, int index) {
            return values == null || index >= values.size() ? 0 : values.get(index).getAsFloat();
        }

        void box(RawYsmModel.RawCube cube, JsonArray origin, float[] size, boolean mirror, RawYsmModel.RawGeometry geo) {
            float left = origin.get(0).getAsFloat(), top = origin.get(1).getAsFloat();
            float width = (float) Math.floor(size[0]), height = (float) Math.floor(size[1]), depth = (float) Math.floor(size[2]);
            float front = left + depth, right = front + width, middle = top + depth;
            face(cube, Side.NORTH, mirror, geo, front, middle, width, height);
            face(cube, Side.SOUTH, mirror, geo, right + depth, middle, width, height);
            face(cube, Side.EAST, mirror, geo, mirror ? right : left, middle, depth, height);
            face(cube, Side.WEST, mirror, geo, mirror ? left : right, middle, depth, height);
            face(cube, Side.UP, mirror, geo, front, top, width, depth);
            face(cube, Side.DOWN, mirror, geo, right, middle, width, -depth);
        }

        void face(RawYsmModel.RawCube cube, Side side, boolean mirror, RawYsmModel.RawGeometry geo,
                  float left, float top, float width, float height) {
            var face = new RawYsmModel.RawFace();
            normal.set(side.normalX, side.normalY, side.normalZ).mul(normalMatrix).normalize();
            face.normal[0] = normal.x; face.normal[1] = normal.y; face.normal[2] = normal.z;
            for (int vertex = 0; vertex < 4; vertex++) {
                var corner = corners[side.corners[vertex]];
                float[] position = face.positions[vertex];
                position[0] = corner.x; position[1] = corner.y; position[2] = corner.z;
            }
            float minU = left / geo.textureWidth, maxU = (left + width) / geo.textureWidth;
            face.u[0] = face.u[3] = mirror ? minU : maxU;
            face.u[1] = face.u[2] = mirror ? maxU : minU;
            face.v[0] = face.v[1] = top / geo.textureHeight;
            face.v[2] = face.v[3] = (top + height) / geo.textureHeight;
            cube.faces.add(face);
        }
    }

    private static String getStr(JsonObject obj, String key, String def) {
        return obj.has(key) ? obj.get(key).getAsString() : def;
    }

    private static boolean getBool(JsonObject obj, String key, boolean def) {
        return obj.has(key) ? obj.get(key).getAsBoolean() : def;
    }

    private static double getDouble(JsonObject obj, String key, double def) {
        return obj.has(key) ? obj.get(key).getAsDouble() : def;
    }

    private static float[] getFloatArray(JsonObject obj, String key, int size) {
        float[] result = new float[size];
        if (obj.has(key)) {
            JsonArray arr = obj.getAsJsonArray(key);
            for (int i = 0; i < Math.min(arr.size(), size); i++) result[i] = arr.get(i).getAsFloat();
        }
        return result;
    }
}
