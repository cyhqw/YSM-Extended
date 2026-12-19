package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.social.EntityPortraitWidget;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityPortraitWidget.class)
public class InventoryScreenMixin {
    @Inject(method = "extractEntityInInventoryFollowsMouse(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIIIFFLnet/minecraft/world/entity/Entity;)V",
            at = @At("HEAD"), cancellable = true)
    private static void ysm$extractPreview(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1,
                                           float size, float offsetY, Entity entity, CallbackInfo ci) {
        if (entity instanceof LivingEntity living && ModelPreviewRenderer.renderInventoryPreview(
                graphics, x0, y0, x1, y1, (int) size, offsetY,
                graphics.mouseX(), graphics.mouseY(), living)) {
            ci.cancel();
        }
    }
}
