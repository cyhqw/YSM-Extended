package com.elfmcys.yesstevemodel.compat.motion;

import com.elfmcys.yesstevemodel.client.renderer.state.LayerSnapshot;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.compat.gun.swarfare.SWarfareClientBridge;
import com.elfmcys.yesstevemodel.compat.CompatPolicy;

import java.util.List;

public final class MotionCombatItemRenderer {
    private MotionCombatItemRenderer() { }
    /** True also includes an intentionally hidden locator, preventing a duplicate vanilla hand item. */
    public static boolean extract(LivingEntity entity, AnimatedGeoModel model, PoseStack poses, ItemModelResolver items,
                                   List<LayerSnapshot> output, ItemStack stack, boolean offhand) {
        if (!CompatPolicy.MOTION || stack.isEmpty()) return false;
        // SlashBlade's separate sheath/luminous renderer still needs a verified native 26.2 API.
        return !offhand && SWarfareClientBridge.extractGun(stack, model, entity, poses, items, output);
    }
}
