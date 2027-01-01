package com.elfmcys.yesstevemodel.mixin;

import com.elfmcys.yesstevemodel.capability.EntityModelState;
import com.elfmcys.yesstevemodel.capability.EntityModelStateAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityModelStateMixin implements EntityModelStateAccess {
    @Unique private EntityModelState ysm$modelState;

    @Override
    public EntityModelState ysm$findModelState() {
        return ysm$modelState;
    }

    @Override
    public EntityModelState ysm$getModelState() {
        if (ysm$modelState == null) ysm$modelState = new EntityModelState();
        return ysm$modelState;
    }

    @Inject(method = "saveWithoutId", at = @At("RETURN"))
    private void ysm$saveModelState(CompoundTag tag, CallbackInfoReturnable<CompoundTag> cir) {
        if (ysm$modelState != null && !((Entity) (Object) this).level().isClientSide) {
            tag.put("yes_steve_model", ysm$modelState.save());
        }
    }

    @Inject(method = "load", at = @At("RETURN"))
    private void ysm$loadModelState(CompoundTag tag, CallbackInfo ci) {
        Entity entity = (Entity) (Object) this;
        if (!entity.level().isClientSide && tag.contains("yes_steve_model", Tag.TAG_COMPOUND)) {
            ysm$getModelState().load(entity, tag.getCompound("yes_steve_model"));
        }
    }
}
