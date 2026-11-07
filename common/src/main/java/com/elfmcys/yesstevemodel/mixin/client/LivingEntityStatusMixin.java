package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.client.event.ShieldBlockCooldownEvent;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class LivingEntityStatusMixin {
    @Inject(method = "handleEntityEvent", at = @At("HEAD"))
    private void ysm$trackShieldImpact(byte event, CallbackInfo ci) {
        // Vanilla status 29 is a shield impact; holding the use key is not an impact.
        if (event == 29) ShieldBlockCooldownEvent.onShieldBlock((LivingEntity) (Object) this);
    }
}
