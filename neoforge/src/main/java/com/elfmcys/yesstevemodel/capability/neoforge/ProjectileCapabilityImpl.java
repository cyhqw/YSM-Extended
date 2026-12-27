package com.elfmcys.yesstevemodel.capability.neoforge;

import com.elfmcys.yesstevemodel.capability.ProjectileCapability;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import java.util.Optional;

public final class ProjectileCapabilityImpl {
    private ProjectileCapabilityImpl() {}
    public static Optional<ProjectileCapability> find(Entity entity) {
        return ClientStateStore.find(entity, ProjectileCapability.class);
    }
    public static Optional<ProjectileCapability> get(Projectile projectile) {
        if (projectile == null || !projectile.level().isClientSide()) return Optional.empty();
        return ClientStateStore.get(projectile, ProjectileCapability.class, () -> new ProjectileCapability(projectile));
    }
    public static Optional<ProjectileCapability> get(Entity entity) { return entity instanceof Projectile projectile ? get(projectile) : Optional.empty(); }
}
