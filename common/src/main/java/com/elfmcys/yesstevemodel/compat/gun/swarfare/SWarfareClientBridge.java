package com.elfmcys.yesstevemodel.compat.gun.swarfare;

import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.client.renderer.state.ItemLayerSnapshot;
import com.elfmcys.yesstevemodel.client.renderer.state.LayerSnapshot;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.ILoopType;
import com.elfmcys.yesstevemodel.geckolib3.core.enums.PlayState;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.util.RenderUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.compat.gun.tacz.ConditionTAC;
import com.elfmcys.yesstevemodel.compat.motion.OptionalMotionApi;

import java.util.List;

public final class SWarfareClientBridge {
    private static final String GUN = "com.atsuishio.superbwarfare.item.gun.GunItem";
    private static final String CLIENT = "com.atsuishio.superbwarfare.event.ClientEventHandler";
    private static final String DATA = "com.atsuishio.superbwarfare.data.gun.GunData";
    private static final Class<?>[] ENTITY_PARAMETER = {Entity.class};
    private static final Class<?>[] ITEM_PARAMETER = {ItemStack.class};
    private static final TagKey<Item> PISTOL = TagKey.create(Registries.ITEM, Identifier.parse("superbwarfare:animated/pistol"));
    private static final TagKey<Item> RPG = TagKey.create(Registries.ITEM, Identifier.parse("superbwarfare:animated/rpg"));
    private SWarfareClientBridge() { }

    public static boolean isLoaded() { return OptionalMotionApi.loaded("superbwarfare", GUN); }
    public static boolean isGunItem(ItemStack stack) { return !stack.isEmpty() && isLoaded() && OptionalMotionApi.instance(GUN, stack.getItem()); }
    public static boolean isPlayerAiming(Player player) {
        Object vehicle = player.getVehicle();
        return isLoaded() && OptionalMotionApi.instance("com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity", vehicle)
                && OptionalMotionApi.truth(OptionalMotionApi.call(vehicle, "hidePassenger", ENTITY_PARAMETER, player));
    }
    private static double clientValue(String name) { return OptionalMotionApi.number(OptionalMotionApi.staticField(CLIENT, name)); }
    public static Identifier getGunTexture(ItemStack stack) {
        return isGunItem(stack) ? BuiltInRegistries.ITEM.getKey(stack.getItem()) : null;
    }

