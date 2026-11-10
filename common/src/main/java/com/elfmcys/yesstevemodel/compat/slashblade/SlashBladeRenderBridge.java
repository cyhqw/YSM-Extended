package com.elfmcys.yesstevemodel.compat.slashblade;

import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/** Retained entry points; SlashBlade's old MultiBufferSource draw API does not exist in 26.2. */
public final class SlashBladeRenderBridge {
    private SlashBladeRenderBridge() { }

    public static boolean render(LivingEntity entity, AnimatedGeoModel model, PoseStack poses, Object buffers,
                                  int light, ItemStack stack, float partialTick, boolean offhand) {
        // Keep ordinary item rendering until a native extraction/submit adapter is verified.
        return false;
    }

    public static void renderOnEntity(LivingEntity entity, AnimatedGeoModel model, PoseStack poses,
                                      Object buffers, int light, ItemStack stack, float partialTick) {
        render(entity, model, poses, buffers, light, stack, partialTick, false);
    }

    public static void renderRightWaist(AnimatedGeoModel model, PoseStack poses, Object buffers, int light, ItemStack stack) {
        render(null, model, poses, buffers, light, stack, 0, true);
    }
}
