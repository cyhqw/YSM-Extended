package com.elfmcys.yesstevemodel.compat.bettercombat;

import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import com.elfmcys.yesstevemodel.compat.motion.OptionalMotionApi;

import java.lang.reflect.Proxy;

public final class BetterCombatClientBridge {
    private static boolean initialized;
    private BetterCombatClientBridge() { }
    public static boolean isLoaded() {
        return OptionalMotionApi.loaded("bettercombat", "net.bettercombat.client.animation.AttackAnimationSubStack");
    }
    public static synchronized void initialize() {
        if (initialized || !isLoaded()) return;
        Class<?> listenerType = OptionalMotionApi.type("net.bettercombat.api.client.BetterCombatClientEvents$PlayerAttackStart");
        Object publisher = OptionalMotionApi.staticField("net.bettercombat.api.client.BetterCombatClientEvents", "ATTACK_START");
        if (listenerType == null || publisher == null) return;
        Object listener = Proxy.newProxyInstance(listenerType.getClassLoader(), new Class<?>[]{listenerType}, (proxy, method, args) -> {
            if (method.getName().equals("onPlayerAttackStart") && args != null && args.length == 2 && args[0] instanceof LocalPlayer player) {
                player.swingingArm = OptionalMotionApi.truth(OptionalMotionApi.call(args[1], "isOffHand")) ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                player.swingTime = -1;
                player.swinging = true;
                return null;
            }
            return switch (method.getName()) {
                case "toString" -> "YSM-Extended client attack observer";
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> args != null && args.length == 1 && proxy == args[0];
                default -> null;
            };
        });
        initialized = OptionalMotionApi.callSucceeded(publisher, "register", listener);
    }
    public static void registerBindings(CtrlBinding binding) {
        binding.clientPlayerEntityVar("bcombat_attack_animation", ctx -> {
            if (!isLoaded()) return "";
            Object stack = OptionalMotionApi.field(ctx.entity(), "attackAnimation");
            return OptionalMotionApi.keyframeName(OptionalMotionApi.field(stack, "base"));
        });
    }
}
