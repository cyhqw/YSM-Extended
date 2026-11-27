package com.elfmcys.yesstevemodel.model.cache;

import com.google.gson.Gson;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.math.BigDecimal;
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
            return readCatalog(file, version, type);
        } catch (RuntimeException error) {
            throw new IOException("Cannot read model catalog: " + file, error);
        }
    }

    /** Validate the envelope while Gson binds it, without allocating an intermediate JSON tree. */
    static <T> T readCatalog(Path file, int version, Class<T> type) throws IOException {
        try (CatalogReader reader = new CatalogReader(Files.newBufferedReader(file, StandardCharsets.UTF_8))) {
            T catalog = GSON.fromJson(reader, type);
            if (catalog == null || !reader.versionRead || reader.version != version || !reader.modelsObject) {
                throw new IOException("Unsupported model catalog: " + file);
            }
            if (reader.peek() != JsonToken.END_DOCUMENT) {
                throw new IOException("Trailing data in model catalog: " + file);
            }
            return catalog;
        }
    }

    private static final class CatalogReader extends JsonReader {
        private boolean versionRead;
        private int version;
        private boolean modelsObject;
        private int depth;
        private boolean readingVersion;

        private CatalogReader(Reader input) {
            super(input);
        }

        @Override
        public String nextName() throws IOException {
            String name = super.nextName();
            if (depth == 1) {
                readingVersion = name.equals("version");
                if (readingVersion) versionRead = false;
                else if (name.equals("models")) modelsObject = peek() == JsonToken.BEGIN_OBJECT;
            }
            return name;
        }

        @Override
        public int nextInt() throws IOException {
            int value;
            if (depth == 1 && readingVersion && peek() == JsonToken.STRING) {
                // Preserve the old string conversion: "3.0" and "3e0" are not integer strings.
                value = Integer.parseInt(super.nextString());
            } else if (depth == 1 && readingVersion && peek() == JsonToken.NUMBER) {
                // Avoid both truncation/wrapping and nextInt's double rounding near an integer.
                String number = super.nextString();
                try {
                    value = Integer.parseInt(number);
                } catch (NumberFormatException decimalOrExponent) {
                    value = new BigDecimal(number).intValueExact();
                }
            } else {
                value = super.nextInt();
            }
            if (depth == 1 && readingVersion) {
                version = value;
                versionRead = true;
            }
            return value;
        }

        @Override
        public void beginObject() throws IOException {
            super.beginObject();
            depth++;
        }

        @Override
        public void endObject() throws IOException {
            super.endObject();
            depth--;
        }

        @Override
        public void beginArray() throws IOException {
            super.beginArray();
            depth++;
        }

        @Override
        public void endArray() throws IOException {
            super.endArray();
            depth--;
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
