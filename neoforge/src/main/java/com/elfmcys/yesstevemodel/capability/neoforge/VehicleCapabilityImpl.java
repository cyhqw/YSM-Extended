package com.elfmcys.yesstevemodel.capability.neoforge;

import com.elfmcys.yesstevemodel.capability.VehicleCapability;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import java.util.Optional;

public final class VehicleCapabilityImpl {
    private VehicleCapabilityImpl() {}
    public static Optional<VehicleCapability> find(Entity entity) {
        return ClientStateStore.find(entity, VehicleCapability.class);
    }
    public static Optional<VehicleCapability> get(Entity entity) {
        if (entity == null || !entity.level().isClientSide()) return Optional.empty();
        return ClientStateStore.get(entity, VehicleCapability.class, () -> new VehicleCapability(entity));
    }
}
