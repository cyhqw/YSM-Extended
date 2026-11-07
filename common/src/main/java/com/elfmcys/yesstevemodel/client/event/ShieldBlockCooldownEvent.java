package com.elfmcys.yesstevemodel.client.event;

import net.minecraft.world.entity.LivingEntity;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/** The short impact pulse comes from vanilla client entity events, not the use-item pose. */
public final class ShieldBlockCooldownEvent {
    private static final Map<LivingEntity, Long> deadlines = Collections.synchronizedMap(new WeakHashMap<>());
    private ShieldBlockCooldownEvent() {}

    public static void onShieldBlock(LivingEntity entity) {
        if (entity.level().isClientSide()) deadlines.put(entity, entity.level().getGameTime() + 5);
    }

    public static void onLivingTick(LivingEntity entity) { isOnCooldown(entity); }

    public static boolean isOnCooldown(LivingEntity entity) {
        synchronized (deadlines) {
            Long deadline = deadlines.get(entity);
            if (deadline == null) return false;
            if (entity.isRemoved() || entity.level().getGameTime() >= deadline) {
                deadlines.remove(entity);
                return false;
            }
            return true;
        }
    }
}
