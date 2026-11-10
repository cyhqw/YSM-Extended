package com.elfmcys.yesstevemodel.compat.ironsspellbooks;

import com.elfmcys.yesstevemodel.client.animation.IAnimationPredicate;
import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.geckolib3.core.enums.PlayState;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import com.elfmcys.yesstevemodel.compat.motion.OptionalMotionApi;
import com.elfmcys.yesstevemodel.compat.playeranimator.PlayerAnimatorClientBridge;

public final class SpellbooksClientBridge {
    private static final String ANIMATIONS = "io.redspace.ironsspellbooks.api.spells.SpellAnimations";
    private static final Class<?>[] PLAYER_PARAMETER = {AbstractClientPlayer.class};
    private static final Class<?>[] RESOURCE_PARAMETER = {ResourceLocation.class};
    private SpellbooksClientBridge() { }
    public static boolean isLoaded() {
        return OptionalMotionApi.loaded("irons_spellbooks", ANIMATIONS) && PlayerAnimatorClientBridge.isLoaded();
    }
    public static void registerBindings(CtrlBinding binding) {
        binding.clientPlayerEntityVar("iss_animation", ctx -> animationName(ctx.entity(), null));
    }
    private static String animationName(LivingEntity entity, AnimationEvent<?> event) {
        if (!isLoaded() || !(entity instanceof AbstractClientPlayer)) return "";
        Object data = OptionalMotionApi.callStatic(PlayerAnimatorClientBridge.ACCESS, "getPlayerAssociatedData", PLAYER_PARAMETER, entity);
        Object id = OptionalMotionApi.staticField(ANIMATIONS, "ANIMATION_RESOURCE");
        if (id == null) return "";
        Object layer = OptionalMotionApi.call(data, "get", RESOURCE_PARAMETER, id);
        String name = OptionalMotionApi.keyframeName(layer);
        if (!name.isEmpty() && event != null && OptionalMotionApi.number(OptionalMotionApi.call(OptionalMotionApi.call(layer, "getAnimation"), "getTick")) == 0) {
            event.getController().stopTransition();
        }
        return name;
    }
    public static PlayState resolvePlayState(AnimationEvent<LivingAnimatable<?>> event, LivingEntity entity) {
        String name = animationName(entity, event);
        if (name.isBlank()) return null;
        String animation = "iss:" + name;
        return event.getAnimatable().getAnimation(animation) == null ? null : IAnimationPredicate.predicate(event, animation);
    }
}
