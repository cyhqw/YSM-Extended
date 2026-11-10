package com.elfmcys.yesstevemodel.compat.realcamera;

public final class RealCameraCompat {

    private RealCameraCompat() {
    }

    public static boolean isLoaded() {
        return RealCameraClientBridge.isLoaded();
    }

    public static boolean isActive() {
        return RealCameraClientBridge.isActive();
    }

    public static boolean isVertexCapture(Object captureSource) {
        return RealCameraClientBridge.isVertexCapture(captureSource);
    }
}
