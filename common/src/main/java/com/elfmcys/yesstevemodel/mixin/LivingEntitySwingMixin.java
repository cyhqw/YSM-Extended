package com.elfmcys.yesstevemodel.mixin;

import com.elfmcys.yesstevemodel.util.accessors.LivingEntitySwingAccess;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntity.class)
public abstract class LivingEntitySwingMixin implements LivingEntitySwingAccess {
    @Shadow @Final private LivingEntity.SwingState swingState;
    @Unique private InteractionHand ysm$lastSwingHand;

    @WrapOperation(method = "swing(Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/item/component/SwingAnimation;Z)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity$SwingState;startIfAble(Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/item/component/SwingAnimation;I)Z"))
    private boolean ysm$recordSwingHand(LivingEntity.SwingState state, InteractionHand hand, SwingAnimation animation,
            int duration, Operation<Boolean> original) {
        boolean started = original.call(state, hand, animation, duration);
        if (started) ysm$lastSwingHand = hand;
        return started;
    }

    @Override
    public int ysm$getSwingTicks() {
        // Vanilla now increments its counter after sampling the pose and starts at zero.
        return swingState.isSwinging() ? ((SwingStateAccessor) swingState).ysm$getTicks() - 1 : 0;
    }

    @Override
    public InteractionHand ysm$getLastSwingHand() {
        return ysm$lastSwingHand;
    }
}
