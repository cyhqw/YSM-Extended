package com.elfmcys.yesstevemodel.compat.gun.swarfare.neoforge;

import com.elfmcys.yesstevemodel.compat.gun.swarfare.SWarfareClientBridge;

import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.client.renderer.state.LayerSnapshot;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.ILoopType;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.enums.PlayState;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.item.ItemModelResolver;

import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public final class SWarfareCompatImpl {

    private SWarfareCompatImpl() {
    }


    public static boolean isLoaded() {
        return SWarfareClientBridge.isLoaded();
    }


    public static boolean isGunItem(ItemStack itemStack) {
        return SWarfareClientBridge.isGunItem(itemStack);
    }


    public static boolean isPlayerAiming(Player player) {
        return SWarfareClientBridge.isPlayerAiming(player);
    }


    public static boolean extractGun(ItemStack stack, AnimatedGeoModel model, LivingEntity entity, PoseStack poseStack,
                                     ItemModelResolver items, List<LayerSnapshot> output) {
        return SWarfareClientBridge.extractGun(stack, model, entity, poseStack, items, output);
    }


    public static PlayState handleTaczAnim(LivingEntity entity, AnimationEvent<? extends LivingAnimatable<? extends LivingEntity>> event, String str, ILoopType loopType) {
        return SWarfareClientBridge.handleTaczAnim(entity, event, str, loopType);
    }


    public static PlayState handleGunHoldAnim(ItemStack stack, AnimationEvent<? extends LivingAnimatable<? extends LivingEntity>> event) {
        return SWarfareClientBridge.handleGunHoldAnim(stack, event);
    }


    public static PlayState handleGunActionAnim(ItemStack stack, AnimationEvent<? extends LivingAnimatable<? extends LivingEntity>> event) {
        return SWarfareClientBridge.handleGunActionAnim(stack, event);
    }


    public static Identifier getGunTexture(ItemStack stack) {
        return SWarfareClientBridge.getGunTexture(stack);
    }
}

