package com.elfmcys.yesstevemodel.fabric.mixin.client;

import com.elfmcys.yesstevemodel.util.accessors.GuiRendererPreviewAccess;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiRenderer.class)
public abstract class GuiRendererPreviewFabricMixin {
    @Inject(method = "preparePictureInPictureState(Lnet/minecraft/client/renderer/state/gui/pip/PictureInPictureRenderState;I)V",
            at = @At("HEAD"), cancellable = true)
    private void ysm$preparePreview(PictureInPictureRenderState state, int guiScale, CallbackInfo ci) {
        if (((GuiRendererPreviewAccess) (Object) this).ysm$preparePreview(state, guiScale)) ci.cancel();
    }
}
