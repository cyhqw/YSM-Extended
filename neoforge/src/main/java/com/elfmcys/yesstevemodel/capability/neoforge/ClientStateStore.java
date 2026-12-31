package com.elfmcys.yesstevemodel.capability.neoforge;

import com.elfmcys.yesstevemodel.client.ClientEntityStateStore;
import com.elfmcys.yesstevemodel.client.renderer.RendererManager;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import java.util.Optional;
import java.util.function.Supplier;

/** Loader entry point for the shared client render-state lifecycle. */
public final class ClientStateStore {
    private static final ClientEntityStateStore STATES = new ClientEntityStateStore();
    private ClientStateStore() {}
    public static <T> Optional<T> find(Entity entity, Class<T> type) {
        return STATES.find(entity, type);
    }
    public static <T> Optional<T> get(Entity entity, Class<T> type, Supplier<T> factory) {
        return STATES.get(entity, type, factory);
    }
    public static void retainLevel(ClientLevel level) {
        STATES.retainLevel(level);
        RendererManager.retainLevel(level);
    }
}
