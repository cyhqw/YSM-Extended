package com.elfmcys.yesstevemodel.compat.firstperson;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import com.elfmcys.yesstevemodel.compat.motion.OptionalMotionApi;
import com.elfmcys.yesstevemodel.compat.iris.IrisCompat;

import java.lang.reflect.Proxy;

public final class FirstPersonClientBridge {
    private static final String API = "dev.tr7zw.firstperson.api.FirstPersonAPI";
    private static volatile float cameraDistance = 1.5f;
    private static boolean handlerRegistered;

    private FirstPersonClientBridge() { }

    public static boolean isLoaded() {
        return OptionalMotionApi.loaded("firstperson", API) || OptionalMotionApi.loaded("firstpersonmod", API);
    }

    public static boolean isFirstPersonActive() {
        return isLoaded() && OptionalMotionApi.truth(OptionalMotionApi.callStatic(API, "isRenderingPlayer"));
    }

    public static boolean shouldHideHead() { return isFirstPersonActive() && !IrisCompat.isRenderingShadowPass(); }

    public static void setCameraDistance(float distance) {
        if (!Float.isFinite(distance)) return;
        cameraDistance = distance / 16.0f;
        registerHandler();
    }

    private static synchronized void registerHandler() {
        if (handlerRegistered || !isLoaded()) return;
        Class<?> handlerType = OptionalMotionApi.type("dev.tr7zw.firstperson.api.PlayerOffsetHandler");
        if (handlerType == null || !handlerType.isInterface()) return;
        Object handler = Proxy.newProxyInstance(handlerType.getClassLoader(), new Class<?>[]{handlerType}, (proxy, method, args) -> {
            if (method.getName().equals("applyOffset") && args != null && args.length == 4 && args[3] instanceof Vec3 offset) {
                if (!GeneralConfig.DISABLE_SELF_MODEL.get() && args[0] instanceof Player player
                        && PlayerCapability.get(player).filter(cap -> cap.isModelActive() && cap.getModelAssembly() != null).isPresent()) {
                    return new Vec3(offset.x(), 1.5f - cameraDistance, offset.z());
                }
                return offset;
            }
            return switch (method.getName()) {
                case "toString" -> "YSM-Extended player camera offset";
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> args != null && args.length == 1 && proxy == args[0];
                default -> null;
            };
        });
        handlerRegistered = OptionalMotionApi.callStaticSucceeded(API, "registerPlayerHandler", handler);
    }
}
