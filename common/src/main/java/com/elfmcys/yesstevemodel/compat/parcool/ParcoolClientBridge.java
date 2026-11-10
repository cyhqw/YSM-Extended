package com.elfmcys.yesstevemodel.compat.parcool;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import com.elfmcys.yesstevemodel.client.animation.predicate.PlayerSpecialAnimationPredicate;
import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.geckolib3.core.controller.CompositeAnimationController;
import com.elfmcys.yesstevemodel.geckolib3.core.controller.IAnimationController;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import org.apache.commons.lang3.tuple.Pair;
import com.elfmcys.yesstevemodel.compat.motion.OptionalMotionApi;

import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Predicate;

/** ParCool 4 animation sets replaced the 1.20.1 Animator/capability API. */
public final class ParcoolClientBridge {
    private static final String ANIMATOR = "com.alrex.parcool.client.animation.system.PlayerAnimator";
    private static final Class<?>[] PLAYER_PARAMETER = {AbstractClientPlayer.class};
    private ParcoolClientBridge() { }

    public static boolean isLoaded() {
        return (GeneralConfig.PARCOOL == null || GeneralConfig.PARCOOL.get())
                && OptionalMotionApi.loaded("parcool", ANIMATOR);
    }

    public static Optional<Pair<String, String>> getInCompatibleInfo() { return Optional.empty(); }

    public static Optional<BiFunction<String, CustomPlayerEntity, IAnimationController<CustomPlayerEntity>>> getControllerFactory() {
        return isLoaded() ? Optional.of((name, entity) -> new CompositeAnimationController<>(entity, name, 0.1f,
                new PlayerSpecialAnimationPredicate())) : Optional.empty();
    }

    public static boolean isPlayerParcooling(Player player) {
        String name = getActionName(player);
        // The ordinary locomotion controller must keep working on older models without ParCool 4 clips.
        return name != null && PlayerCapability.get(player).filter(cap -> cap.isModelActive() && cap.getModelAssembly() != null && cap.getAnimation(name) != null).isPresent();
    }

    public static String getActionName(Player player) {
        if (!isLoaded() || !(player instanceof AbstractClientPlayer)) return null;
        Object animator = OptionalMotionApi.callStatic(ANIMATOR, "get", PLAYER_PARAMETER, player);
        if (animator == null || OptionalMotionApi.truth(OptionalMotionApi.call(animator, "isIdle"))) return null;
        Object entries = OptionalMotionApi.field(OptionalMotionApi.field(animator, "animationProcessor"), "animators");
        if (!(entries instanceof List<?> list)) return null;
        for (int index = list.size() - 1; index >= 0; index--) {
            Object entry = list.get(index);
            Object working = OptionalMotionApi.call(entry, "animator");
            if (working == null || OptionalMotionApi.truth(OptionalMotionApi.call(working, "isFinished"))) continue;
            Object location = OptionalMotionApi.call(OptionalMotionApi.call(entry, "registration"), "location");
            if (!(location instanceof ResourceLocation id)) continue;
            boolean mirror = OptionalMotionApi.truth(OptionalMotionApi.field(working, "mirror"));
            String path = id.getPath();
            if (path.equals("crawl")) continue; // Vanilla/YSM swimming pose already supplies crawling.
            PlayerCapability model = PlayerCapability.get(player).filter(cap -> cap.isModelActive() && cap.getModelAssembly() != null).orElse(null);
            return selectAnimation(id.getNamespace(), path, mirror, name -> model != null && model.getAnimation(name) != null);
        }
        return null;
    }

    static String selectAnimation(String namespace, String path, boolean mirror, Predicate<String> hasAnimation) {
        String raw = namespace + ":" + path;
        if (!namespace.equals("parcool")) return raw;
        String directional = raw;
        if (path.equals("dodge_right") && mirror) directional = "parcool:dodge_left";
        if (path.equals("horizontal_wall_run") || path.equals("wall_jump")) directional += mirror ? "_right" : "_left";
        // Side-specific clips take precedence: a mirrored dodge must not play the right-hand clip.
        if (!directional.equals(raw) && hasAnimation.test(directional)) return directional;
        if (!(path.equals("dodge_right") && mirror) && hasAnimation.test(raw)) return raw;
        String legacy = switch (path) {
            case "fast_run" -> "fast_running";
            case "slide" -> "sliding";
            case "wall_run" -> "vertical_wall_run";
            case "trick_jump_forward" -> "flipping_front";
            case "trick_jump_back" -> "flipping_back";
            case "breakfall_forward" -> "roll_front";
            default -> null;
        };
        return legacy != null && hasAnimation.test("parcool:" + legacy) ? "parcool:" + legacy : directional;
    }

    public static void registerBindings(CtrlBinding binding) {
        binding.livingEntityVar("parcool_state", ctx -> {
            String name = ctx.entity() instanceof Player player ? getActionName(player) : null;
            return name == null ? "" : name.substring(name.indexOf(':') + 1);
        });
    }
}
