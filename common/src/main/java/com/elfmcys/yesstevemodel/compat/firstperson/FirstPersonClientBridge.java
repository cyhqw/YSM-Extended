package com.elfmcys.yesstevemodel.compat.firstperson;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.phys.Vec3;
import com.elfmcys.yesstevemodel.compat.motion.OptionalMotionApi;
import com.elfmcys.yesstevemodel.compat.iris.IrisCompat;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;

public final class FirstPersonClientBridge {
    private static final String API = "dev.tr7zw.firstperson.api.FirstPersonAPI";
    private static volatile float cameraDistance = 1.5f;
    private static volatile boolean handlerRegistered;
    private static boolean handlerRegistrationAttempted;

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
        if (handlerRegistrationAttempted) return;
        try {
            if (!isLoaded()) return;
            // Registration may add the handler before throwing; never repeat that side effect.
            handlerRegistrationAttempted = true;
            Class<?> api = OptionalMotionApi.type(API);
            if (api == null) throw new ClassNotFoundException(API);
            Method register = api.getMethod("registerPlayerHandler", Object.class);
            if (!Modifier.isStatic(register.getModifiers()) || register.getReturnType() != void.class) {
                throw new NoSuchMethodException("First Person registerPlayerHandler must be static void(Object)");
            }
            Class<?> handlerType = OptionalMotionApi.type("dev.tr7zw.firstperson.api.PlayerOffsetHandler");
            register.invoke(null, createHandler(handlerType));
            handlerRegistered = true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            handlerRegistrationAttempted = true;
            OptionalMotionApi.warn(API + ".registerPlayerHandler", exception instanceof InvocationTargetException target
                    ? target.getCause() : exception);
        }
    }

    static Object createHandler(Class<?> handlerType) throws ReflectiveOperationException {
        if (handlerType == null || !handlerType.isInterface()) {
            throw new NoSuchMethodException("First Person PlayerOffsetHandler must be an interface");
        }
        // First Person 2.7.3 API; this does not establish a Minecraft 26.2 runtime contract.
        Method applyOffset = handlerType.getMethod("applyOffset", AbstractClientPlayer.class, float.class, Vec3.class, Vec3.class);
        if (applyOffset.getReturnType() != Vec3.class || Modifier.isStatic(applyOffset.getModifiers())) {
            throw new NoSuchMethodException("First Person applyOffset contract differs");
        }
        for (Method method : handlerType.getMethods()) {
            if (Modifier.isAbstract(method.getModifiers()) && !method.equals(applyOffset)) {
                throw new NoSuchMethodException("Unsupported First Person handler method: " + method);
            }
        }
        return Proxy.newProxyInstance(handlerType.getClassLoader(), new Class<?>[]{handlerType}, (proxy, method, args) -> {
            if (method.equals(applyOffset)) {
                Vec3 offset = (Vec3) args[3];
                if (!handlerRegistered) return offset;
                try {
                    if (!GeneralConfig.DISABLE_SELF_MODEL.get() && args[0] instanceof AbstractClientPlayer player
                            && PlayerCapability.get(player).filter(cap -> cap.isModelActive() && cap.getModelAssembly() != null).isPresent()) {
                        return new Vec3(offset.x(), 1.5f - cameraDistance, offset.z());
                    }
                } catch (RuntimeException | LinkageError exception) {
                    OptionalMotionApi.warn(API + ".applyOffset", exception);
                }
                return offset;
            }
            if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args);
            return switch (method.getName()) {
                case "toString" -> "YSM-Extended player camera offset";
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> args != null && args.length == 1 && proxy == args[0];
                default -> throw new UnsupportedOperationException("Unsupported First Person handler method: " + method);
            };
        });
    }
}
