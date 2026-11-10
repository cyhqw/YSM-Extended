package com.elfmcys.yesstevemodel.compat.optifine;

/** Retains the unsupported-integration fallback shared by both loaders. */
public final class OptiFineDetector {

    private OptiFineDetector() {
    }

    public static boolean isOptifinePresent() {
        return false;
    }
}
