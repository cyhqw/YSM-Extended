package com.elfmcys.yesstevemodel.client.nativecpu;

/** Synchronous transfer of animation literals and interval descriptors; no expression evaluation. */
public final class NativeAnimationBridge {
    private NativeAnimationBridge() {}
    public static native byte[] parse(byte[] json, int type, String hash, int outputLimit);
    public static native byte[] prepare(byte[] raw, boolean normalizeForCache, int outputLimit);
}
