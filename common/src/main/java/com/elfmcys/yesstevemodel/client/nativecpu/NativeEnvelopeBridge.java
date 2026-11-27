package com.elfmcys.yesstevemodel.client.nativecpu;

/** One synchronous crypto-3 call; admission runs on the loading worker before decompression. */
final class NativeEnvelopeBridge {
    private NativeEnvelopeBridge() {}
    record Result(byte[] model, byte[] frame) {}

    /** The callback returns an admitted output limit, or zero to request Java fallback. */
    static native Result decryptAndParse(byte[] input, java.util.function.LongUnaryOperator admission);
}
