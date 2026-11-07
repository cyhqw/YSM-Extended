package com.elfmcys.yesstevemodel.compat.realcamera.neoforge;

import com.elfmcys.yesstevemodel.compat.realcamera.RealCameraClientBridge;



public final class RealCameraCompatImpl {

    private RealCameraCompatImpl() {
    }


    public static boolean isLoaded() {
        return RealCameraClientBridge.isLoaded();
    }


    public static boolean isActive() {
        return RealCameraClientBridge.isActive();
    }
}

