package com.elfmcys.yesstevemodel.compat.bettercombat;

import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;
import com.elfmcys.yesstevemodel.compat.motion.OptionalMotionApi;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;

public final class BetterCombatClientBridge {
    private static final String CLIENT_EVENTS = "net.bettercombat.api.client.BetterCombatClientEvents";
    private static boolean initializationAttempted;
    private static volatile boolean initialized;
    private BetterCombatClientBridge() { }
    public static boolean isLoaded() {
        return OptionalMotionApi.loaded("bettercombat", CLIENT_EVENTS);
    }
    public static synchronized void initialize() {
        if (initializationAttempted) return;
        try {
            if (!isLoaded()) return;
            initializationAttempted = true;
            Class<?> listenerType = OptionalMotionApi.type(CLIENT_EVENTS + "$PlayerAttackStart");
            Class<?> attackHandType = OptionalMotionApi.type("net.bettercombat.api.AttackHand");
            Object publisher = OptionalMotionApi.staticField(CLIENT_EVENTS, "ATTACK_START");
            if (listenerType == null || attackHandType == null || publisher == null) {
                throw new NoSuchMethodException("Better Combat attack-start API is unavailable");
            }
            // Publisher<T>.register(T) erases to Object.
            Method register = publisher.getClass().getMethod("register", Object.class);
            if (Modifier.isStatic(register.getModifiers()) || register.getReturnType() != void.class) {
                throw new NoSuchMethodException("Better Combat publisher contract differs");
            }
            Object listener = createListener(listenerType, attackHandType);
            register.invoke(publisher, listener);
            initialized = true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException exception) {
            // A publisher may have stored the listener before failing; never register it twice.
            initializationAttempted = true;
            OptionalMotionApi.warn("Better Combat attack observer initialization",
                    exception instanceof InvocationTargetException target ? target.getCause() : exception);
        }
    }

    private static Object createListener(Class<?> listenerType, Class<?> attackHandType) throws NoSuchMethodException {
        if (!listenerType.isInterface()) throw new NoSuchMethodException("Better Combat listener is not an interface");
        Method attackStart = listenerType.getMethod("onPlayerAttackStart", LocalPlayer.class, attackHandType);
        Method offHand = attackHandType.getMethod("isOffHand");
        if (Modifier.isStatic(attackStart.getModifiers()) || attackStart.getReturnType() != void.class
                || Modifier.isStatic(offHand.getModifiers()) || offHand.getReturnType() != boolean.class) {
            throw new NoSuchMethodException("Better Combat attack-start contract differs");
        }
        for (Method method : listenerType.getMethods()) {
            if (Modifier.isAbstract(method.getModifiers()) && !method.equals(attackStart)) {
                throw new NoSuchMethodException("Unsupported Better Combat callback: " + method);
            }
        }
        return Proxy.newProxyInstance(listenerType.getClassLoader(), new Class<?>[]{listenerType}, (proxy, method, args) -> {
            if (method.equals(attackStart)) {
                if (!initialized || !(args[0] instanceof LocalPlayer player) || args[1] == null) return null;
                try {
                    boolean isOffHand = (boolean) offHand.invoke(args[1]);
                    InteractionHand hand = isOffHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                    player.swing(hand, player.getItemInHand(hand)
                            .getOrDefault(DataComponents.ATTACK_ANIMATION, SwingAnimation.DEFAULT), false);
                } catch (ReflectiveOperationException | LinkageError | RuntimeException exception) {
                    OptionalMotionApi.warn("Better Combat attack hand",
                            exception instanceof InvocationTargetException target ? target.getCause() : exception);
                }
                return null;
            }
            if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args);
            return switch (method.getName()) {
                case "toString" -> "YSM-Extended client attack observer";
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> args != null && args.length == 1 && proxy == args[0];
                default -> throw new UnsupportedOperationException("Unsupported Better Combat callback: " + method);
            };
        });
    }
    public static void registerBindings(CtrlBinding binding) {
        binding.clientPlayerEntityVar("bcombat_attack_animation", ctx -> {
            if (!OptionalMotionApi.loaded("bettercombat", "net.bettercombat.client.animation.AttackAnimationSubStack")) return "";
            Object stack = OptionalMotionApi.field(ctx.entity(), "attackAnimation");
            return OptionalMotionApi.keyframeName(OptionalMotionApi.field(stack, "base"));
        });
    }
}
