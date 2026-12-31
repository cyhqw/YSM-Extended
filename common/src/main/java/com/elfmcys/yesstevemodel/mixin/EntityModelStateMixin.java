package com.elfmcys.yesstevemodel.mixin;

import com.elfmcys.yesstevemodel.capability.EntityModelState;
import com.elfmcys.yesstevemodel.capability.EntityModelStateAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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
    private void ysm$saveModelState(ValueOutput output, CallbackInfo ci) {
        if (ysm$modelState != null && !((Entity) (Object) this).level().isClientSide()) {
            output.store("yes_steve_model", CompoundTag.CODEC, ysm$modelState.save());
        }
    }

    @Inject(method = "load", at = @At("RETURN"))
    private void ysm$loadModelState(ValueInput input, CallbackInfo ci) {
        Entity entity = (Entity) (Object) this;
        if (!entity.level().isClientSide()) {
            input.read("yes_steve_model", CompoundTag.CODEC).ifPresent(tag -> ysm$getModelState().load(entity, tag));
        }
    }
}
