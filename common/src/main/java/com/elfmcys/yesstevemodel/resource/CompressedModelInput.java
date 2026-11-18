package com.elfmcys.yesstevemodel.resource;

import java.util.Objects;

/** A decrypted model body. Container validation and encryption remain with its Java source. */
public record CompressedModelInput(byte[] bytes, int offset, int length, Compression compression,
                                   int format, boolean embeddedFormat, Footer footer, long expectedLength) {
    public enum Compression { NONE, ZSTD, YSM_ZSTD }
    public enum Footer { NONE, STANDALONE, CACHE }

    public CompressedModelInput {
        Objects.requireNonNull(bytes);
        Objects.requireNonNull(compression);
        Objects.requireNonNull(footer);
        Objects.checkFromIndexSize(offset, length, bytes.length);
        if (expectedLength < -1) throw new IllegalArgumentException("Invalid expected model length");
    }
}
