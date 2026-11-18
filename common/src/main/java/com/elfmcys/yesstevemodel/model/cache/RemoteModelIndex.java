package com.elfmcys.yesstevemodel.model.cache;

import com.google.gson.Gson;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.HashSet;
import java.util.Map;
import java.util.List;
import java.util.UUID;
import java.util.Set;
import java.util.stream.Collectors;

/** Disk metadata never grants access: membership and authorization always come from this connection. */
public final class RemoteModelIndex {
    private static final Gson GSON = new Gson();
    private static final int VERSION = 1;
    private final Path file;
    private final Catalog catalog;

    public static final class Entry {
        public String object;
        public int format;
        public ModelMetadataSnapshot metadata;
        public List<String> modelIds;
        public Entry(String object, int format, ModelMetadataSnapshot metadata) {
            this.object = object; this.format = format; this.metadata = metadata;
        }
        public Entry(String object, int format, ModelMetadataSnapshot metadata, List<String> modelIds) {
            this(object, format, metadata);
            this.modelIds = List.copyOf(modelIds);
        }
    }
    private static final class Catalog {
        int version = VERSION;
        Map<String, Entry> models = new LinkedHashMap<>();
    }

    public RemoteModelIndex(Path root, String namespace) {
        if (!namespace.matches("[a-f0-9]{64}")) throw new IllegalArgumentException("Invalid remote namespace");
        file = root.resolve("remote").resolve(namespace).resolve("index.json");
        Catalog loaded = null;
        try {
            if (Files.size(file) <= 16L * 1024 * 1024) loaded = GSON.fromJson(Files.readString(file), Catalog.class);
        } catch (Exception ignored) { }
        catalog = loaded != null && loaded.version == VERSION && loaded.models != null ? loaded : new Catalog();
    }

    public Entry get(UUID hash, int format) { return catalog.models.get(hash + ":" + format); }
    public void put(UUID hash, int format, Entry entry) { catalog.models.put(hash + ":" + format, entry); }
    public void remove(UUID hash, int format) { catalog.models.remove(hash + ":" + format); }
    public void retain(Map<UUID, Integer> currentModels) {
        retain(currentModels, Set.of());
    }
    public void rememberModelIds(UUID hash, int format, List<String> ids) {
        rememberModelIds(hash, format, ids, Set.of());
    }
    public List<String> rememberModelIds(UUID hash, int format, List<String> ids, Set<String> disabledIds) {
        Entry entry = get(hash, format);
        Set<String> remembered = new LinkedHashSet<>(ids);
        // The integrated server hides disabled aliases; their cache association must survive later catalogs.
        if (entry != null && entry.modelIds != null)
            for (String id : entry.modelIds) if (disabledIds.contains(id)) remembered.add(id);
        List<String> result = List.copyOf(remembered);
        if (entry != null) entry.modelIds = result;
        return result;
    }
    public void retain(Map<UUID, Integer> currentModels, Set<String> disabledIds) {
        Set<String> keys = currentModels.entrySet().stream()
                .map(entry -> entry.getKey() + ":" + entry.getValue()).collect(Collectors.toSet());
        catalog.models.entrySet().removeIf(entry -> {
            if (keys.contains(entry.getKey())) return false;
            List<String> ids = entry.getValue().modelIds;
            // Older indexes cannot identify a now-hidden model. Preserve them while IDs are disabled.
            if (ids == null || ids.isEmpty()) return disabledIds.isEmpty();
            return ids.stream().noneMatch(disabledIds::contains);
        });
    }
    public void save() throws IOException { ModelCacheStore.writeAtomic(file, GSON.toJson(catalog).getBytes(StandardCharsets.UTF_8)); }

    static Set<String> referencedObjects(Path root) throws IOException {
        Set<String> objects = new HashSet<>();
        Path remote = root.resolve("remote");
        if (Files.notExists(remote)) return objects;
        try (var directories = Files.newDirectoryStream(remote)) {
            for (Path directory : directories) {
                if (!directory.getFileName().toString().matches("[a-f0-9]{64}")) continue;
                Path index = directory.resolve("index.json");
                if (Files.notExists(index)) continue;
                try {
                    if (Files.size(index) > 16L * 1024 * 1024) throw new IOException("Remote index is too large: " + index);
                    var json = com.google.gson.JsonParser.parseString(Files.readString(index)).getAsJsonObject();
                    if (json.get("version").getAsInt() != VERSION || !json.get("models").isJsonObject())
                        throw new IOException("Unsupported remote index: " + index);
                    Catalog catalog = GSON.fromJson(json, Catalog.class);
                    for (Entry entry : catalog.models.values()) {
                        if (entry == null || entry.object == null || !entry.object.matches("[a-f0-9]{64}"))
                            throw new IOException("Invalid remote cache reference: " + index);
                        objects.add(entry.object);
                    }
                } catch (RuntimeException error) {
                    // An unreadable index is not evidence that its objects are unused.
                    throw new IOException("Cannot inspect remote cache references: " + index, error);
                }
            }
        }
        return objects;
    }

    public static String namespace(String serverAddress, long directoryId, byte[] serverKey) {
        byte[] address = serverAddress.toLowerCase(java.util.Locale.ROOT).getBytes(StandardCharsets.UTF_8);
        byte[] keyDigest = ModelCacheStore.digest(serverKey).getBytes(StandardCharsets.US_ASCII);
        ByteBuffer identity = ByteBuffer.allocate(4 + address.length + 8 + keyDigest.length);
        identity.putInt(address.length).put(address).putLong(directoryId).put(keyDigest);
        return ModelCacheStore.digest(identity.array());
    }
}
