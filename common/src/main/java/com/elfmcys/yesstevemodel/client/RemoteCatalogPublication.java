package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.model.cache.ModelCacheStore;
import com.elfmcys.yesstevemodel.model.format.ServerModelInfo;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

/** A catalog session's IO-to-client handoff. The client takes one bounded batch per tick. */
final class RemoteCatalogPublication {
    sealed interface Entry permits Placeholder, Installation {
        String id();
        boolean authorized();
    }
    record Placeholder(String id, boolean authorized) implements Entry {}
    record Installation(String id, ServerModelInfo info, ModelCacheStore.Reference cache,
                        boolean authorized, String revision, boolean advancesProgress) implements Entry {
        Installation(String id, ServerModelInfo info, ModelCacheStore.Reference cache, boolean authorized, String revision) {
            this(id, info, cache, authorized, revision, true);
        }
    }
    record Batch(List<Entry> entries, int skipped, boolean complete) {}

    final long session;
    private final LinkedHashMap<String, Entry> pending = new LinkedHashMap<>();
    private final Set<String> requests = new HashSet<>();
    private int skipped;
    private boolean complete;
    private boolean cancelled;

    RemoteCatalogPublication(long session) { this.session = session; }

    synchronized boolean beginRequest(String id) { return !cancelled && requests.add(id); }

    synchronized void endRequest(String id) { requests.remove(id); }

    synchronized void offer(Entry entry) {
        if (cancelled) return;
        if (entry instanceof Installation installation) {
            // A quick restore may race the first delivery of this catalog entry.
            if (!installation.advancesProgress() && pending.get(entry.id()) instanceof Installation previous
                    && previous.advancesProgress()) {
                entry = new Installation(entry.id(), installation.info(), installation.cache(), entry.authorized(), installation.revision());
            }
            pending.put(entry.id(), entry);
        } else pending.putIfAbsent(entry.id(), entry);
    }

    synchronized void skip(int count) { skipped += count; }

    synchronized void complete() { complete = true; }

    synchronized void cancel() {
        cancelled = true;
        pending.clear();
        requests.clear();
    }

    synchronized @Nullable Batch take(int limit, @Nullable String preferred, @Nullable String switching) {
        if (cancelled || pending.isEmpty() && skipped == 0 && !complete) return null;
        List<Entry> entries = new ArrayList<>(Math.min(limit, pending.size()));
        Entry selected = pending.remove(preferred);
        if (selected != null) entries.add(selected);
        if (entries.size() < limit) {
            Entry next = pending.remove(switching);
            if (next != null) entries.add(next);
        }
        while (entries.size() < limit && !pending.isEmpty()) entries.add(pending.pollFirstEntry().getValue());
        Batch batch = new Batch(entries, skipped, complete && pending.isEmpty());
        skipped = 0;
        if (batch.complete()) complete = false;
        return batch;
    }
}
