package com.elfmcys.yesstevemodel.mixin.client;

import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.elfmcys.yesstevemodel.gpu.BlurDrawRange;
import com.elfmcys.yesstevemodel.gpu.BlurRenderState;
import com.elfmcys.yesstevemodel.gpu.BlurShader;

import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.function.Supplier;

@Mixin(GuiRenderer.class)
public abstract class GuiRendererBlurMixin {
    @Shadow @Final private List<?> draws;
    @Shadow private RenderPipeline previousPipeline;
    @Unique private final NavigableMap<Integer, BlurRenderState> ysm$blurBoundaries = new TreeMap<>();
    @Unique private final BlurShader ysm$blurShader = new BlurShader();
    @Unique private boolean ysm$executingSplitRange;

    @Shadow
    private void executeDrawRange(Supplier<String> label, RenderTarget target, GpuBufferSlice transforms, int start, int end) {
        throw new AssertionError("Mixin shadow was not applied");
    }

    @Inject(method = "prepare", at = @At("HEAD"))
    private void ysm$beginBlurBoundaries(CallbackInfo ci) {
        ysm$blurBoundaries.clear();
    }

    @Inject(method = "addElementToMesh", at = @At("HEAD"))
    private void ysm$markBlurBoundary(GuiElementRenderState element, CallbackInfo ci) {
        if (element instanceof BlurRenderState blur) {
            previousPipeline = null;
            ysm$blurBoundaries.put(draws.size(), blur);
        }
    }

    @Inject(method = "addElementToMesh", at = @At("TAIL"))
    private void ysm$isolateBlurMarker(GuiElementRenderState element, CallbackInfo ci) {
        if (element instanceof BlurRenderState) previousPipeline = null;
    }

    @Inject(method = "executeDrawRange", at = @At("HEAD"), cancellable = true)
    private void ysm$executeBlurBoundaries(Supplier<String> label, RenderTarget target,
                                         GpuBufferSlice transforms, int start, int end, CallbackInfo ci) {
        if (ysm$executingSplitRange || ysm$blurBoundaries.subMap(start, true, end, false).isEmpty()) return;
        ysm$executingSplitRange = true;
        try {
            // Re-enter only whole native ranges: framebuffer copies must be outside RenderPass.
            BlurDrawRange.execute(start, end, ysm$blurBoundaries,
                    (from, to) -> executeDrawRange(label, target, transforms, from, to),
                    blur -> ysm$blurShader.render(target, transforms, blur,
                            Minecraft.getInstance().gameRenderer.gameRenderState().windowRenderState.guiScale));
        } finally {
            ysm$executingSplitRange = false;
        }
        ci.cancel();
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void ysm$closeBlur(CallbackInfo ci) {
        ysm$blurShader.close();
    }
}
