package com.elfmcys.yesstevemodel.compat.gun.tacz.neoforge;

import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.ILoopType;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.enums.PlayState;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.util.StringPool;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/** Opt-in TaCZ integration; excluded from builds without a configured 26.2 API. */
public final class TacCompatImpl {

    private TacCompatImpl() {
    }

    public static boolean isLoaded() {
        return ModList.get().isLoaded("tacz");
    }

    public static void init() {
        if (isLoaded()) TacClientBridge.registerEvents();
    }

    public static void registerControllerFunctions(CtrlBinding binding) {
        if (isLoaded()) {
            TacClientBridge.registerControllerFunctions(binding);
            return;
        }
        binding.livingEntityVar("tac_hold_gun", ctx -> false);
        binding.livingEntityVar("tac_gun_type", ctx -> StringPool.EMPTY);
        binding.livingEntityVar("tac_gun_id", ctx -> StringPool.EMPTY);
        binding.livingEntityVar("tac_is_fire", ctx -> false);
        binding.livingEntityVar("tac_is_aim", ctx -> false);
        binding.livingEntityVar("tac_is_reload", ctx -> false);
        binding.livingEntityVar("tac_is_melee", ctx -> false);
        binding.livingEntityVar("tac_is_draw", ctx -> false);
        binding.livingEntityVar("tac_fire_mode", ctx -> StringPool.EMPTY);
    }

    public static void applyItemTransform(ItemStack stack, AnimatedGeoModel model, LivingEntity entity, PoseStack poseStack, int packedLightIn, float partialTicks) {
        if (isLoaded()) TacClientBridge.applyItemTransform(stack, model, entity, poseStack, packedLightIn);
    }

    public static PlayState handleTaczAnimState(LivingEntity entity, AnimationEvent<? extends LivingAnimatable<?>> event, String animation, ILoopType loopType) {
        return isLoaded() ? TacClientBridge.handleTaczAnimState(entity, event, animation, loopType) : null;
    }

    public static PlayState handleGunHoldAnimState(ItemStack stack, AnimationEvent<? extends LivingAnimatable<?>> event) {
        return isLoaded() ? TacClientBridge.handleGunHoldAnimState(stack, event) : null;
    }

    public static PlayState handleGunActionAnimState(ItemStack stack, AnimationEvent<? extends LivingAnimatable<?>> event) {
        return isLoaded() ? TacClientBridge.handleGunActionAnimState(stack, event) : null;
    }

    public static void handleGunSound(LivingEntity entity, ItemStack stack) {
        if (isLoaded()) TacClientBridge.handleGunSound(entity, stack);
    }

    public static void handleItemSound(ItemStack stack) {
        if (isLoaded()) TacClientBridge.handleItemSound(stack);
    }

    public static Identifier getGunTexture(ItemStack stack) {
        return isLoaded() ? TacClientBridge.getGunId(stack) : null;
    }
}
