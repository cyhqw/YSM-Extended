package com.elfmcys.yesstevemodel.compat.motion;

import com.elfmcys.yesstevemodel.YesSteveModel;
import dev.architectury.platform.Platform;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Optional, client-side APIs. No optional class is linked from a method signature. */
public final class OptionalMotionApi {
    private static final Map<String, Optional<Class<?>>> CLASSES = new ConcurrentHashMap<>();
    private static final ClassValue<Map<String, MethodSet>> METHODS = new ClassValue<>() {
        @Override protected Map<String, MethodSet> computeValue(Class<?> type) {
            return new ConcurrentHashMap<>();
        }
    };
    private static final Class<?>[] NO_PARAMETERS = new Class<?>[0];
    private static final Object[] NO_ARGUMENTS = new Object[0];
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    private OptionalMotionApi() { }

    public static boolean loaded(String modId, String apiClass) {
        return Platform.isModLoaded(modId) && type(apiClass) != null;
    }

    public static Class<?> type(String name) {
        return CLASSES.computeIfAbsent(name, key -> {
            try {
                return Optional.of(Class.forName(key, false, OptionalMotionApi.class.getClassLoader()));
            } catch (ClassNotFoundException | LinkageError exception) {
                return Optional.empty();
            }
        }).orElse(null);
    }

    public static boolean instance(String name, Object value) {
        Class<?> type = type(name);
        return type != null && type.isInstance(value);
    }

    public static Object callStatic(String owner, String name, Class<?>[] parameters, Object... args) {
        return invoke(type(owner), null, name, parameters, args);
    }

    public static Object callStatic(String owner, String name) {
        return invoke(type(owner), null, name, NO_PARAMETERS, NO_ARGUMENTS);
    }

    public static Object call(Object target, String name, Class<?>[] parameters, Object... args) {
        return target == null ? null : invoke(target.getClass(), target, name, parameters, args);
    }

    public static Object call(Object target, String name) {
        return target == null ? null : invoke(target.getClass(), target, name, NO_PARAMETERS, NO_ARGUMENTS);
    }

    public static boolean callSucceeded(Object target, String name, Class<?>[] parameters, Object... args) {
        return target != null && invokeResult(target.getClass(), target, name, parameters, args).success();
    }

    public static boolean callSucceeded(Object target, String name) {
        return callSucceeded(target, name, NO_PARAMETERS, NO_ARGUMENTS);
    }

    public static boolean callStaticSucceeded(String owner, String name, Class<?>[] parameters, Object... args) {
        return invokeResult(type(owner), null, name, parameters, args).success();
    }

    public static boolean callStaticSucceeded(String owner, String name) {
        return callStaticSucceeded(owner, name, NO_PARAMETERS, NO_ARGUMENTS);
    }

    public static boolean supportsStatic(String owner, String name, Class<?>... parameters) {
        Class<?> type = type(owner);
        return type != null && method(type, true, name, parameters) != null;
    }

    private static Object invoke(Class<?> owner, Object target, String name, Class<?>[] parameters, Object[] args) {
        return invokeResult(owner, target, name, parameters, args).value();
    }

    private static MethodBinding method(Class<?> owner, boolean isStatic, String name, Class<?>[] parameters) {
        for (Class<?> parameter : parameters) if (parameter == null) return null;
        var methods = METHODS.get(owner);
        MethodSet set = methods.get(name);
        if (set == null) set = methods.computeIfAbsent(name, ignored -> new MethodSet(owner, name));
        MethodBinding binding = set.binding(isStatic, parameters);
        return binding.method == null ? null : binding;
    }

