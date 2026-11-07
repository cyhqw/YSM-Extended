package com.elfmcys.yesstevemodel.compat.oculus.neoforge;

import com.elfmcys.yesstevemodel.compat.iris.IrisCompat;
import com.elfmcys.yesstevemodel.compat.iris.IrisPbrBridge;

/** Shared Iris API and embedded normal/specular texture integration. */
public final class OculusCompatImpl {
    private OculusCompatImpl() {}
    public static boolean isLoaded() { return IrisCompat.isLoaded(); }
    public static boolean isPBRActive() { return IrisCompat.isRenderingShadowPass(); }
    public static void updatePBRState() { IrisPbrBridge.ensureRegistered(); }
    public static boolean isShaderPackInUse() { return IrisCompat.isShaderPackInUse(); }
    public static boolean isRenderingShadowPass() { return IrisCompat.isRenderingShadowPass(); }
}
