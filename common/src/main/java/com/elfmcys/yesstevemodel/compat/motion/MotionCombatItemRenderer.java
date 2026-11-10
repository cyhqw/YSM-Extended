package com.elfmcys.yesstevemodel.compat.motion;

import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.compat.gun.swarfare.SWarfareClientBridge;
import com.elfmcys.yesstevemodel.compat.slashblade.SlashBladeRenderBridge;

public final class MotionCombatItemRenderer {
    private MotionCombatItemRenderer() { }
    /** True also includes an intentionally hidden locator, preventing a duplicate vanilla hand item. */
    public static boolean render(LivingEntity entity, AnimatedGeoModel model, PoseStack poses, MultiBufferSource buffers,
                                  int light, ItemStack stack, float partialTick, boolean offhand) {
        if (stack.isEmpty()) return false;
        if (SlashBladeRenderBridge.render(entity, model, poses, buffers, light, stack, partialTick, offhand)) return true;
        return !offhand && SWarfareClientBridge.renderGun(stack, model, entity, poses, buffers, light);
    }
}
