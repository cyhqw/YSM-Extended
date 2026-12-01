package com.elfmcys.yesstevemodel.client;

public record ModelTransferProgress(String modelId, Stage stage, int receivedBytes, int totalBytes,
                                    int chunkOffset, long arrivalNanos) {
    public enum Stage { QUEUED, RECEIVING, PROCESSING, UNAVAILABLE }

    static ModelTransferProgress queued(String id) {
        return new ModelTransferProgress(id, Stage.QUEUED, 0, 0, 0, 0L);
    }

    static ModelTransferProgress received(String id, int offset, int received, int total) {
        return new ModelTransferProgress(id, received == total ? Stage.PROCESSING : Stage.RECEIVING,
                received, total, offset, System.nanoTime());
    }

    static ModelTransferProgress unavailable(String id) {
        return new ModelTransferProgress(id, Stage.UNAVAILABLE, 0, 0, 0, 0L);
    }

    public int percent() {
        return totalBytes == 0 ? 0 : (int) (100L * receivedBytes / totalBytes);
    }

    public float fraction() {
        return totalBytes == 0 ? 0 : (float) receivedBytes / totalBytes;
    }
}
