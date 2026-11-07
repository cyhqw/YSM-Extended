package com.elfmcys.yesstevemodel.gpu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class GpuCapabilityTest {
    @Test
    void nativeBackendDoesNotRequireAnOpenGlContextAndRetainsExplicitOptOut() {
        String original = System.getProperty("OYSM_DISABLE_GPU");
        try {
            System.clearProperty("OYSM_DISABLE_GPU");
            assertTrue(GpuCapability.isAvailable());
            assertEquals("Minecraft GPU backend", GpuCapability.getReason());
            System.setProperty("OYSM_DISABLE_GPU", "");
            assertFalse(GpuCapability.isAvailable());
            assertEquals("gpu renderer has been disabled", GpuCapability.getReason());
        } finally {
            if (original == null) {
                System.clearProperty("OYSM_DISABLE_GPU");
            } else {
                System.setProperty("OYSM_DISABLE_GPU", original);
            }
        }
    }
}
