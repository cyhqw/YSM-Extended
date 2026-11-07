package com.elfmcys.yesstevemodel.compat.slashblade.neoforge;

import com.elfmcys.yesstevemodel.compat.slashblade.SlashBladeRenderBridge;

import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

public final class SlashBladeRendererImpl {

    private SlashBladeRendererImpl() {
    }


    public static void renderOnEntity(LivingEntity entity, AnimatedGeoModel model, PoseStack poseStack, Object bufferSource, int packedLight, ItemStack stack, float partialTick) {
        SlashBladeRenderBridge.renderOnEntity(entity, model, poseStack, bufferSource, packedLight, stack, partialTick);
    }


    public static void renderRightWaist(AnimatedGeoModel model, PoseStack poseStack, Object bufferSource, int packedLight, ItemStack stack) {
        SlashBladeRenderBridge.renderRightWaist(model, poseStack, bufferSource, packedLight, stack);
    }
}

