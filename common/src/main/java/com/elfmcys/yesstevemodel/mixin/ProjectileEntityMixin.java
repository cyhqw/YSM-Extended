package com.elfmcys.yesstevemodel.mixin;

import com.elfmcys.yesstevemodel.event.CapabilityEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Projectile.class)
public abstract class ProjectileEntityMixin {
    @Inject(method = "setOwner(Lnet/minecraft/world/entity/Entity;)V", at = @At("RETURN"))
    private void ysmSyncProjectile(Entity owner, CallbackInfo callback) {
        Projectile projectile = (Projectile) (Object) this;
        if (!projectile.level().isClientSide() && owner instanceof ServerPlayer player) {
            CapabilityEvent.syncProjectileModel(projectile, player);
        }
    }
}
