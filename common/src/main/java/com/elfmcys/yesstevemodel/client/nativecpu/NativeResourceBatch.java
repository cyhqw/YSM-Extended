package com.elfmcys.yesstevemodel.client.nativecpu;

import com.elfmcys.yesstevemodel.model.ModelLoadCheckpoint;
import com.elfmcys.yesstevemodel.resource.ModelPreprocessing;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Source discovery only: Rust constructs geometry, animation, metadata and cache data. */
final class NativeResourceBatch {
    private static final String[] LEGACY_ANIMATIONS = {"main", "arm", "extra", "tac", "carryon", "slashblade", "tlm"};
    private final ModelPreprocessing.Resources source;
    private final Map<String, Asset> assets = new LinkedHashMap<>();
    private final byte[] manifest;

    private static final class Asset {
        final byte[] bytes;
        int[] image;
        Asset(byte[] bytes) { this.bytes = bytes; }
    }

    private NativeResourceBatch(ModelPreprocessing.Resources source, byte[] manifest) {
        this.source = source;
        this.manifest = manifest == null ? new byte[0] : manifest;
    }

    static NativeResourceBatch collect(ModelPreprocessing.Resources source, byte[] manifest) {
        var batch = new NativeResourceBatch(source, manifest);
        if (manifest == null) batch.legacy();
        else batch.modern(JsonParser.parseString(new String(manifest, StandardCharsets.UTF_8)).getAsJsonObject());
        for (String name : source.names()) {
            if (name.startsWith("sounds/") || name.endsWith(".ogg")
                    || name.startsWith("lang/") && name.endsWith(".json")
                    || name.startsWith("functions/") && name.endsWith(".molang")) {
                ModelLoadCheckpoint.check();
                byte[] data = source.global(name);
                if (data != null) batch.assets.putIfAbsent(normalize(name), new Asset(data));
            }
        }
        // Global basename collisions and legacy texture order follow source traversal,
        // even when the same file was first requested as an avatar or GUI image.
        Map<String, Asset> ordered = new LinkedHashMap<>();
        for (String name : source.names()) {
            String key = normalize(name);
            Asset asset = batch.assets.get(key);
            if (asset != null) ordered.putIfAbsent(key, asset);
        }
        batch.assets.forEach(ordered::putIfAbsent);
        batch.assets.clear();
        batch.assets.putAll(ordered);
        ModelLoadCheckpoint.check();
        return batch;
    }

    private void modern(JsonObject root) {
        if (root.has("metadata")) {
            var metadata = root.getAsJsonObject("metadata");
            if (metadata.has("authors") && metadata.get("authors").isJsonArray()) {
                for (var value : metadata.getAsJsonArray("authors")) {
                    if (value.isJsonObject()) {
                        var author = value.getAsJsonObject();
                        if (author.has("avatar")) add(author.get("avatar").getAsString(), true);
                    }
                }
            }
        }
        if (root.has("properties")) {
            var properties = root.getAsJsonObject("properties");
            gui(properties, "gui_background");
            gui(properties, "gui_foreground");
        }
        if (root.has("files")) {
            var files = root.getAsJsonObject("files");
            if (files.has("player")) player(files.getAsJsonObject("player"));
            if (files.has("vehicles")) subEntities(files.get("vehicles"));
            if (files.has("projectiles")) subEntities(files.get("projectiles"));
        }
    }

    private void gui(JsonObject properties, String field) {
        if (!properties.has(field)) return;
        String path = properties.get(field).getAsString();
        if (!path.isEmpty() && !add(path, true)) add("background/" + field + ".png", true);
    }

    private void player(JsonObject player) {
        if (player.has("model") && player.get("model").isJsonObject()) {
            var models = player.getAsJsonObject("model");
            path(models, "main", false); path(models, "arm", false);
        }
        if (player.has("texture")) {
            JsonElement value = player.get("texture");
            Iterable<JsonElement> textures = value.isJsonArray() ? value.getAsJsonArray() : Collections.singletonList(value);
            for (var texture : textures) texture(texture);
        }
        if (player.has("animation") && player.get("animation").isJsonObject()) {
            for (var entry : player.getAsJsonObject("animation").entrySet()) add(entry.getValue().getAsString(), false);
        }
        if (player.has("animation_controllers") && player.get("animation_controllers").isJsonArray()) {
            for (var controller : player.getAsJsonArray("animation_controllers")) add(controller.getAsString(), false);
        }
    }

