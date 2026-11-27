package com.elfmcys.yesstevemodel.compat.oculus;

import com.elfmcys.yesstevemodel.compat.iris.IrisCompat;
import com.elfmcys.yesstevemodel.compat.iris.IrisPbrBridge;

public final class OculusCompat {

    private OculusCompat() {
    }

    public static boolean isLoaded() {
        return !IrisCompat.isOculusDisabled() && IrisCompat.isLoaded();
    }

    /** @deprecated Historical name for the shadow pass, unrelated to whether PBR samplers exist. */
    @Deprecated
    public static boolean isPBRActive() {
        return !IrisCompat.isOculusDisabled() && IrisCompat.isRenderingShadowPass();
    }

    public static void updatePBRState() {
        if (!IrisCompat.isOculusDisabled()) IrisPbrBridge.ensureRegistered();
    }

    public static boolean isShaderPackInUse() {
        return !IrisCompat.isOculusDisabled() && IrisCompat.isShaderPackInUse();
    }

    public static boolean isRenderingShadowPass() {
        return !IrisCompat.isOculusDisabled() && IrisCompat.isRenderingShadowPass();
    }
}
