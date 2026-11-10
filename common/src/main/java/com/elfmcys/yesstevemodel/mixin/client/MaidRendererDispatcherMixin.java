package com.elfmcys.yesstevemodel.mixin.client;

import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.elfmcys.yesstevemodel.compat.touhoulittlemaid.MaidRendering;

@Mixin(EntityRenderDispatcher.class)
public abstract class MaidRendererDispatcherMixin {
    @Inject(method = "getRenderer", at = @At("HEAD"), cancellable = true)
    @SuppressWarnings("unchecked")
    private <T extends Entity> void ysm$renderLocallyAvailableMaid(T entity, CallbackInfoReturnable<EntityRenderer<? super T>> callback) {
        EntityRenderer<?> renderer = MaidRendering.replacement(entity);
        if (renderer != null) callback.setReturnValue((EntityRenderer<? super T>) renderer);
    }
}
