package com.elfmcys.yesstevemodel.gpu;

public final class GpuCapability {
    private GpuCapability() {
    }

    public static boolean isAvailable() {
        // GUI effects use Minecraft's device abstraction on both Vulkan and OpenGL.
        return System.getProperty("OYSM_DISABLE_GPU") == null;
    }

    public static String getReason() {
        return isAvailable() ? "Minecraft GPU backend" : "gpu renderer has been disabled";
    }
}
