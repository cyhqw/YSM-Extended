package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;

/** Worker-local client hook. Shared import/export and dedicated servers use the Java readers. */
public interface ModelPreprocessing {
    ThreadLocal<ModelPreprocessing> CURRENT = new ThreadLocal<>();
    RawYsmModel.RawGeometry geometry(byte[] json, int modelType, String hash);
    default RawYsmModel.RawAnimationFile animations(byte[] json, int type, String hash) { return null; }
    default PreprocessedModel model(CompressedModelInput input, boolean normalizeCache) { return null; }
    /** Optional crypto-3 source envelope and normalized model processing on the current worker. */
    default EncryptedModel modelEncrypted(byte[] input) { return null; }
    default PreprocessedModel resources(Resources source, byte[] manifest) { return null; }
    /** Optional compression inside a client loading scope; shared/server callers retain Java Zstd. */
    default byte[] compressCacheBody(byte[] input, int offset, int length) { return null; }
    default void offerPreparedCache(java.nio.file.Path file, PreprocessedModel model) {}
    boolean allowNative();

    record EncryptedModel(PreprocessedModel prepared, CompressedModelInput frame) {}

    /** Java owns source traversal, reads, image codecs and the historical folder digest. */
    interface Resources {
        java.util.List<String> names();
        byte[] read(String path);
        byte[] global(String path);
        int[] imageMetadata(byte[] data, String path);
        String finishHash();
    }
}
