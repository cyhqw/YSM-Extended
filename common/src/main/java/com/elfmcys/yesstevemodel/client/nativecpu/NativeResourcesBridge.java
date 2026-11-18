package com.elfmcys.yesstevemodel.client.nativecpu;

/** One selected model's source assets, with image dimensions already read by Java. */
public final class NativeResourcesBridge {
    private NativeResourcesBridge() {}
    public static native byte[] parse(byte[] manifest, String[] names, byte[][] data, int[] imageInfo,
                                      String folderHash, boolean normalizeCache, int outputLimit);
}
