package com.elfmcys.yesstevemodel.model.cache;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;

/** Persists a versioned catalog envelope without knowing either repository's model metadata. */
public final class ModelCatalogStore<T> {
    private static final Gson GSON = new Gson();
    private final Path file;
    private final int version;
    private final Class<T> type;
    private volatile T loaded;
    private long size = -1;
    private long modified = -1;

    public ModelCatalogStore(Path file, int version, Class<T> type) {
        this.file = file;
        this.version = version;
        this.type = type;
    }

    @Nullable
    public synchronized T read() throws IOException {
        if (!Files.isRegularFile(file)) return null;
        BasicFileAttributes attributes = Files.readAttributes(file, BasicFileAttributes.class);
        if (loaded != null && attributes.size() == size
                && attributes.lastModifiedTime().toMillis() == modified) return loaded;
        T catalog = readFresh();
        remember(catalog, attributes);
        return catalog;
    }

    /** Cleanup must inspect persisted references, never substitute an empty catalog on an error. */
    @Nullable
    public synchronized T readFresh() throws IOException {
        if (Files.notExists(file)) return null;
        try {
            JsonObject json = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), JsonObject.class);
            if (json == null || !json.has("version") || json.get("version").getAsInt() != version
                    || !json.has("models") || !json.get("models").isJsonObject()) {
                throw new IOException("Unsupported model catalog: " + file);
            }
            return GSON.fromJson(json, type);
        } catch (RuntimeException error) {
            throw new IOException("Cannot read model catalog: " + file, error);
        }
    }

    public synchronized void write(T catalog) throws IOException {
        ModelCacheStore.writeAtomic(file, GSON.toJson(catalog).getBytes(StandardCharsets.UTF_8));
        remember(catalog, Files.readAttributes(file, BasicFileAttributes.class));
    }

    @Nullable
    public T peek() {
        return loaded;
    }

    public synchronized void remember(T catalog) {
        loaded = catalog;
    }

    private void remember(T catalog, BasicFileAttributes attributes) {
        loaded = catalog;
        size = attributes.size();
        modified = attributes.lastModifiedTime().toMillis();
    }
}
