package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.client.entity.EntityWalkDistanceAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class EntityWalkDistanceMixin implements EntityWalkDistanceAccess {
    @Unique private float ysm$walkDistance;

    @Inject(method = "applyMovementEmissionAndPlaySound", at = @At("HEAD"))
    private void ysm$recordWalkDistance(Entity.MovementEmission emission, Vec3 movement,
                                      BlockPos effectPos, BlockState effectState, CallbackInfo ci) {
        // Retain the old horizontal walkDist query; moveDist also counts vertical climbing.
        ysm$walkDistance += (float) (movement.horizontalDistance() * 0.6F);
    }

    @Override
    public float ysm$getWalkDistance() {
        return ysm$walkDistance;
    }
}