    private static CallResult invokeResult(Class<?> owner, Object target, String name, Class<?>[] parameters, Object[] args) {
        if (owner == null) return CallResult.UNAVAILABLE;
        MethodBinding binding = method(owner, target == null, name, parameters);
        if (binding == null) return CallResult.UNAVAILABLE;
        Method method = binding.method;
        if (method == null) return CallResult.UNAVAILABLE;
        try {
            return new CallResult(true, method.invoke(target, args));
        } catch (InvocationTargetException exception) {
            if (exception.getCause() instanceof LinkageError) binding.method = null;
            warn(owner.getName() + "." + name, exception.getCause());
            return CallResult.UNAVAILABLE;
        } catch (ReflectiveOperationException | LinkageError exception) {
            binding.method = null;
            warn(owner.getName() + "." + name, exception);
            return CallResult.UNAVAILABLE;
        } catch (RuntimeException exception) {
            warn(owner.getName() + "." + name, exception);
            return CallResult.UNAVAILABLE;
        }
    }

    private static Optional<Method> findMethod(Class<?> owner, boolean isStatic, String name, Class<?>[] parameters) {
        try {
            Method method = owner.getMethod(name, parameters);
            if (Modifier.isStatic(method.getModifiers()) == isStatic && method.trySetAccessible()) return Optional.of(method);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError exception) {
            warn(owner.getName() + "." + name, exception);
        }
        return Optional.empty();
    }

    public static Object staticField(String owner, String name) {
        return com.elfmcys.yesstevemodel.compat.reflect.OptionalClientAccess.field(type(owner), name);
    }

    public static Object field(Object target, String name) {
        return com.elfmcys.yesstevemodel.compat.reflect.OptionalClientAccess.field(target, name);
    }

    /** Bind the declared API signature, never an overload inferred from runtime argument types. */
    private static final class MethodSet {
        private final Class<?> owner;
        private final String name;
        private volatile MethodBinding[] bindings = new MethodBinding[0];
        private MethodSet(Class<?> owner, String name) { this.owner = owner; this.name = name; }
        private MethodBinding binding(boolean isStatic, Class<?>[] parameters) {
            for (MethodBinding binding : bindings) if (binding.matches(isStatic, parameters)) return binding;
            return resolve(isStatic, parameters);
        }
        private synchronized MethodBinding resolve(boolean isStatic, Class<?>[] parameters) {
            for (MethodBinding binding : bindings) if (binding.matches(isStatic, parameters)) return binding;
            Class<?>[] signature = parameters.clone();
            MethodBinding binding = new MethodBinding(isStatic, signature, findMethod(owner, isStatic, name, signature).orElse(null));
            MethodBinding[] next = Arrays.copyOf(bindings, bindings.length + 1);
            next[bindings.length] = binding;
            bindings = next;
            return binding;
        }
    }

    private static final class MethodBinding {
        private final boolean isStatic;
        private final Class<?>[] parameters;
        private volatile Method method;
        private MethodBinding(boolean isStatic, Class<?>[] parameters, Method method) {
            this.isStatic = isStatic; this.parameters = parameters; this.method = method;
        }
        private boolean matches(boolean candidateStatic, Class<?>[] candidateParameters) {
            return isStatic == candidateStatic && Arrays.equals(parameters, candidateParameters);
        }
    }

    public static boolean truth(Object value) { return Boolean.TRUE.equals(value); }
    public static double number(Object value) { return value instanceof Number number ? number.doubleValue() : 0; }
    public static String text(Object value) { return value instanceof String string ? string : ""; }
    public static String enumName(Object value) { return value instanceof Enum<?> constant ? constant.name() : ""; }

    public static String keyframeName(Object layer) {
        if (!truth(call(layer, "isActive"))) return "";
        Object animation = call(layer, "getAnimation");
        if (!instance("dev.kosmx.playerAnim.api.layered.KeyframeAnimationPlayer", animation)
                || !truth(call(animation, "isActive"))) return "";
        Object extra = field(call(animation, "getData"), "extraData");
        return extra instanceof Map<?, ?> map ? text(map.get("name")) : "";
    }

    public static void warn(String api, Throwable exception) {
        if (WARNED.add(api)) YesSteveModel.LOGGER.warn("Optional client compatibility API unavailable: {} ({})",
                api, exception.toString());
    }

    private record CallResult(boolean success, Object value) {
        private static final CallResult UNAVAILABLE = new CallResult(false, null);
    }
}
