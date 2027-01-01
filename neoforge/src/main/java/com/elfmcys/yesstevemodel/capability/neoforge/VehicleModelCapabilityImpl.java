package com.elfmcys.yesstevemodel.capability.neoforge;

import com.elfmcys.yesstevemodel.capability.VehicleModelCapability;
import com.elfmcys.yesstevemodel.capability.EntityModelState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import java.util.Optional;

public final class VehicleModelCapabilityImpl {
    private VehicleModelCapabilityImpl() {}
    public static Optional<VehicleModelCapability> find(Entity entity) {
        return EntityModelState.find(entity, VehicleModelCapability.class);
    }
    public static Optional<VehicleModelCapability> get(Entity entity) {
        return EntityModelState.get(entity, VehicleModelCapability.class, VehicleModelCapability::new);
    }
}
