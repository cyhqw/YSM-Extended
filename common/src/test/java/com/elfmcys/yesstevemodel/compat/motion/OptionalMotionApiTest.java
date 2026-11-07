package com.elfmcys.yesstevemodel.compat.motion;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OptionalMotionApiTest {
    @Test
    void absentOptionalApiAndNullPlayerAreSafe() {
        assertNull(OptionalMotionApi.type("example.optional.ModNotInstalled"));
        assertNull(OptionalMotionApi.callStatic("example.optional.ModNotInstalled", "active"));
        assertNull(OptionalMotionApi.call(null, "getAnimation"));
        assertNull(OptionalMotionApi.field(null, "base"));
        assertFalse(OptionalMotionApi.instance("example.optional.ModNotInstalled", new Object()));
    }

    @Test
    void readsMixinFieldFromSuperclassAndNonPublicRecordAccessors() {
        DerivedPlayer player = new DerivedPlayer();
        Object entry = OptionalMotionApi.field(player, "attackAnimation");
        assertEquals("swing", OptionalMotionApi.call(entry, "name"));
        assertNull(OptionalMotionApi.field(player, "fieldRemovedByNewModVersion"));
        assertNull(OptionalMotionApi.call(entry, "methodRemovedByNewModVersion"));
        assertNull(OptionalMotionApi.staticField(Api.class.getName(), "registrations"));
    }

    @Test
    void resolvesPrimitiveArgumentsAndSeparatesInstanceAndStaticMethods() {
        Api api = new Api();
        assertEquals("float:0.5", OptionalMotionApi.call(api, "mode", 0.5f));
        assertEquals("int:3", OptionalMotionApi.call(api, "mode", 3));
        assertEquals("ready", OptionalMotionApi.callStatic(Api.class.getName(), "status"));
        assertNull(OptionalMotionApi.call(api, "status"));
        assertNull(OptionalMotionApi.callStatic(Api.class.getName(), "mode", 3));
        assertNull(OptionalMotionApi.call(api, "mode", new Object[]{null}));
    }

    @Test
    void voidRegistrationAndMissingRendererHaveDistinctOutcomes() {
        Api api = new Api();
        assertTrue(OptionalMotionApi.callSucceeded(api, "register"));
        assertEquals(1, api.registrations);
        assertFalse(OptionalMotionApi.callSucceeded(api, "registerRemovedInNewVersion"));
        assertTrue(OptionalMotionApi.supportsStatic(Api.class.getName(), "status"));
        assertFalse(OptionalMotionApi.supportsStatic(Api.class.getName(), "missingRenderer"));
        assertFalse(OptionalMotionApi.callStaticSucceeded("example.optional.ModNotInstalled", "register"));
    }

    private static class BasePlayer { private final Entry attackAnimation = new Entry("swing"); }
    private static final class DerivedPlayer extends BasePlayer { }
    private record Entry(String name) { }
    private static final class Api {
        private int registrations;
        public void register() { registrations++; }
        public String mode(float value) { return "float:" + value; }
        public String mode(int value) { return "int:" + value; }
        public static String status() { return "ready"; }
    }
}
