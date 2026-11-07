package com.elfmcys.yesstevemodel.compat.parcool;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ParcoolClientBridgeTest {
    @Test
    void oldModelsUseExistingLocomotionClipsWhileNewModelsKeepTheirOwnClips() {
        assertEquals("parcool:fast_running", ParcoolClientBridge.selectAnimation("parcool", "fast_run", false,
                Set.of("parcool:fast_running")::contains));
        assertEquals("parcool:fast_run", ParcoolClientBridge.selectAnimation("parcool", "fast_run", false,
                Set.of("parcool:fast_run", "parcool:fast_running")::contains));
        assertEquals("parcool:wall_run", ParcoolClientBridge.selectAnimation("parcool", "wall_run", false, name -> false));
    }
    @Test
    void mirroredAnimationsChooseTheirCorrectSide() {
        var clips = Set.of("parcool:dodge_left", "parcool:dodge_right", "parcool:wall_jump_left", "parcool:wall_jump_right");
        assertEquals("parcool:dodge_left", ParcoolClientBridge.selectAnimation("parcool", "dodge_right", true, clips::contains));
        assertEquals("parcool:wall_jump_left", ParcoolClientBridge.selectAnimation("parcool", "wall_jump", false, clips::contains));
        assertEquals("parcool:wall_jump_right", ParcoolClientBridge.selectAnimation("parcool", "wall_jump", true, clips::contains));
    }
    @Test
    void addonAnimationNamesAreNotRewritten() {
        assertEquals("addon:fast_run", ParcoolClientBridge.selectAnimation("addon", "fast_run", false, name -> true));
    }
}
