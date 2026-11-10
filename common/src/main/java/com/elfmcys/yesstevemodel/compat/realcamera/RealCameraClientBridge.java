package com.elfmcys.yesstevemodel.compat.realcamera;

import net.minecraft.client.renderer.MultiBufferSource;
import com.elfmcys.yesstevemodel.compat.motion.OptionalMotionApi;

public final class RealCameraClientBridge {
    private static final String CORE = "com.xtracr.realcamera.RealCameraCore";
    private RealCameraClientBridge() { }
    public static boolean isLoaded() { return OptionalMotionApi.loaded("realcamera", CORE); }
    public static boolean isActive() {
        return isLoaded() && OptionalMotionApi.truth(OptionalMotionApi.callStatic(CORE, "isActive"));
    }

    public static boolean isVertexCapture(MultiBufferSource buffers) {
        // Also used by Real Camera's model viewer, when the camera itself is disabled.
        return buffers != null && isLoaded()
                && OptionalMotionApi.instance("com.xtracr.realcamera.renderer.MultiVertexCatcher", buffers);
    }
}
