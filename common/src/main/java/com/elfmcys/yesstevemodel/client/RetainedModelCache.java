package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.client.model.ModelAssembly;

import java.util.LinkedHashMap;
import java.util.Set;
import java.util.function.Consumer;

/** Owns only idle model resources, never player entities or their animation state. Client thread only. */
final class RetainedModelCache {
    private record Entry(String revision, ModelAssembly model, long bytes) {}
    private final LinkedHashMap<String, Entry> entries = new LinkedHashMap<>();
    private final int maxEntries;
    private final long maxBytes;
    private final Consumer<ModelAssembly> release;
    private long bytes;

    RetainedModelCache(int maxEntries, long maxBytes, Consumer<ModelAssembly> release) {
        this.maxEntries = maxEntries;
        this.maxBytes = maxBytes;
        this.release = release;
    }

    void put(String id, String revision, ModelAssembly model, long estimatedBytes) {
        discard(id);
        if (estimatedBytes <= 0 || estimatedBytes > maxBytes || maxEntries <= 0) {
            release.accept(model);
            return;
        }
        entries.put(id, new Entry(revision, model, estimatedBytes));
        bytes += estimatedBytes;
        while (entries.size() > maxEntries || bytes > maxBytes) discard(entries.keySet().iterator().next());
    }

    ModelAssembly take(String id, String revision) {
        Entry entry = entries.remove(id);
        if (entry == null) return null;
        bytes -= entry.bytes();
        if (entry.revision().equals(revision)) return entry.model();
        release.accept(entry.model());
        return null;
    }

    private void discard(String id) {
        Entry entry = entries.remove(id);
        if (entry != null) {
            bytes -= entry.bytes();
            release.accept(entry.model());
        }
    }

    void clear() {
        while (!entries.isEmpty()) discard(entries.keySet().iterator().next());
    }

    void retainIds(Set<String> ids) {
        for (String id : entries.keySet().toArray(String[]::new)) {
            if (!ids.contains(id)) discard(id);
        }
    }
}
