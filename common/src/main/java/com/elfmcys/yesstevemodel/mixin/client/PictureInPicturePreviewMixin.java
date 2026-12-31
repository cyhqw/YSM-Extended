package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.client.renderer.PreviewSceneRenderer;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewSceneRenderState;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PictureInPictureRenderer.class)
public abstract class PictureInPicturePreviewMixin {
    @Shadow private GpuTexture texture;

    // The first allocation is the color attachment. Only YSM previews need readback support.
    @ModifyArg(method = "prepareTexturesAndProjection", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lcom/mojang/renderpearl/api/device/GpuDevice;createTexture(Ljava/util/function/Supplier;ILcom/mojang/renderpearl/api/GpuFormat;IIII)Lcom/mojang/renderpearl/api/textures/GpuTexture;"), index = 1)
    private int ysm$allowPreviewCapture(int usage) {
        return (Object) this instanceof PreviewSceneRenderer ? usage | GpuTexture.USAGE_COPY_SRC : usage;
    }

    @Inject(method = "blitTexture", at = @At("HEAD"))
    private void ysm$publishPreview(PictureInPictureRenderState state, GuiRenderState gui, CallbackInfo ci) {
        if (state instanceof PreviewSceneRenderState scene) scene.publishTexture(texture);
    }
}
