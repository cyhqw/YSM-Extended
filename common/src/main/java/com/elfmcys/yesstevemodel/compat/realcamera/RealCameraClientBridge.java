package com.elfmcys.yesstevemodel.compat.realcamera;

import com.elfmcys.yesstevemodel.compat.motion.OptionalMotionApi;

public final class RealCameraClientBridge {
    private static final String CORE = "com.xtracr.realcamera.RealCameraCore";
    private RealCameraClientBridge() { }
    public static boolean isLoaded() { return OptionalMotionApi.loaded("realcamera", CORE); }
    public static boolean isActive() {
        return isLoaded() && OptionalMotionApi.truth(OptionalMotionApi.callStatic(CORE, "isActive"));
    }

    public static boolean isVertexCapture(Object captureSource) {
        // 26.2 collectors are SubmitNodeStorage/RoutingSubmitCollector, not the catcher object.
        return RealCameraCapture.isCapturing() || captureSource != null && isLoaded()
                && OptionalMotionApi.instance("com.xtracr.realcamera.renderer.MultiVertexCatcher", captureSource);
    }
}
