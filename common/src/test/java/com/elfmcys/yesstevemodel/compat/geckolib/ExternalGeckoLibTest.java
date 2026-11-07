package com.elfmcys.yesstevemodel.compat.geckolib;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExternalGeckoLibTest {
    @Test
    void stoppedControllerDoesNotLeakItsLastAnimation() {
        Controller controller = new Controller(State.STOPPED, false);
        assertEquals("", ExternalGeckoLib.readController(controller, ExternalGeckoLib.Query.ANIMATION));
        assertEquals("stopped", ExternalGeckoLib.readController(controller, ExternalGeckoLib.Query.STATE));
        assertEquals(false, ExternalGeckoLib.readController(controller, ExternalGeckoLib.Query.TRIGGERED));
    }

    @Test
    void transitioningControllerExposesTheActualAnimationWithoutAdvancingIt() {
        Controller controller = new Controller(State.TRANSITIONING, true);
        assertEquals("animation.aircraft.takeoff", ExternalGeckoLib.readController(controller, ExternalGeckoLib.Query.ANIMATION));
        assertEquals("transitioning", ExternalGeckoLib.readController(controller, ExternalGeckoLib.Query.STATE));
        assertEquals(true, ExternalGeckoLib.readController(controller, ExternalGeckoLib.Query.TRIGGERED));
    }

    @Test
    void missingOrUninitializedControllerHasSafeValues() {
        assertEquals("", ExternalGeckoLib.readController(null, ExternalGeckoLib.Query.ANIMATION));
        assertEquals(false, ExternalGeckoLib.readController(null, ExternalGeckoLib.Query.TRIGGERED));
        assertEquals("", ExternalGeckoLib.readController(new Controller(null, false), ExternalGeckoLib.Query.STATE));
    }

    public enum State { RUNNING, TRANSITIONING, STOPPED }
    public record Clip(String name) {}
    public record Queued(Clip animation) {}
    public record Controller(State state, boolean triggered) {
        public State getAnimationState() { return state; }
        public boolean isPlayingTriggeredAnimation() { return triggered; }
        public Queued getCurrentAnimation() { return new Queued(new Clip("animation.aircraft.takeoff")); }
    }
}
