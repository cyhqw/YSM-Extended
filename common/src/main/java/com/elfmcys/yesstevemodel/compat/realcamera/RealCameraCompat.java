package com.elfmcys.yesstevemodel.compat.realcamera;

import net.minecraft.client.renderer.MultiBufferSource;

public final class RealCameraCompat {

    private RealCameraCompat() {
    }

    public static boolean isLoaded() {
        return RealCameraClientBridge.isLoaded();
    }

    public static boolean isActive() {
        return RealCameraClientBridge.isActive();
    }

    public static boolean isVertexCapture(MultiBufferSource captureSource) {
        return RealCameraClientBridge.isVertexCapture(captureSource);
    }
}
