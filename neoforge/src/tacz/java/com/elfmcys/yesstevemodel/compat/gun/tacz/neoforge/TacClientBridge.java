package com.elfmcys.yesstevemodel.compat.gun.tacz.neoforge;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.ILoopType;
import com.elfmcys.yesstevemodel.geckolib3.core.enums.PlayState;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.util.RenderUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.GunFireEvent;
import com.tacz.guns.api.event.common.GunMeleeEvent;
import com.tacz.guns.api.event.common.GunReloadEvent;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.client.model.functional.MuzzleFlashRender;
import com.tacz.guns.client.model.functional.ShellRender;
import com.tacz.guns.resource.index.CommonGunIndex;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.LogicalSide;
import net.neoforged.neoforge.common.NeoForge;
import com.elfmcys.yesstevemodel.compat.gun.tacz.ConditionTAC;

/** Client API for https://github.com/MUKSC/TACZ-1.21.1; loaded only when tacz is present. */
final class TacClientBridge {
    private TacClientBridge() { }

    static void registerControllerFunctions(CtrlBinding binding) {
        binding.livingEntityVar("tac_hold_gun", ctx -> isGun(ctx.entity().getMainHandItem()));
        binding.livingEntityVar("tac_gun_type", ctx -> getGunType(ctx.entity().getMainHandItem()));
        binding.livingEntityVar("tac_gun_id", ctx -> {
            ResourceLocation id = getGunId(ctx.entity().getMainHandItem());
            return id == null ? "" : id.toString();
        });
        binding.livingEntityVar("tac_is_fire", ctx -> shootCooldown(ctx.entity()) > 0);
        binding.livingEntityVar("tac_is_aim", ctx -> aimingProgress(ctx.entity()) > 0);
        binding.livingEntityVar("tac_is_reload", ctx -> isReloading(ctx.entity()));
        binding.livingEntityVar("tac_is_melee", ctx -> isGun(ctx.entity().getMainHandItem())
                && ctx.entity() instanceof IGunOperator operator && operator.getSynMeleeCoolDown() > 0);
        binding.livingEntityVar("tac_is_draw", ctx -> isGun(ctx.entity().getMainHandItem())
                && ctx.entity() instanceof IGunOperator operator && operator.getSynDrawCoolDown() > 0);
        binding.livingEntityVar("tac_fire_mode", ctx -> {
            FireMode mode = IGun.getMainHandFireMode(ctx.entity());
            return mode == FireMode.UNKNOWN ? "" : mode.name();
        });
    }

    static boolean isGun(ItemStack stack) {
        return !stack.isEmpty() && IGun.getIGunOrNull(stack) != null;
    }

    static ResourceLocation getGunId(ItemStack stack) {
        if (stack.isEmpty()) return null;
        IGun gun = IGun.getIGunOrNull(stack);
        // TaCZ owns the 1.21.1 component format; the registry item ID is shared by many guns.
        return gun == null ? null : gun.getGunId(stack);
    }

    static String getGunType(ItemStack stack) {
        ResourceLocation id = getGunId(stack);
        return id == null ? "" : TimelessAPI.getCommonGunIndex(id).map(CommonGunIndex::getType).orElse("");
    }

    private static float aimingProgress(LivingEntity entity) {
        return isGun(entity.getMainHandItem()) && entity instanceof IGunOperator operator
                ? operator.getSynAimingProgress() : 0;
    }

    private static long shootCooldown(LivingEntity entity) {
        if (!isGun(entity.getMainHandItem())) return 0;
        long synced = entity instanceof IGunOperator operator ? operator.getSynShootCoolDown() : 0;
        return entity instanceof IClientPlayerGunOperator local
                ? Math.max(synced, local.getClientShootCoolDown()) : synced;
    }

    private static boolean isReloading(LivingEntity entity) {
        return isGun(entity.getMainHandItem()) && entity instanceof IGunOperator operator
                && operator.getSynReloadState() != null && operator.getSynReloadState().getCountDown() > 0;
    }

    static PlayState handleTaczAnimState(LivingEntity entity, AnimationEvent<? extends LivingAnimatable<?>> event,
                                        String animation, ILoopType loop) {
        if (!isGun(entity.getMainHandItem())) return null;
        String gunAnimation = "tac:" + animation;
        event.getController().setAnimation(event.getAnimatable().getAnimation(gunAnimation) == null ? animation : gunAnimation, loop);
        return PlayState.CONTINUE;
    }

    static PlayState handleGunHoldAnimState(ItemStack stack, AnimationEvent<? extends LivingAnimatable<?>> event) {
        if (!isGun(stack)) return null;
        LivingEntity entity = event.getAnimatable().getEntity();
        String prefix;
        if (!entity.isSwimming() && entity.getPose() == Pose.SWIMMING) {
            prefix = Math.abs(event.getLimbSwingAmount()) > 0.05 ? "tac:climb:" : "tac:climbing:";
        } else if (aimingProgress(entity) > 0) {
            prefix = "tac:aim:";
        } else if (entity.onGround() && entity.isSprinting()) {
            prefix = "tac:run:";
        } else {
            prefix = "tac:hold:";
        }
        return playGunAnimation(stack, event, prefix, ILoopType.EDefaultLoopTypes.LOOP);
    }

