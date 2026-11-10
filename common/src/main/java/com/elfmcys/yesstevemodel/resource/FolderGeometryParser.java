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

                        Matrix4f cubeBakeMat = new Matrix4f();
                        if (cObj.has("rotation") || cObj.has("pivot")) {
                            float[] cpvt = getFloatArray(cObj, "pivot", 3);
                            float[] crot = getFloatArray(cObj, "rotation", 3);
                            cubeBakeMat.translate(-cpvt[0] / 16f, cpvt[1] / 16f, cpvt[2] / 16f);
                            cubeBakeMat.rotateZ((float) Math.toRadians(crot[2]));
                            cubeBakeMat.rotateY((float) -Math.toRadians(crot[1]));
                            cubeBakeMat.rotateX((float) -Math.toRadians(crot[0]));
                            cubeBakeMat.translate(cpvt[0] / 16f, -cpvt[1] / 16f, -cpvt[2] / 16f);
                        }
                        Matrix3f cubeNormalMat = new Matrix3f();
                        cubeBakeMat.normal(cubeNormalMat);

                        if (cObj.has("uv")) {
                            JsonElement uvElem = cObj.get("uv");
                            if (uvElem.isJsonObject()) {
                                JsonObject uvObj = uvElem.getAsJsonObject();
                                bakeFaceToRaw(cube, uvObj, "north", "north", mirror, cx, cy, cz, cw, ch, cd, geo.textureWidth, geo.textureHeight, new Vector3f(0, 0, -1), cubeBakeMat, cubeNormalMat);
                                bakeFaceToRaw(cube, uvObj, "south", "south", mirror, cx, cy, cz, cw, ch, cd, geo.textureWidth, geo.textureHeight, new Vector3f(0, 0, 1), cubeBakeMat, cubeNormalMat);
                                bakeFaceToRaw(cube, uvObj, "east", mirror ? "west" : "east", mirror, cx, cy, cz, cw, ch, cd, geo.textureWidth, geo.textureHeight, new Vector3f(1, 0, 0), cubeBakeMat, cubeNormalMat);
                                bakeFaceToRaw(cube, uvObj, "west", mirror ? "east" : "west", mirror, cx, cy, cz, cw, ch, cd, geo.textureWidth, geo.textureHeight, new Vector3f(-1, 0, 0), cubeBakeMat, cubeNormalMat);
                                bakeFaceToRaw(cube, uvObj, "up", "up", mirror, cx, cy, cz, cw, ch, cd, geo.textureWidth, geo.textureHeight, new Vector3f(0, 1, 0), cubeBakeMat, cubeNormalMat);
                                bakeFaceToRaw(cube, uvObj, "down", "down", mirror, cx, cy, cz, cw, ch, cd, geo.textureWidth, geo.textureHeight, new Vector3f(0, -1, 0), cubeBakeMat, cubeNormalMat);
                            } else if (uvElem.isJsonArray()) {
                                JsonArray uvArr = uvElem.getAsJsonArray();
                                float uvX = uvArr.get(0).getAsFloat();
                                float uvY = uvArr.get(1).getAsFloat();
                                float dx = (float) Math.floor(size[0]);
                                float dy = (float) Math.floor(size[1]);
                                float dz = (float) Math.floor(size[2]);

                                JsonObject fakeUvObj = new JsonObject();
                                fakeUvObj.add("north", createFaceUVNode(uvX + dz, uvY + dz, dx, dy));
                                fakeUvObj.add("south", createFaceUVNode(uvX + dz + dx + dz, uvY + dz, dx, dy));
                                fakeUvObj.add("east", createFaceUVNode(uvX, uvY + dz, dz, dy));
                                fakeUvObj.add("west", createFaceUVNode(uvX + dz + dx, uvY + dz, dz, dy));
                                fakeUvObj.add("up", createFaceUVNode(uvX + dz, uvY, dx, dz));
                                fakeUvObj.add("down", createFaceUVNode(uvX + dz + dx, uvY + dz, dx, -dz));

                                bakeFaceToRaw(cube, fakeUvObj, "north", "north", mirror, cx, cy, cz, cw, ch, cd, geo.textureWidth, geo.textureHeight, new Vector3f(0, 0, -1), cubeBakeMat, cubeNormalMat);
                                bakeFaceToRaw(cube, fakeUvObj, "south", "south", mirror, cx, cy, cz, cw, ch, cd, geo.textureWidth, geo.textureHeight, new Vector3f(0, 0, 1), cubeBakeMat, cubeNormalMat);
                                bakeFaceToRaw(cube, fakeUvObj, "east", mirror ? "west" : "east", mirror, cx, cy, cz, cw, ch, cd, geo.textureWidth, geo.textureHeight, new Vector3f(1, 0, 0), cubeBakeMat, cubeNormalMat);
                                bakeFaceToRaw(cube, fakeUvObj, "west", mirror ? "east" : "west", mirror, cx, cy, cz, cw, ch, cd, geo.textureWidth, geo.textureHeight, new Vector3f(-1, 0, 0), cubeBakeMat, cubeNormalMat);
                                bakeFaceToRaw(cube, fakeUvObj, "up", "up", mirror, cx, cy, cz, cw, ch, cd, geo.textureWidth, geo.textureHeight, new Vector3f(0, 1, 0), cubeBakeMat, cubeNormalMat);
                                bakeFaceToRaw(cube, fakeUvObj, "down", "down", mirror, cx, cy, cz, cw, ch, cd, geo.textureWidth, geo.textureHeight, new Vector3f(0, -1, 0), cubeBakeMat, cubeNormalMat);
                            }
                        }
                        bone.cubes.add(cube);
                    }
                }
                geo.bones.add(bone);
            }
        }
        return new Result(geo, legacyMetadata);
    }

    private static void bakeFaceToRaw(RawYsmModel.RawCube cube, JsonObject uvObj, String faceType, String uvFaceName, boolean mirror, float x, float y, float z, float w, float h, float d, float tw, float th, Vector3f rawNormal, Matrix4f cubeBakeMat, Matrix3f cubeNormalMat) {
        if (!uvObj.has(uvFaceName)) return;
        JsonObject faceData = uvObj.getAsJsonObject(uvFaceName);
        float[] uv = getFloatArray(faceData, "uv", 2);
        float[] uvSize = getFloatArray(faceData, "uv_size", 2);

        float u0 = uv[0] / tw;
        float v0 = uv[1] / th;
        float u1 = (uv[0] + uvSize[0]) / tw;
        float v1 = (uv[1] + uvSize[1]) / th;

        if (!mirror) {
            float temp = u0; u0 = u1; u1 = temp;
        }

        RawYsmModel.RawFace face = new RawYsmModel.RawFace();
        Vector3f bakedNormal = new Vector3f(rawNormal).mul(cubeNormalMat).normalize();
        face.normal = new float[]{bakedNormal.x, bakedNormal.y, bakedNormal.z};

        float x1 = x / 16f, x2 = (x + w) / 16f;
        float y1 = y / 16f, y2 = (y + h) / 16f;
        float z1 = z / 16f, z2 = (z + d) / 16f;

        Vector3f p1 = new Vector3f(x1, y1, z1);
        Vector3f p2 = new Vector3f(x1, y1, z2);
        Vector3f p3 = new Vector3f(x1, y2, z1);
        Vector3f p4 = new Vector3f(x1, y2, z2);
        Vector3f p5 = new Vector3f(x2, y1, z1);
        Vector3f p6 = new Vector3f(x2, y1, z2);
        Vector3f p7 = new Vector3f(x2, y2, z1);
        Vector3f p8 = new Vector3f(x2, y2, z2);

        Vector3f[] positions = switch (faceType) {
            case "west" -> new Vector3f[]{p4, p3, p1, p2};
            case "east" -> new Vector3f[]{p7, p8, p6, p5};
            case "north" -> new Vector3f[]{p3, p7, p5, p1};
            case "south" -> new Vector3f[]{p8, p4, p2, p6};
            case "up" -> new Vector3f[]{p4, p8, p7, p3};
            case "down" -> new Vector3f[]{p1, p5, p6, p2};
            default -> null;
        };

        Vector4f tempPos = new Vector4f();
        for (int i = 0; i < 4; i++) {
            tempPos.set(positions[i].x(), positions[i].y(), positions[i].z(), 1.0f).mul(cubeBakeMat);
            face.positions[i] = new float[]{tempPos.x(), tempPos.y(), tempPos.z()};
        }

        face.u = new float[]{u0, u1, u1, u0};
        face.v = new float[]{v0, v0, v1, v1};
        cube.faces.add(face);
    }

    private static JsonObject createFaceUVNode(float u, float v, float w, float h) {
        JsonObject node = new JsonObject();
        JsonArray uv = new JsonArray(); uv.add(u); uv.add(v);
        JsonArray size = new JsonArray(); size.add(w); size.add(h);
        node.add("uv", uv);
        node.add("uv_size", size);
        return node;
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
