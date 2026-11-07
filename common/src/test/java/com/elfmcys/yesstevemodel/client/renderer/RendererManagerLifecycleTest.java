package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RendererManagerLifecycleTest {
    @BeforeAll
    static void initializeMinecraftRegistries() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void worldCleanupReachesCachedHandsWithoutReplacingRendererResources() throws Exception {
        try (ManagerState original = new ManagerState()) {
            var context = mock(EntityRendererProvider.Context.class);
            HandItemRenderer hands = mock(HandItemRenderer.class);
            original.set("context", context);
            original.set("handRenderer", hands);
            ClientLevel level = mock(ClientLevel.class);

            RendererManager.retainLevel(level);
            RendererManager.retainLevel(null);

            var calls = inOrder(hands);
            calls.verify(hands).retainLevel(level);
            calls.verify(hands).retainLevel(null);
            verifyNoMoreInteractions(hands);
            assertSame(context, RendererManager.getContext());
            assertSame(hands, original.get("handRenderer"));
            for (String name : List.of("playerRenderer", "projectileRenderer", "vehicleRenderer")) {
                assertSame(original.values.get(name), original.get(name), name);
            }
        }
    }

    @Test
    void emptyManagerDoesNotInitializeRenderersForAWorldLifecycleNotification() throws Exception {
        try (ManagerState original = new ManagerState()) {
            original.set("handRenderer", null);
            original.set("context", null);

            assertDoesNotThrow(() -> RendererManager.retainLevel(null));
            assertDoesNotThrow(() -> RendererManager.retainLevel(mock(ClientLevel.class)));

            assertNull(original.get("handRenderer"));
            assertNull(original.get("context"));
        }
    }

    private static final class ManagerState implements AutoCloseable {
        final Map<String, Object> values = new LinkedHashMap<>();
        ManagerState() throws Exception {
            for (String name : List.of("context", "playerRenderer", "projectileRenderer", "handRenderer", "vehicleRenderer")) {
                values.put(name, get(name));
            }
        }
        Object get(String name) throws Exception { return field(name).get(null); }
        void set(String name, Object value) throws Exception { field(name).set(null, value); }
        private static Field field(String name) throws Exception {
            Field field = RendererManager.class.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        }
        @Override public void close() throws Exception {
            for (var value : values.entrySet()) set(value.getKey(), value.getValue());
        }
    }
}