    public static boolean extractGun(ItemStack stack, AnimatedGeoModel model, LivingEntity entity, PoseStack poses,
                                     ItemModelResolver items, List<LayerSnapshot> output) {
        if (!isGunItem(stack)) return false;
        boolean pistol = stack.is(PISTOL);
        var bones = pistol ? model.tacPistolBones() : model.tacRifleBones();
        if (bones.isEmpty()) return false;
        poses.pushPose();
        try {
            if (!RenderUtils.prepMatrixForLocator(poses, bones)) {
                if (pistol) poses.translate(0, -0.125, 0);
                poses.scale(0.65f, 0.65f, 0.65f);
                poses.mulPose(Axis.YP.rotationDegrees(pistol ? 90 : -180));
                if (pistol) poses.mulPose(Axis.ZP.rotationDegrees(-90));
                ItemStackRenderState item = new ItemStackRenderState();
                // Preserve the original renderStatic FIXED context, owner and seed.
                items.updateForTopItem(item, stack, ItemDisplayContext.FIXED, entity.level(), null, entity.getId());
                output.add(new ItemLayerSnapshot(poses.last().pose(), item));
            }
        } finally {
            poses.popPose();
        }
        return true;
    }
    public static PlayState handleTaczAnim(LivingEntity entity, AnimationEvent<? extends LivingAnimatable<? extends LivingEntity>> event,
                                           String animation, ILoopType loop) {
        if (!isGunItem(entity.getMainHandItem())) return null;
        String gunAnimation = "tac:" + animation;
        event.getController().setAnimation(event.getAnimatable().getAnimation(gunAnimation) == null ? animation : gunAnimation, loop);
        return PlayState.CONTINUE;
    }
    public static PlayState handleGunHoldAnim(ItemStack stack, AnimationEvent<? extends LivingAnimatable<? extends LivingEntity>> event) {
        if (!isLoaded()) return null;
        LivingEntity entity = event.getAnimatable().getEntity();
        boolean local = entity == Minecraft.getInstance().player;
        if (local && OptionalMotionApi.instance("com.atsuishio.superbwarfare.item.LungeMine", stack.getItem())) {
            String state = clientValue("lungeSprint") > 0 ? "sprint" : clientValue("lungeDraw") > 0 ? "draw"
                    : clientValue("lungeAttack") > 0 ? "fire" : entity.isSprinting() && entity.onGround() ? "run" : "idle";
            return play(event, "superbwarfare:lunge_mine_" + state, ILoopType.EDefaultLoopTypes.LOOP);
        }
        if (!isGunItem(stack)) return null;
        String animation;
        if (!entity.isSwimming() && entity.getPose() == Pose.SWIMMING) {
            animation = Math.abs(event.getLimbSwingAmount()) > 0.05 ? "tac:climb:" : "tac:climbing:";
        } else if (local && clientValue("zoomTime") > 0.3) {
            animation = "tac:aim:";
        } else if (entity.onGround() && entity.isSprinting()) {
            animation = "tac:run:";
        } else {
            animation = "tac:hold:";
        }
        return playByType(event, stack, animation, ILoopType.EDefaultLoopTypes.LOOP);
    }
    public static PlayState handleGunActionAnim(ItemStack stack, AnimationEvent<? extends LivingAnimatable<? extends LivingEntity>> event) {
        if (!isGunItem(stack)) return null;
        LivingEntity entity = event.getAnimatable().getEntity();
        if (entity != Minecraft.getInstance().player) return PlayState.STOP;
        Object data = OptionalMotionApi.callStatic(DATA, "from", ITEM_PARAMETER, stack);
        String animation = null;
        if (OptionalMotionApi.truth(OptionalMotionApi.call(data, "reloading"))
                && OptionalMotionApi.number(OptionalMotionApi.call(OptionalMotionApi.field(data, "reload"), "time")) > 40) {
            animation = "tac:reload:";
        } else if (clientValue("gunMelee") > 5) {
            animation = "tac:melee:";
        } else if (clientValue("fireRotTimer") > 0 && clientValue("fireRotTimer") < 1) {
            animation = !entity.isSwimming() && entity.getPose() == Pose.SWIMMING && Math.abs(event.getLimbSwingAmount()) <= 0.05
                    ? "tac:climbing:fire:" : clientValue("zoomTime") > 0.3 ? "tac:aim:fire:" : "tac:hold:fire:";
        }
        return animation == null ? PlayState.STOP : playByType(event, stack, animation, ILoopType.EDefaultLoopTypes.PLAY_ONCE);
    }
    private static PlayState playByType(AnimationEvent<? extends LivingAnimatable<? extends LivingEntity>> event,
                                        ItemStack stack, String prefix, ILoopType loop) {
        ConditionTAC condition = event.getAnimatable().getModelConfig().getTAC();
        if (condition != null) {
            String custom = condition.doTest(stack, prefix);
            if (!custom.isBlank()) return play(event, custom, loop);
        }
        return play(event, prefix + (stack.is(PISTOL) ? "pistol" : stack.is(RPG) ? "rpg" : "rifle"), loop);
    }
    private static PlayState play(AnimationEvent<? extends LivingAnimatable<? extends LivingEntity>> event, String name, ILoopType loop) {
        if (event.getAnimatable().getAnimation(name) == null) return null;
        event.getController().setAnimation(name, loop);
        return PlayState.CONTINUE;
    }
}
