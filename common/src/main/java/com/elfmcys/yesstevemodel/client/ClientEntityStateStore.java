package com.elfmcys.yesstevemodel.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/** Ephemeral client state; deliberately neither persisted on a server nor synchronized. */
public final class ClientEntityStateStore {
    // ItemPickupParticle renders the removed projectile itself for three game ticks.
    private static final long PICKUP_RETENTION_TICKS = 5;
    private final Map<Entity, Map<Class<?>, Object>> STATES = new IdentityHashMap<>();
    private final Map<Entity, Long> REMOVED_PROJECTILES = new IdentityHashMap<>();



    public <T> Optional<T> get(Entity entity, Class<T> type, Supplier<T> factory) {
        if (entity == null || !entity.level().isClientSide()) return Optional.empty();
        if (entity.isRemoved()) {
            Map<Class<?>, Object> states = STATES.get(entity);
            return states == null ? Optional.empty() : Optional.ofNullable(type.cast(states.get(type)));
        }
        Object state = STATES.computeIfAbsent(entity, ignored -> new HashMap<>()).computeIfAbsent(type, ignored -> factory.get());
        return Optional.of(type.cast(state));
    }

    public void retainLevel(ClientLevel level) {
        if (level == null) {
            STATES.clear();
            REMOVED_PROJECTILES.clear();
            return;
        }
        long gameTime = level.getGameTime();
        STATES.keySet().removeIf(entity -> {
            if (entity.level() != level) {
                REMOVED_PROJECTILES.remove(entity);
                return true;
            }
            if (!entity.isRemoved()) {
                REMOVED_PROJECTILES.remove(entity);
                return false;
            }
            if (entity instanceof Projectile) {
                long removedAt = REMOVED_PROJECTILES.computeIfAbsent(entity, ignored -> gameTime);
                // Game time also pauses when the pickup particle is paused.
                if (gameTime - removedAt < PICKUP_RETENTION_TICKS) return false;
            }
            REMOVED_PROJECTILES.remove(entity);
            return true;
        });
    }
}
