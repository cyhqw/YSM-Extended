package com.elfmcys.yesstevemodel.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import com.elfmcys.yesstevemodel.compat.realcamera.RealCameraCapture;

@Pseudo
@Mixin(targets = {"com.xtracr.realcamera.RealCameraCore", "com.xtracr.realcamera.compat.YSMCompat"}, remap = false)
public abstract class RealCameraCaptureMixin {
    @WrapOperation(method = "*", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EntityRenderDispatcher;extractEntity(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;"))
    private static EntityRenderState ysm$captureModel(EntityRenderDispatcher dispatcher, Entity entity,
                                                     float partialTick, Operation<EntityRenderState> original) {
        return RealCameraCapture.extract(entity, () -> original.call(dispatcher, entity, partialTick));
    }
}
