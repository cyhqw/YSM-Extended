package com.elfmcys.yesstevemodel.model.cache;

import java.util.Objects;

/** Owns a decompressed array and its reservation. Do not retain data after close. */
public final class ModelPayload implements AutoCloseable {
    private byte[] data;
    private final DecompressionBudget.Lease lease;

    public ModelPayload(byte[] data, DecompressionBudget.Lease lease) {
        this.data = Objects.requireNonNull(data);
        this.lease = Objects.requireNonNull(lease);
    }

    public synchronized byte[] data() {
        if (data == null) throw new IllegalStateException("Model payload is closed");
        return data;
    }

    @Override
    public synchronized void close() {
        if (data != null) {
            data = null;
            lease.close();
        }
    }
}
