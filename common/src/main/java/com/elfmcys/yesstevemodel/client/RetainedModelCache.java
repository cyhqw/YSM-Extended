package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.client.model.ModelAssembly;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** Owns only idle model resources, never player entities or their animation state. Client thread only. */
final class RetainedModelCache {
    enum Admission { RETAINED, FAST_REBUILD, OVER_BUDGET, LOWER_BENEFIT }
    private record Entry(String revision, ModelAssembly model, long bytes, long rebuildNanos) {}
    private final LinkedHashMap<String, Entry> entries = new LinkedHashMap<>();
    private final LongSupplier byteBudget;
    private final LongSupplier minimumRebuildNanos;
    private final Consumer<ModelAssembly> release;
    private long bytes;
    private String preferredId;

    RetainedModelCache(long maxBytes, long minimumRebuildNanos, Consumer<ModelAssembly> release) {
        this(() -> maxBytes, () -> minimumRebuildNanos, release);
    }

    RetainedModelCache(LongSupplier byteBudget, LongSupplier minimumRebuildNanos, Consumer<ModelAssembly> release) {
        this.byteBudget = byteBudget;
        this.minimumRebuildNanos = minimumRebuildNanos;
        this.release = release;
    }

    Admission put(String id, String revision, ModelAssembly model, long estimatedBytes) {
        discard(id);
        long budget = budgetBytes();
        trim(budget);
        if (estimatedBytes <= 0 || estimatedBytes > budget) {
            release.accept(model);
            return Admission.OVER_BUDGET;
        }
        long rebuildNanos = model.getRebuildNanos();
        if (rebuildNanos < Math.max(0, minimumRebuildNanos.getAsLong())) {
            release.accept(model);
            return Admission.FAST_REBUILD;
        }
        entries.put(id, new Entry(revision, model, estimatedBytes, rebuildNanos));
        bytes += estimatedBytes;
        trim(budget);
        return entries.containsKey(id) ? Admission.RETAINED : Admission.LOWER_BENEFIT;
    }

    long budgetBytes() { return Math.max(0, byteBudget.getAsLong()); }
    void prefer(String id) { preferredId = id; }

    private void trim(long budget) {
        for (String id : entries.keySet().toArray(String[]::new)) {
            if (entries.get(id).bytes() > budget) discard(id);
        }
        while (bytes > budget) {
            // Spend limited memory on the most avoided rebuild time per byte. Equal
            // scores prefer the slower model, then the oldest retained entry.
            String victim = entries.entrySet().stream().min((left, right) -> {
                int preferred = Boolean.compare(left.getKey().equals(preferredId), right.getKey().equals(preferredId));
                return preferred != 0 ? preferred : compareBenefit(left.getValue(), right.getValue());
            })
                    .map(Map.Entry::getKey).orElseThrow();
            discard(victim);
        }
    }

    private static int compareBenefit(Entry left, Entry right) {
        int density = Double.compare(left.rebuildNanos() / (double) left.bytes(), right.rebuildNanos() / (double) right.bytes());
        return density != 0 ? density : Long.compare(left.rebuildNanos(), right.rebuildNanos());
    }

    ModelAssembly take(String id, String revision) {
        trim(budgetBytes());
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
        preferredId = null;
    }

    void retainIds(Set<String> ids) {
        for (String id : entries.keySet().toArray(String[]::new)) {
            if (!ids.contains(id)) discard(id);
        }
    }
}
