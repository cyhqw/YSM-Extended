package com.elfmcys.yesstevemodel.compat.iris;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class IrisShaderBridgeTest {
    @BeforeEach
    void resetApi() {
        FakeApi.pack = false;
        FakeApi.shadow = false;
        FakeApi.failPack = false;
        FakeApi.failShadow = false;
    }

    @Test
    void packAndShadowStateAreQueriedLiveWithoutConflatingThem() throws Exception {
        IrisShaderBridge bridge = new IrisShaderBridge(FakeApi.class);
        assertFalse(bridge.isShaderPackInUse());
        FakeApi.pack = true;
        assertTrue(bridge.isShaderPackInUse());
        assertFalse(bridge.isRenderingShadowPass());
        FakeApi.shadow = true;
        assertTrue(bridge.isRenderingShadowPass());
        FakeApi.shadow = false;
        assertFalse(bridge.isRenderingShadowPass());
        FakeApi.pack = false;
        FakeApi.shadow = true;
        assertFalse(bridge.isRenderingShadowPass(), "A disabled pack cannot have an active shadow pass");
    }

    @Test
    void failedShadowQueryPreservesOrdinaryShaderRouting() throws Exception {
        IrisShaderBridge bridge = new IrisShaderBridge(FakeApi.class);
        FakeApi.pack = true;
        FakeApi.failShadow = true;
        assertFalse(bridge.isRenderingShadowPass());
        assertTrue(bridge.isShaderPackInUse());
        FakeApi.failShadow = false;
        FakeApi.shadow = true;
        assertTrue(bridge.isRenderingShadowPass(), "A transient API failure can recover after reload");
    }

    @Test
    void failedPackQueryFallsBackAndRecovers() throws Exception {
        IrisShaderBridge bridge = new IrisShaderBridge(FakeApi.class);
        FakeApi.pack = true;
        FakeApi.failPack = true;
        assertFalse(bridge.isShaderPackInUse());
        assertFalse(bridge.isRenderingShadowPass());
        FakeApi.failPack = false;
        assertTrue(bridge.isShaderPackInUse());
    }

    public static final class FakeApi {
        static boolean pack, shadow, failPack, failShadow;
        public static FakeApi getInstance() { return new FakeApi(); }
        public boolean isShaderPackInUse() {
            if (failPack) throw new IllegalStateException("pack reload fixture");
            return pack;
        }
        public boolean isRenderingShadowPass() {
            if (failShadow) throw new IllegalStateException("shadow fixture");
            return shadow;
        }
    }
}
