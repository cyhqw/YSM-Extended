package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.model.ModelLoadCheckpoint;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.io.IOException;
import java.util.concurrent.CancellationException;

final class FolderGeometryParser {
    private final RawYsmModel.RawGeometry geo = new RawYsmModel.RawGeometry();
    private JsonElement description;
    private RuntimeException error;

    private FolderGeometryParser() {}

    // Legacy main-geometry metadata is a fallback; the owning model assembly decides how to apply it.
    record Result(RawYsmModel.RawGeometry geometry, @Nullable JsonObject legacyMetadata) {}

    static Result parse(JsonReader reader, int modelType) throws IOException {
        FolderGeometryParser selected = null;
        reader.beginObject();
        while (reader.hasNext()) {
            if (!"minecraft:geometry".equals(reader.nextName())) {
                reader.skipValue();
                continue;
            }
            // Like Gson's object tree, only the last occurrence of a member contributes to the model.
            selected = new FolderGeometryParser();
            if (reader.peek() != JsonToken.BEGIN_ARRAY) {
                selected.error = new IllegalStateException("Expected minecraft:geometry to be an array");
                reader.skipValue();
                continue;
            }
            reader.beginArray();
            if (reader.hasNext()) selected.readFirstGeometry(reader, modelType);
            while (reader.hasNext()) reader.skipValue();
            reader.endArray();
        }
        reader.endObject();
        return selected == null ? new Result(new RawYsmModel.RawGeometry(), null) : selected.finish();
    }

    private void readFirstGeometry(JsonReader reader, int modelType) throws IOException {
        if (reader.peek() != JsonToken.BEGIN_OBJECT) {
            error = new IllegalStateException("Expected the first geometry to be an object");
            reader.skipValue();
            return;
        }
        geo.modelType = modelType;
        geo.unkFloat1 = 0.7f;
        geo.unkFloat2 = 0.7f;
        reader.beginObject();
        while (reader.hasNext()) {
            switch (reader.nextName()) {
                case "description" -> description = JsonParser.parseReader(reader);
                case "bones" -> readBones(reader);
                default -> reader.skipValue();
            }
        }
        reader.endObject();
    }

    private Result finish() {
        if (error != null) throw error;
        JsonObject legacyMetadata = null;
        if (description != null) {
            JsonObject desc = description.getAsJsonObject();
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

            if (geo.modelType == 1 && desc.has("ysm_extra_info")) { // legacy
                legacyMetadata = desc.getAsJsonObject("ysm_extra_info");
            }
        }

        // Description may follow bones. Keep UV edges in pixels until the final texture size is known.
        for (var bone : geo.bones) {
            for (var cube : bone.cubes) {
                for (var face : cube.faces) {
                    float[] uv = face.uvs;
                    uv[0] = uv[6] = uv[0] / geo.textureWidth;
                    uv[2] = uv[4] = uv[2] / geo.textureWidth;
                    uv[1] = uv[3] = uv[1] / geo.textureHeight;
                    uv[5] = uv[7] = uv[5] / geo.textureHeight;
                }
            }
        }
        return new Result(geo, legacyMetadata);
    }

    private void readBones(JsonReader reader) throws IOException {
        geo.bones.clear();
        error = null;
        if (reader.peek() != JsonToken.BEGIN_ARRAY) {
            reader.skipValue();
            return;
        }
        CubeBaker baker = new CubeBaker();
        reader.beginArray();
        while (reader.hasNext()) {
            if ((geo.bones.size() & 31) == 0) ModelLoadCheckpoint.check();
            if (error != null || reader.peek() != JsonToken.BEGIN_OBJECT) {
                reader.skipValue();
                continue;
            }
            var bone = JsonParser.parseReader(reader).getAsJsonObject();
            try {
                geo.bones.add(parseBone(bone, baker));
            } catch (CancellationException cancelled) {
                throw cancelled;
            } catch (RuntimeException malformed) {
                // A later bones array can replace this one. JSON syntax and IO errors still propagate.
                error = malformed;
            }
        }
        reader.endArray();
    }

    private static RawYsmModel.RawBone parseBone(JsonObject bObj, CubeBaker baker) {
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
                    if (uv.isJsonObject()) baker.faces(cube, uv.getAsJsonObject(), mirror);
                    else baker.box(cube, uv.getAsJsonArray(), size, mirror);
                }
                bone.cubes.add(cube);
            }
        }
        return bone;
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

        void faces(RawYsmModel.RawCube cube, JsonObject faces, boolean mirror) {
            for (Side side : Side.ORDER) {
                JsonObject face = faces.getAsJsonObject(side.uvSide(mirror).key);
                if (face == null) continue;
                JsonArray uv = face.getAsJsonArray("uv"), size = face.getAsJsonArray("uv_size");
                face(cube, side, mirror, component(uv, 0), component(uv, 1), component(size, 0), component(size, 1));
            }
        }

        private static float component(JsonArray values, int index) {
            return values == null || index >= values.size() ? 0 : values.get(index).getAsFloat();
        }

        void box(RawYsmModel.RawCube cube, JsonArray origin, float[] size, boolean mirror) {
            float left = origin.get(0).getAsFloat(), top = origin.get(1).getAsFloat();
            float width = (float) Math.floor(size[0]), height = (float) Math.floor(size[1]), depth = (float) Math.floor(size[2]);
            float front = left + depth, right = front + width, middle = top + depth;
            face(cube, Side.NORTH, mirror, front, middle, width, height);
            face(cube, Side.SOUTH, mirror, right + depth, middle, width, height);
            face(cube, Side.EAST, mirror, mirror ? right : left, middle, depth, height);
            face(cube, Side.WEST, mirror, mirror ? left : right, middle, depth, height);
            face(cube, Side.UP, mirror, front, top, width, depth);
            face(cube, Side.DOWN, mirror, right, middle, width, -depth);
        }

        void face(RawYsmModel.RawCube cube, Side side, boolean mirror,
                  float left, float top, float width, float height) {
            var face = new RawYsmModel.RawFace();
            normal.set(side.normalX, side.normalY, side.normalZ).mul(normalMatrix).normalize();
            face.normal[0] = normal.x; face.normal[1] = normal.y; face.normal[2] = normal.z;
            for (int vertex = 0; vertex < 4; vertex++) {
                var corner = corners[side.corners[vertex]];
                int offset = vertex * 3;
                face.positions[offset] = corner.x;
                face.positions[offset + 1] = corner.y;
                face.positions[offset + 2] = corner.z;
            }
            face.uvs[0] = mirror ? left : left + width;
            face.uvs[2] = mirror ? left + width : left;
            face.uvs[1] = top;
            face.uvs[5] = top + height;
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
