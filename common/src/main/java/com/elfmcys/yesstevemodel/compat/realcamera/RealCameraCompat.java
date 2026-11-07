package com.elfmcys.yesstevemodel.compat.realcamera;

import dev.architectury.injectables.annotations.ExpectPlatform;

public final class RealCameraCompat {

    private RealCameraCompat() {
    }

    @ExpectPlatform
    public static boolean isLoaded() {
        throw new AssertionError();
    }

    @ExpectPlatform
    public static boolean isActive() {
        throw new AssertionError();
    }

    public static boolean isVertexCapture(Object captureSource) {
        return RealCameraClientBridge.isVertexCapture(captureSource);
    }
}
