package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.gpu.ScrollFade;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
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

import java.util.List;
import java.util.function.Supplier;

@Mixin(GuiRenderer.class)
public abstract class GuiScrollFadeMixin {
    @Shadow @Final private List<?> draws;
    @Shadow private RenderPipeline previousPipeline;
    @Unique private TextureTarget ysm$scrollLayer;
    @Unique private int ysm$scrollStart = -1;
    @Unique private int ysm$scrollEnd = -1;

    @Inject(method = "addElementToMesh", at = @At("HEAD"), cancellable = true)
    private void ysm$prepareScrollLayer(GuiElementRenderState element, CallbackInfo ci) {
        if (element instanceof ScrollFade.Begin) {
            // Force a batch boundary even when the first widget uses the preceding pipeline.
            previousPipeline = null;
            ysm$scrollStart = draws.size();
            ci.cancel();
        } else if (element instanceof ScrollFade fade) {
            if (ysm$scrollEnd < 0) ysm$scrollEnd = draws.size();
            var renderer = Minecraft.getInstance().gameRenderer;
            RenderTarget main = renderer.mainRenderTarget();
            if (ysm$scrollLayer == null) {
                ysm$scrollLayer = new TextureTarget("YSM scrolling content", main.width, main.height,
                        main.getColorTexture().getFormat(), null);
            } else if (ysm$scrollLayer.width != main.width || ysm$scrollLayer.height != main.height) {
                ysm$scrollLayer.resize(main.width, main.height);
            }
            fade.bind(ysm$scrollLayer, renderer.gameRenderState().windowRenderState.guiScale);
        }
    }

    @WrapMethod(method = "executeDrawRange")
    private void ysm$drawScrollLayer(Supplier<String> label, RenderTarget target, GpuBufferSlice transform,
                                     int from, int to, Operation<Void> draw) {
        if (ysm$scrollStart < from || ysm$scrollEnd < ysm$scrollStart || ysm$scrollEnd >= to) {
            draw.call(label, target, transform, from, to);
            return;
        }
        if (from < ysm$scrollStart) draw.call(label, target, transform, from, ysm$scrollStart);
        RenderSystem.getDevice().createCommandEncoder().clearColorTexture(ysm$scrollLayer.getColorTexture(), GuiRenderer.CLEAR_COLOR);
        draw.call(label, ysm$scrollLayer, transform, ysm$scrollStart, ysm$scrollEnd);
        draw.call(label, target, transform, ysm$scrollEnd, to);
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void ysm$finishScrollLayer(CallbackInfo ci) {
        if (ysm$scrollStart < 0) ysm$releaseScrollLayer();
        ysm$scrollStart = -1;
        ysm$scrollEnd = -1;
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void ysm$closeScrollLayer(CallbackInfo ci) {
        ysm$releaseScrollLayer();
    }

    @Unique
    private void ysm$releaseScrollLayer() {
        if (ysm$scrollLayer == null) return;
        ysm$scrollLayer.destroyBuffers();
        ysm$scrollLayer = null;
    }
}
