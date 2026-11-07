package com.elfmcys.yesstevemodel.model.cache;

import java.util.Objects;
import java.util.function.Supplier;

/** Accounts for decompressed bytes until the consumer releases its payload. */
public final class DecompressionBudget {
    public static final long DEFAULT_MODEL_BYTES = 512L * 1024 * 1024;
    public static final long DEFAULT_TOTAL_BYTES = 1024L * 1024 * 1024;
    private static final DecompressionBudget SHARED = new DecompressionBudget(
            () -> new Limits(DEFAULT_MODEL_BYTES, DEFAULT_TOTAL_BYTES));

    public record Limits(long modelBytes, long totalBytes) {
        public Limits {
            if (modelBytes <= 0 || totalBytes <= 0) {
                throw new IllegalArgumentException("Decompression limits must be positive");
            }
        }
    }

    private volatile Supplier<Limits> limitsSupplier;
    private long reservedBytes;

    public DecompressionBudget(Supplier<Limits> limitsSupplier) {
        this.limitsSupplier = Objects.requireNonNull(limitsSupplier);
    }

    public static DecompressionBudget shared() {
        return SHARED;
    }

    /** Configuration may raise the model default, but cannot bypass heap safety limits. */
    public static void setLimitsSupplier(Supplier<Limits> supplier) {
        SHARED.limitsSupplier = Objects.requireNonNull(supplier);
        synchronized (SHARED) {
            SHARED.notifyAll();
        }
    }

    public Limits limits() {
        Limits requested = Objects.requireNonNull(limitsSupplier.get());
        long heap = Runtime.getRuntime().maxMemory();
        long total = Math.min(requested.totalBytes(), Math.min(DEFAULT_TOTAL_BYTES, heap / 3));
        long model = Math.min(requested.modelBytes(), Math.min(heap / 4, total));
        return new Limits(model, total);
    }

    public int checkModelSize(long size) {
        if (size < 0 || size > Math.min(limits().modelBytes(), Integer.MAX_VALUE - 8L)) {
            throw new IllegalArgumentException("Decompressed model exceeds the configured memory limit: " + size);
        }
        return (int) size;
    }

    public synchronized long reservedBytes() {
        return reservedBytes;
    }

    /** Optional nested consumers must not wait while retaining their parent model's reservation. */
    public synchronized Lease tryReserve(long bytes) {
        checkModelSize(bytes);
        Limits limits = limits();
        if (bytes > limits.totalBytes() - reservedBytes) return null;
        reservedBytes += bytes;
        return new Lease(this, bytes);
    }

    /** Waits without polling the worker queue; cancellation interrupts the wait. */
    public synchronized Lease reserve(long bytes) {
        checkModelSize(bytes);
        while (true) {
            com.elfmcys.yesstevemodel.model.ModelLoadCheckpoint.check();
            Limits limits = limits();
            if (bytes > limits.modelBytes() || bytes > limits.totalBytes()) {
                throw new IllegalArgumentException("Decompressed model exceeds the configured memory limit: " + bytes);
            }
            if (bytes <= limits.totalBytes() - reservedBytes) {
                reservedBytes += bytes;
                return new Lease(this, bytes);
            }
            try {
                // Suppliers may observe live config changes without another setter call.
                wait(250L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for decompression memory", e);
            }
        }
    }

    public static final class Lease implements AutoCloseable {
        private final DecompressionBudget owner;
        private long bytes;
        private boolean closed;

        private Lease(DecompressionBudget owner, long bytes) {
            this.owner = owner;
            this.bytes = bytes;
        }

        /** Shrinking never waits. Growth fails rather than deadlocking concurrent owners. */
        public void resize(long newBytes) {
            synchronized (owner) {
                if (closed) throw new IllegalStateException("Decompression lease is closed");
                owner.checkModelSize(newBytes);
                long growth = newBytes - bytes;
                if (growth > 0 && growth > owner.limits().totalBytes() - owner.reservedBytes) {
                    throw new IllegalStateException("Insufficient decompression memory to grow a retained payload");
                }
                owner.reservedBytes += growth;
                bytes = newBytes;
                owner.notifyAll();
            }
        }

        @Override
        public void close() {
            synchronized (owner) {
                if (!closed) {
                    closed = true;
                    owner.reservedBytes -= bytes;
                    owner.notifyAll();
                }
            }
        }
    }
}
