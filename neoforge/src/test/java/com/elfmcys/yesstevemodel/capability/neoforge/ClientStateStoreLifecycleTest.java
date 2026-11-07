package com.elfmcys.yesstevemodel.capability.neoforge;

import com.elfmcys.yesstevemodel.client.renderer.RendererManager;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mockStatic;

class ClientStateStoreLifecycleTest {
    @Test
    void existingDisconnectLifecycleAlsoReleasesRendererWorldReferences() {
        try (var renderer = mockStatic(RendererManager.class)) {
            ClientStateStore.retainLevel(null);
            renderer.verify(() -> RendererManager.retainLevel(null));
        }
    }
}
