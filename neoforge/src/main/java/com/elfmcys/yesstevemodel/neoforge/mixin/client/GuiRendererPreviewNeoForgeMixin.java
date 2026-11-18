package com.elfmcys.yesstevemodel.neoforge.mixin.client;

import com.elfmcys.yesstevemodel.util.accessors.GuiRendererPreviewAccess;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GuiRenderer.class)
public abstract class GuiRendererPreviewNeoForgeMixin {
    @Inject(method = "preparePictureInPictureState(Lnet/minecraft/client/renderer/state/gui/pip/PictureInPictureRenderState;IZ)Z",
            at = @At("HEAD"), cancellable = true)
    private void ysm$preparePreview(PictureInPictureRenderState state, int guiScale, boolean reuseExisting,
                                    CallbackInfoReturnable<Boolean> cir) {
        if (((GuiRendererPreviewAccess) (Object) this).ysm$preparePreview(state, guiScale)) {
            // NeoForge records success so its second PIP pass skips this already prepared state.
            cir.setReturnValue(true);
        }
    }
}
