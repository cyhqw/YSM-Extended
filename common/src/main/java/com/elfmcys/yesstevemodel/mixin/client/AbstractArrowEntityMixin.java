package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.client.ProjectileLaunchItem;
import com.elfmcys.yesstevemodel.util.accessors.ProjectileStateAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({AbstractArrow.class})
public abstract class AbstractArrowEntityMixin implements ProjectileStateAccessor {

    @Unique
    private ProjectileLaunchItem ysmLaunchItem;

    @Shadow
    protected int inGroundTime;

    @Override
    @Invoker("isInGround")
    public abstract boolean ysm$isInGround();

    @Override
    @Unique
    public int getInGroundTime() {
        return this.inGroundTime;
    }

    @Override
    @Unique
    public String getOwnerItemId() {
        return this.ysmLaunchItem == null ? "" : this.ysmLaunchItem.itemId();
    }

    @Inject(at = {@At("RETURN")}, method = {"setOwner(Lnet/minecraft/world/entity/Entity;)V"})
    private void onSetOwner(Entity entity, CallbackInfo callbackInfo) {
        AbstractArrow arrow = (AbstractArrow) (Object) this;
        if (arrow.level().isClientSide()) {
            if (this.ysmLaunchItem == null) this.ysmLaunchItem = new ProjectileLaunchItem();
            this.ysmLaunchItem.capture(arrow, entity);
        }
    }
}
