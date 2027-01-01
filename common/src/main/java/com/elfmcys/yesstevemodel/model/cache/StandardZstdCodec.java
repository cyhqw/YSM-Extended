package com.elfmcys.yesstevemodel.model.cache;

import com.elfmcys.yesstevemodel.zstd.ZstdUtil;

import java.nio.ByteBuffer;

/** Internal cache frames use standard Zstd, independently of the legacy YSM wire codec. */
public final class StandardZstdCodec {
    private StandardZstdCodec() {}

    public static byte[] compress(byte[] input) {
        return compress(input, 0, input.length);
    }

    public static byte[] compress(byte[] input, int offset, int length) {
        java.util.Objects.checkFromIndexSize(offset, length, input.length);
        return ZstdUtil.compressStandard(input, offset, length, 3);
    }

    static ByteBuffer compressFrame(byte[] input, int offset, int length) {
        return ZstdUtil.compressStandardFrame(input, offset, length, 3);
    }

    public static ModelPayload decompress(byte[] input, int offset, int length, long expectedRawLength) {
        if (expectedRawLength < 0) throw new IllegalArgumentException("Negative cache payload length");
        return ZstdUtil.decompressLeased(input, offset, length, expectedRawLength, true);
    }

    public static ModelPayload decompressIfBudgetAvailable(byte[] input, int offset, int length, long expectedRawLength) {
        if (expectedRawLength < 0) throw new IllegalArgumentException("Negative cache payload length");
        return ZstdUtil.decompressLeased(input, offset, length, expectedRawLength, true, false);
    }

    public static ModelPayload decompress(byte[] input, long expectedRawLength) {
        return decompress(input, 0, input.length, expectedRawLength);
    }
}
