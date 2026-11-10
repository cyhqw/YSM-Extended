package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.client.entity.EntityRenderCache;
import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.culling.Frustum;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public class WorldRendererMixin {
    @Inject(method = "renderLevel", at = @At("HEAD"))
    private void ysm$beginFrame(DeltaTracker deltaTracker, boolean renderBlockOutline,
            Camera camera, GameRenderer gameRenderer, LightTexture lightTexture,
            Matrix4f frustumMatrix, Matrix4f projectionMatrix, CallbackInfo ci) {
        ModelPreviewRenderer.setFirstPersonMode(true);
        Frustum frustum = null;
        if (frustumMatrix.isFinite() && projectionMatrix.isFinite()) {
            frustum = new Frustum(frustumMatrix, projectionMatrix);
            var position = camera.getPosition();
            frustum.prepare(position.x, position.y, position.z);
        }
        EntityRenderCache.tick(deltaTracker.getGameTimeDeltaPartialTick(false), frustum);
    }

    @Inject(method = "renderLevel", at = @At("RETURN"))
    private void ysm$endFrame(CallbackInfo ci) {
        EntityRenderCache.clear();
        ModelPreviewRenderer.setFirstPersonMode(false);
    }
}
