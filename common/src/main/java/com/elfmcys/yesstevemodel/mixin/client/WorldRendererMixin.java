package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.client.entity.EntityRenderCache;
import com.elfmcys.yesstevemodel.client.renderer.VanillaPlayerRendererAccess;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelExtractor.class)
public class WorldRendererMixin {
    @WrapOperation(method = "extractPlayerState", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/renderer/extract/LevelExtractor;extractEntity(Lnet/minecraft/world/entity/Entity;F)Lnet/minecraft/client/renderer/entity/state/EntityRenderState;"))
    private EntityRenderState ysm$extractHudAvatar(LevelExtractor extractor, Entity entity, float partialTick,
            Operation<EntityRenderState> original) {
        if (!(entity instanceof LocalPlayer player)) return original.call(extractor, entity, partialTick);
        // First-person item and arm submission consumes the vanilla skin, sleeve and held-item state.
        var dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        return ((VanillaPlayerRendererAccess) dispatcher).ysm$getVanillaPlayerRenderer(player)
                .createRenderState(player, partialTick);
    }

    @Inject(method = "extractVisibleEntities", at = @At("HEAD"))
    private void ysm$beginExtraction(Camera camera, Frustum frustum, DeltaTracker deltaTracker,
            LevelRenderState output, CallbackInfo ci) {
        EntityRenderCache.tick(deltaTracker.getGameTimeDeltaPartialTick(false), frustum);
    }

    @Inject(method = "extractVisibleEntities", at = @At("RETURN"))
    private void ysm$endExtraction(CallbackInfo ci) {
        EntityRenderCache.clear();
    }
}