    private void subEntities(JsonElement section) {
        Iterable<JsonElement> values;
        if (section.isJsonObject()) values = section.getAsJsonObject().asMap().values();
        else if (section.isJsonArray()) values = section.getAsJsonArray();
        else return;
        for (var value : values) {
            if (!value.isJsonObject()) continue;
            var entity = value.getAsJsonObject();
            path(entity, "model", false);
            if (entity.has("texture")) texture(entity.get("texture"));
            path(entity, "animation", false);
            path(entity, "controller", false);
        }
    }

    private void texture(JsonElement value) {
        String path = value.isJsonPrimitive() ? value.getAsString()
                : value.isJsonObject() && value.getAsJsonObject().has("uv") ? value.getAsJsonObject().get("uv").getAsString() : null;
        if (path == null || !add(path, true) || !value.isJsonObject()) return;
        var texture = value.getAsJsonObject();
        path(texture, "specular", true); path(texture, "normal", true);
    }

    private void legacy() {
        if (!add("main.json", false)) throw new IllegalArgumentException("Legacy model missing main.json");
        if (!add("arm.json", false)) throw new IllegalArgumentException("Legacy model missing arm.json");
        List<String> textures = source.names().stream().filter(name -> name.endsWith(".png") && !name.contains("/")).toList();
        if (textures.stream().allMatch("arrow.png"::equals)) throw new IllegalArgumentException("Legacy model requires at least one texture.");
        boolean arrow = add("arrow.json", false);
        if (arrow && !textures.contains("arrow.png")) throw new IllegalArgumentException("arrow.json is present but arrow.png is missing.");
        add("info.json", false);
        for (var texture : textures) if (!texture.equals("arrow.png")) add(texture, true);
        for (var animation : LEGACY_ANIMATIONS) add(animation + ".animation.json", false);
        if (arrow) { add("arrow.png", true); add("arrow.animation.json", false); }
    }

    private void path(JsonObject object, String field, boolean image) {
        if (object.has(field)) add(object.get(field).getAsString(), image);
    }

    private boolean add(String path, boolean image) {
        if (path == null || path.isEmpty()) return false;
        ModelLoadCheckpoint.check();
        String name = normalize(path);
        Asset asset = assets.get(name);
        if (asset == null) {
            byte[] bytes = source.read(path);
            if (bytes == null) return false;
            asset = new Asset(bytes);
            assets.put(name, asset);
        }
        if (image && asset.image == null) asset.image = source.imageMetadata(asset.bytes, path);
        return true;
    }

    private static String normalize(String path) {
        if (path.startsWith("/")) path = path.substring(1);
        return path.replace('\\', '/');
    }

    long allowance() {
        long bytes = Math.max(256 * 1024L, manifest.length * 32L);
        for (var entry : assets.entrySet()) {
            Asset asset = entry.getValue();
            bytes = Math.addExact(bytes, asset.bytes.length * (asset.image != null || !entry.getKey().endsWith(".json") ? 12L : 128L));
        }
        return bytes;
    }

    byte[] parse(boolean normalizeCache, int outputLimit) {
        int[] images = new int[assets.size() * 3];
        int i = 0;
        for (var asset : assets.values()) {
            if (asset.image != null) System.arraycopy(asset.image, 0, images, i * 3, 3);
            i++;
        }
        String hash = source.finishHash();
        ModelLoadCheckpoint.check();
        return NativeResourcesBridge.parse(manifest, assets.keySet().toArray(String[]::new),
                assets.values().stream().map(asset -> asset.bytes).toArray(byte[][]::new), images, hash, normalizeCache, outputLimit);
    }
}
