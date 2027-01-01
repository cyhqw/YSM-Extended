package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.elfmcys.yesstevemodel.client.wheel.WheelPreset;
import java.util.List;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Local preferences for one connection, independent of player entities and model cache hashes. */
final class ClientProfileStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final long SAVE_INTERVAL_NANOS = 1_000_000_000L;
    private final Path root;
    private final Map<String, Map<String, Float>> models = new HashMap<>();
    private final Map<String, List<WheelPreset>> wheels = new HashMap<>();
    private String scope;
    private String context;
    private Path file;
    private String modelId;
    private String textureId;
    private boolean forceDisabled;
    private boolean animationLocked;
    private boolean dirty;
    private boolean preserveOriginal;
    private long lastSave;

    ClientProfileStore(Path root) { this.root = root; }

    synchronized void open(String scope) {
        close();
        if (scope == null) return;
        this.scope = scope;
        // A late render callback from even the same server's previous connection is obsolete.
        this.context = UUID.randomUUID().toString();
        this.file = root.resolve("client_profiles").resolve(hash(scope) + ".json");
        this.lastSave = System.nanoTime();
        boolean existing = Files.exists(file);
        Path source = existing ? file : root.resolve("client_selection.json");
        if (!Files.isRegularFile(source)) return;
        try {
            JsonObject json = JsonParser.parseString(Files.readString(source)).getAsJsonObject();
            modelId = string(json, "model_id");
            textureId = string(json, "texture_id");
            if (existing) {
                forceDisabled = bool(json, "force_disabled");
                animationLocked = bool(json, "animation_locked");
                if (json.get("quick_wheels") instanceof JsonObject layouts) {
                    layouts.entrySet().forEach(entry -> {
                        try { wheels.put(entry.getKey(), List.of(GSON.fromJson(entry.getValue(), WheelPreset[].class))); }
                        catch (RuntimeException error) { YesSteveModel.LOGGER.warn("Invalid quick wheel for {}", entry.getKey(), error); }
                    });
                }
                if (json.has("models")) {
                    for (var model : json.getAsJsonObject("models").entrySet()) {
                        Map<String, Float> values = new HashMap<>();
                        for (var variable : model.getValue().getAsJsonObject().entrySet()) {
                            JsonElement value = variable.getValue();
                            if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
                                float number = value.getAsFloat();
                                if (Float.isFinite(number)) values.put(variable.getKey(), number);
                            }
                        }
                        models.put(model.getKey(), values);
                    }
                }
            } else {
                // Seed new scopes from the old global selection without modifying it.
                dirty = modelId != null && textureId != null;
            }
        } catch (Exception error) {
            modelId = textureId = null;
            forceDisabled = animationLocked = false;
            models.clear();
            preserveOriginal = existing;
            YesSteveModel.LOGGER.warn("[YSM] Failed to read local player profile {}", source, error);
        }
    }

    synchronized void close() {
        flush();
        scope = context = modelId = textureId = null;
        file = null;
        forceDisabled = animationLocked = dirty = preserveOriginal = false;
        models.clear();
        wheels.clear();
    }

    synchronized List<WheelPreset> wheel(String model) { return wheels.get(model); }

    synchronized void saveWheel(String expectedContext, String model, List<WheelPreset> slots) {
        if (context == null || !context.equals(expectedContext)) return;
        if (slots == null) wheels.remove(model); else wheels.put(model, List.copyOf(slots));
        dirty = true;
    }

    synchronized String contextKey() { return context; }
    synchronized String getModelId() { return modelId; }
    synchronized String getTextureId() { return textureId; }
    synchronized boolean isForceDisabled() { return forceDisabled; }
    synchronized boolean isAnimationLocked() { return animationLocked; }

    synchronized void saveSelection(String model, String texture) {
        if (context == null || model == null || texture == null) return;
        if (!Objects.equals(modelId, model) || !Objects.equals(textureId, texture)) {
            modelId = model;
            textureId = texture;
            dirty = true;
        }
        flush();
    }

    synchronized Map<String, Float> getModelSettings(String model) {
        Map<String, Float> values = models.get(model);
        return values == null ? Map.of() : Map.copyOf(values);
    }

    synchronized void saveModelSettings(String expectedContext, String model, Map<String, Float> values) {
        if (context == null || !context.equals(expectedContext) || model == null || model.isBlank()) return;
        for (var entry : values.entrySet()) {
            Float value = entry.getValue();
            if (entry.getKey() == null || value == null || !Float.isFinite(value)) continue;
            Map<String, Float> saved = models.computeIfAbsent(model, ignored -> new HashMap<>());
            if (!Objects.equals(saved.put(entry.getKey(), value), value)) dirty = true;
        }
    }

    synchronized void setForceDisabled(boolean disabled) {
        if (context != null && forceDisabled != disabled) {
            forceDisabled = disabled;
            dirty = true;
        }
    }

    synchronized void setAnimationLocked(boolean locked) {
        if (context != null && animationLocked != locked) {
            animationLocked = locked;
            dirty = true;
        }
    }

    synchronized void tick() {
        if (dirty && System.nanoTime() - lastSave >= SAVE_INTERVAL_NANOS) flush();
    }

    synchronized void flush() {
        if (!dirty || file == null) return;
        lastSave = System.nanoTime();
        Path temporary = null;
        try {
            Files.createDirectories(file.getParent());
            if (preserveOriginal) {
                Files.copy(file, file.resolveSibling(file.getFileName() + ".broken-" + UUID.randomUUID()));
                preserveOriginal = false;
            }
            JsonObject json = new JsonObject();
            json.addProperty("version", 1);
            json.addProperty("scope", scope);
            json.addProperty("model_id", modelId);
            json.addProperty("texture_id", textureId);
            json.addProperty("force_disabled", forceDisabled);
            json.addProperty("animation_locked", animationLocked);
            json.add("models", GSON.toJsonTree(models));
            if (!wheels.isEmpty()) json.add("quick_wheels", GSON.toJsonTree(wheels));
            temporary = Files.createTempFile(file.getParent(), file.getFileName().toString(), ".tmp");
            Files.writeString(temporary, GSON.toJson(json), StandardCharsets.UTF_8);
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
            dirty = false;
        } catch (IOException error) {
            YesSteveModel.LOGGER.warn("[YSM] Failed to save local player profile {}", file, error);
        } finally {
            if (temporary != null) {
                try { Files.deleteIfExists(temporary); } catch (IOException ignored) { }
            }
        }
    }

    private static String string(JsonObject json, String key) {
        JsonElement value = json.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                ? value.getAsString() : null;
    }

    private static boolean bool(JsonObject json, String key) {
        JsonElement value = json.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean()
                && value.getAsBoolean();
    }

    private static String hash(String scope) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(scope.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
