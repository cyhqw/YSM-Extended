package com.elfmcys.yesstevemodel.capability.neoforge;

import com.elfmcys.yesstevemodel.capability.ProjectileModelCapability;
import com.elfmcys.yesstevemodel.capability.EntityModelState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import java.util.Optional;

public final class ProjectileModelCapabilityImpl {
    private ProjectileModelCapabilityImpl() {}
    public static Optional<ProjectileModelCapability> find(Entity entity) {
        return EntityModelState.find(entity, ProjectileModelCapability.class);
    }
    public static Optional<ProjectileModelCapability> get(Entity entity) {
        return EntityModelState.get(entity, ProjectileModelCapability.class, ProjectileModelCapability::new);
    }
    public static Optional<ProjectileModelCapability> get(Projectile projectile) { return get((Entity) projectile); }
}
