package com.elfmcys.yesstevemodel.capability.neoforge;

import com.elfmcys.yesstevemodel.capability.ModelInfoCapability;
import com.elfmcys.yesstevemodel.capability.EntityModelState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import java.util.Optional;

public final class ModelInfoCapabilityImpl {
    private ModelInfoCapabilityImpl() {}
    public static Optional<ModelInfoCapability> get(Player entity) {
        return EntityModelState.get(entity, ModelInfoCapability.class, ModelInfoCapability::new);
    }
}
