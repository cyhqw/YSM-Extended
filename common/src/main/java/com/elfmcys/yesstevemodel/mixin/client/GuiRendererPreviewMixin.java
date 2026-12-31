package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.client.renderer.PreviewSceneRenderer;
import com.elfmcys.yesstevemodel.client.renderer.PreviewSlotPool;
import com.elfmcys.yesstevemodel.client.gui.GalleryThumbnails;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewSceneRenderState;
import com.elfmcys.yesstevemodel.util.accessors.GuiRendererPreviewAccess;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiRenderer.class)
public abstract class GuiRendererPreviewMixin implements GuiRendererPreviewAccess {
    @Shadow @Final private GuiRenderState renderState;
    @Shadow @Final private FeatureRenderDispatcher featureRenderDispatcher;
    @Unique private final PreviewSlotPool<PreviewSceneRenderer> ysm$previewSlots =
            new PreviewSlotPool<>(PreviewSceneRenderer::new, PreviewSceneRenderer::close);

    @Inject(method = "preparePictureInPicture", at = @At("HEAD"))
    private void ysm$beginPreviewFrame(CallbackInfo ci) {
        GalleryThumbnails.invalidatePreviewTargets();
        ysm$previewSlots.beginFrame();
    }

    @Override
    @Unique
    public boolean ysm$preparePreview(PictureInPictureRenderState state, int guiScale) {
        if (state instanceof PreviewSceneRenderState scene) {
            var renderer = ysm$previewSlots.acquire((scene.x1() - scene.x0()) * guiScale, (scene.y1() - scene.y0()) * guiScale);
            renderer.prepare(scene, renderState, featureRenderDispatcher, guiScale);
            return true;
        }
        return false;
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void ysm$finishPreviewFrame(CallbackInfo ci) {
        // Blits in this frame still reference every prepared slot until render returns.
        ysm$previewSlots.finishFrame();
        GalleryThumbnails.capturePendingAfterGuiRender();
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void ysm$closePreviews(CallbackInfo ci) {
        GalleryThumbnails.invalidatePreviewTargets();
        ysm$previewSlots.close();
    }
}
