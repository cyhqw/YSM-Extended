package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InventoryScreen.class)
public class InventoryScreenMixin {
    @Inject(method = "extractEntityInInventoryFollowsMouse", at = @At("HEAD"), cancellable = true)
    private static void ysm$extractPreview(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1,
                                           int size, float offsetY, float mouseX, float mouseY,
                                           LivingEntity entity, CallbackInfo ci) {
        if (ModelPreviewRenderer.renderInventoryPreview(
                graphics, x0, y0, x1, y1, size, offsetY, mouseX, mouseY, entity)) {
            ci.cancel();
        }
    }
}
