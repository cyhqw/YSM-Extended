package com.elfmcys.yesstevemodel.compat.reflect;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OptionalClientAccessTest {
    @Test
    void absentModAndUnavailableMethodAreSafeAcrossRepeatedFrames() {
        for (int frame = 0; frame < 100; frame++) {
            assertNull(OptionalClientAccess.type("missing.mod.ClientApi"));
            assertFalse(OptionalClientAccess.instance("missing.mod.ClientApi", new Object()));
            assertNull(OptionalClientAccess.call(new Api(), "unavailableInThisVersion"));
        }
    }

    @Test
    void exactSignaturesDoNotSelectAnIncompatibleOverload() {
        Api api = new Api();
        assertEquals("entity", OptionalClientAccess.call(api, "resolve", new Class<?>[]{Object.class}, new Object()));
        assertEquals("slot", OptionalClientAccess.call(api, "resolve", new Class<?>[]{String.class}, "back"));
        assertNull(OptionalClientAccess.call(api, "resolve", new Class<?>[]{int.class}, 1));
    }

    @Test
    void apiFailureDoesNotEscapeToTheRenderer() {
        assertNull(OptionalClientAccess.call(new Api(), "throwing"));
        assertNull(OptionalClientAccess.call(null, "anything"));
        assertNull(OptionalClientAccess.call(new Api(), "resolve", new Class<?>[]{null}, new Object()));
    }

    public static class Api {
        public String resolve(Object entity) { return "entity"; }
        public String resolve(String slot) { return "slot"; }
        public Object throwing() { throw new IllegalStateException("external mod not ready"); }
    }

    @Test
    void modEntitySubclassRetainsItsInheritedAnimationFields() {
        assertEquals("animation.maid.wave", OptionalClientAccess.field(new ExtendedEntity(), "rouletteAnim"));
        assertEquals("entity", OptionalClientAccess.field(new ExtendedEntity(), "renderState"));
        assertNull(OptionalClientAccess.field(new ExtendedEntity(), "unknownField"));
    }

    public static class BaseEntity {
        public String rouletteAnim = "animation.maid.wave";
        private String renderState = "entity";
    }
    public static class ExtendedEntity extends BaseEntity {}
}
