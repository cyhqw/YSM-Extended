package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;

import java.util.Objects;
import java.util.function.Supplier;

/** One worker's parsed model, its source catalog view and the matching format32 cache body. */
public final class PreprocessedModel {
    private final RawYsmModel runtime;
    private final RawYsmModel catalog;
    private byte[] cacheBody;
    private Supplier<byte[]> cacheBodySource;
    private final CompressedCache compressedCache;
    private final String sourceContentId;
    private final long estimatedBytes;

    public PreprocessedModel(RawYsmModel runtime, RawYsmModel catalog, byte[] cacheBody,
                             String sourceContentId, long estimatedBytes) {
        this.runtime = Objects.requireNonNull(runtime);
        this.catalog = Objects.requireNonNull(catalog);
        this.cacheBody = Objects.requireNonNull(cacheBody);
        this.compressedCache = null;
        this.sourceContentId = sourceContentId;
        this.estimatedBytes = estimatedBytes;
        runtime.preprocessed = this;
        catalog.preprocessed = this;
    }

    /** Hot cache reads keep the encoded source until a serialized-body consumer needs it. */
    public PreprocessedModel(RawYsmModel runtime, RawYsmModel catalog, Supplier<byte[]> cacheBodySource,
                             String sourceContentId, long estimatedBytes) {
        this(runtime, catalog, cacheBodySource, null, sourceContentId, estimatedBytes);
    }

    /** The worker owns the frame; ordinary serialized-body consumers materialize it only when needed. */
    public PreprocessedModel(RawYsmModel runtime, RawYsmModel catalog, Supplier<byte[]> cacheBodySource,
                             CompressedCache compressedCache, String sourceContentId, long estimatedBytes) {
        this.runtime = Objects.requireNonNull(runtime);
        this.catalog = Objects.requireNonNull(catalog);
        this.cacheBodySource = Objects.requireNonNull(cacheBodySource);
        this.compressedCache = compressedCache;
        this.sourceContentId = sourceContentId;
        this.estimatedBytes = estimatedBytes;
        runtime.preprocessed = this;
        catalog.preprocessed = this;
    }

    public RawYsmModel runtime() { return runtime; }
    public RawYsmModel catalog() { return catalog; }
    public CompressedCache compressedCache() { return compressedCache; }

    /** Content identity is SHA256 of the big-endian format32 prefix and the uncompressed cache body. */
    public record CompressedCache(byte[] frame, int rawLength, String contentId) {
        public CompressedCache {
            Objects.requireNonNull(frame);
            Objects.requireNonNull(contentId);
            if (rawLength < 0 || !contentId.matches("[a-f0-9]{64}")) {
                throw new IllegalArgumentException("Invalid precompressed model cache metadata");
            }
        }
    }
    public synchronized byte[] cacheBody() {
        if (cacheBody == null) {
            cacheBody = Objects.requireNonNull(cacheBodySource.get());
            cacheBodySource = null;
        }
        return cacheBody;
    }
    public String sourceContentId() { return sourceContentId; }
    public long estimatedBytes() { return estimatedBytes; }
}
