package com.elfmcys.yesstevemodel.compat.oculus;

import com.elfmcys.yesstevemodel.compat.iris.IrisCompat;
import com.elfmcys.yesstevemodel.compat.iris.IrisPbrBridge;

public final class OculusCompat {

    private OculusCompat() {
    }

    public static boolean isLoaded() {
        return IrisCompat.isLoaded();
    }

    /** @deprecated Historical name for the shadow pass, unrelated to whether PBR samplers exist. */
    @Deprecated
    public static boolean isPBRActive() {
        return IrisCompat.isRenderingShadowPass();
    }

    public static void updatePBRState() {
        IrisPbrBridge.ensureRegistered();
    }

    public static boolean isShaderPackInUse() {
        return IrisCompat.isShaderPackInUse();
    }

    public static boolean isRenderingShadowPass() {
        return IrisCompat.isRenderingShadowPass();
    }
}
