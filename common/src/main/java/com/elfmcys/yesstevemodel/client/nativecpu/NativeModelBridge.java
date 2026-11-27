package com.elfmcys.yesstevemodel.client.nativecpu;

import java.nio.ByteBuffer;

/** Versioned, synchronous JNI transport. All buffers remain owned by Java. */
public final class NativeModelBridge {
    private NativeModelBridge() {}
    public static native int abiVersion();
    public static native boolean decodeWebpRgbaInto(byte[] input, ByteBuffer output, int width, int height);
    public static native long modelBodySize(byte[] input, int compression);
    /** compression: 0=raw, 1=standard Zstd, 2=YSM Zstd; footer: 0=none, 1=.ysm, 2=cache. */
    public static native byte[] parseModelBody(byte[] input, int compression, int format,
                                              boolean embeddedFormat, int footerKind, long expectedLength,
                                              int decompressedLimit, int outputLimit, boolean normalizeCache);
    /** Runtime cache reads omit the cache body; import/normalization uses parseModelBody. */
    public static native byte[] parseModelBodyForRuntime(byte[] input, int compression, int format,
                                                        boolean embeddedFormat, int footerKind, long expectedLength,
                                                        int decompressedLimit, int outputLimit, boolean normalizeCache);
    /** Cold normalization returns a compressed private-cache frame and compact assembly tables. */
    public static native byte[] parseModelBodyForCache(byte[] input, int compression, int format,
                                                      boolean embeddedFormat, int footerKind, long expectedLength,
                                                      int decompressedLimit, int outputLimit, boolean normalizeCache);
    public static native byte[] decompressModelBody(byte[] input, int compression, long expectedLength,
                                                    int decompressedLimit);
    /** Standard checksum-bearing Zstd frame for private caches, never the legacy YSM wire codec. */
    public static native byte[] compressModelBody(byte[] input, int offset, int length, int level, int outputLimit);
    public static native byte[] parseGeometry(byte[] json, int modelType, int outputLimit);
    public static native byte[] bakeGeometry(int[] boneCubes, int[] cubeFaces, float[] faces, byte[] flags, boolean allCutout);
    public static native int prepareMesh(ByteBuffer geometry, ByteBuffer input, ByteBuffer output,
                                         int part, int packedLight, int fullBright);
    /** Copy a prepared little-endian output directly into owned Java snapshot arrays. */
    public static native void copyMesh(ByteBuffer output, int start, int capacity,
                                       float[] vertices, int[] lights, boolean[] cullable);
}
