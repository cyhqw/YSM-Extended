package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.client.entity.EntityRenderCache;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelExtractor.class)
public class WorldRendererMixin {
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