    static PlayState handleGunActionAnimState(ItemStack stack, AnimationEvent<? extends LivingAnimatable<?>> event) {
        if (!isGun(stack)) return null;
        LivingEntity entity = event.getAnimatable().getEntity();
        if (event.getAnimatable().isExtraRenderFlag()) {
            event.getController().stopTransition();
            event.getAnimatable().setExtraRenderFlag(false);
        }
        String prefix;
        if (isReloading(entity)) {
            prefix = "tac:reload:";
        } else if (entity instanceof IGunOperator operator && operator.getSynMeleeCoolDown() > 0) {
            prefix = "tac:melee:";
        } else if (shootCooldown(entity) > 0) {
            prefix = !entity.isSwimming() && entity.getPose() == Pose.SWIMMING && Math.abs(event.getLimbSwingAmount()) <= 0.05
                    ? "tac:climbing:fire:" : aimingProgress(entity) > 0 ? "tac:aim:fire:" : "tac:hold:fire:";
        } else {
            // Let PLAY_ONCE finish even when the cooldown is shorter than the model's clip.
            return PlayState.CONTINUE;
        }
        return playGunAnimation(stack, event, prefix, ILoopType.EDefaultLoopTypes.PLAY_ONCE);
    }

    private static PlayState playGunAnimation(ItemStack stack, AnimationEvent<? extends LivingAnimatable<?>> event,
                                              String prefix, ILoopType loop) {
        ConditionTAC condition = event.getAnimatable().getModelConfig().getTAC();
        String custom = condition == null ? "" : condition.doTest(getGunId(stack), prefix);
        if (!custom.isEmpty() && event.getAnimatable().getAnimation(custom) != null) {
            event.getController().setAnimation(custom, loop);
            return PlayState.CONTINUE;
        }
        String type = getGunType(stack);
        if (type.isEmpty()) return null;
        String animation = prefix + (type.equals("pistol") ? "pistol" : type.equals("rpg") ? "rpg" : "rifle");
        if (event.getAnimatable().getAnimation(animation) == null) return null;
        event.getController().setAnimation(animation, loop);
        return PlayState.CONTINUE;
    }

    static void applyItemTransform(ItemStack stack, AnimatedGeoModel model, LivingEntity entity, PoseStack poses, int light) {
        String type = getGunType(stack);
        if (type.isEmpty()) return;
        boolean pistol = type.equals("pistol");
        var bones = pistol ? model.tacPistolBones() : model.tacRifleBones();
        if (bones.isEmpty()) return;
        poses.pushPose();
        try {
            // A hidden gun locator is how custom models hide the original TaCZ weapon.
            if (RenderUtils.prepMatrixForLocator(poses, bones)) return;
            if (pistol) poses.translate(0, -0.125, 0);
            poses.scale(0.65f, 0.65f, 0.65f);
            poses.mulPose(Axis.YP.rotationDegrees(pistol ? -90 : -180));
            if (pistol) poses.mulPose(Axis.ZP.rotationDegrees(90));
            Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, light,
                    OverlayTexture.NO_OVERLAY, poses, Minecraft.getInstance().renderBuffers().bufferSource(), entity.level(), entity.getId());
        } finally {
            poses.popPose();
        }
    }

    static void handleGunSound(LivingEntity entity, ItemStack stack) {
        if (!isGun(stack)) return;
        boolean self = entity == Minecraft.getInstance().player;
        MuzzleFlashRender.isSelf = self;
        ShellRender.isSelf = self;
    }

    static void handleItemSound(ItemStack stack) {
        if (!isGun(stack)) return;
        MuzzleFlashRender.isSelf = false;
        ShellRender.isSelf = false;
    }

    static void registerEvents() {
        NeoForge.EVENT_BUS.addListener(GunFireEvent.class, event -> restartAction(event.getShooter(), event.getLogicalSide()));
        NeoForge.EVENT_BUS.addListener(GunMeleeEvent.class, event -> restartAction(event.getShooter(), event.getLogicalSide()));
        NeoForge.EVENT_BUS.addListener(GunReloadEvent.class, event -> restartAction(event.getEntity(), event.getLogicalSide()));
    }

    private static void restartAction(LivingEntity entity, LogicalSide side) {
        // Integrated-server events must not touch the client animation state.
        if (side == LogicalSide.CLIENT && entity.level().isClientSide()) {
            PlayerCapability.get(entity).ifPresent(capability -> capability.setExtraRenderFlag(true));
        }
    }
}
