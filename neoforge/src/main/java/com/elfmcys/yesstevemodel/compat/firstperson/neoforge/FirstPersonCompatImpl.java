package com.elfmcys.yesstevemodel.compat.firstperson.neoforge;

import com.elfmcys.yesstevemodel.compat.firstperson.FirstPersonClientBridge;



public final class FirstPersonCompatImpl {

    private FirstPersonCompatImpl() {
    }


    public static boolean isLoaded() {
        return FirstPersonClientBridge.isLoaded();
    }


    public static boolean isFirstPersonActive() {
        return FirstPersonClientBridge.isFirstPersonActive();
    }


    public static boolean shouldHideHead() {
        return FirstPersonClientBridge.shouldHideHead();
    }


    public static void setCameraDistance(float distance) {
        FirstPersonClientBridge.setCameraDistance(distance);
    }
}

