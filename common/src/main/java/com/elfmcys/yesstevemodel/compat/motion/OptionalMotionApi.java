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

    public static Object callStatic(String owner, String name, Object... args) {
        return invoke(type(owner), null, name, args);
    }

    public static Object callStatic(String owner, String name) {
        return invoke(type(owner), null, name, NO_ARGUMENTS);
    }

    public static Object call(Object target, String name, Object... args) {
        return target == null ? null : invoke(target.getClass(), target, name, args);
    }

    public static Object call(Object target, String name) {
        return target == null ? null : invoke(target.getClass(), target, name, NO_ARGUMENTS);
    }

    public static boolean callSucceeded(Object target, String name, Object... args) {
        return target != null && invokeResult(target.getClass(), target, name, args).success();
    }

    public static boolean callStaticSucceeded(String owner, String name, Object... args) {
        return invokeResult(type(owner), null, name, args).success();
    }

    public static boolean supportsStatic(String owner, String name, Object... args) {
        Class<?> type = type(owner);
        return type != null && method(type, true, name, args) != null;
    }

    private static Object invoke(Class<?> owner, Object target, String name, Object[] args) {
        return invokeResult(owner, target, name, args).value();
    }

    private static MethodBinding method(Class<?> owner, boolean isStatic, String name, Object[] args) {
        var methods = METHODS.get(owner);
        MethodSet set = methods.get(name);
        if (set == null) set = methods.computeIfAbsent(name, ignored -> new MethodSet(owner, name));
        MethodBinding binding = set.binding(isStatic, args);
        return binding.method == null ? null : binding;
    }

    private static CallResult invokeResult(Class<?> owner, Object target, String name, Object[] args) {
        if (owner == null) return CallResult.UNAVAILABLE;
        MethodBinding binding = method(owner, target == null, name, args);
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

    private static Optional<Method> findMethod(Class<?> owner, boolean isStatic, String name, Object[] args) {
        try {
            for (Method method : owner.getMethods()) {
                if (!method.getName().equals(name) || Modifier.isStatic(method.getModifiers()) != isStatic
                        || method.getParameterCount() != args.length) continue;
                Class<?>[] types = method.getParameterTypes();
                boolean matches = true;
                for (int i = 0; i < types.length; i++) {
                    if (args[i] == null ? types[i].isPrimitive() : !boxed(types[i]).isInstance(args[i])) {
                        matches = false;
                        break;
                    }
                }
                if (matches && method.trySetAccessible()) return Optional.of(method);
            }
        } catch (RuntimeException | LinkageError exception) {
            warn(owner.getName() + "." + name, exception);
        }
        return Optional.empty();
    }

    private static Class<?> boxed(Class<?> type) {
        if (!type.isPrimitive()) return type;
        if (type == boolean.class) return Boolean.class;
        if (type == float.class) return Float.class;
        if (type == double.class) return Double.class;
        if (type == int.class) return Integer.class;
        if (type == long.class) return Long.class;
        if (type == byte.class) return Byte.class;
        if (type == short.class) return Short.class;
        if (type == char.class) return Character.class;
        return Void.class;
    }

    public static Object staticField(String owner, String name) {
        return com.elfmcys.yesstevemodel.compat.reflect.OptionalClientAccess.field(type(owner), name);
    }

    public static Object field(Object target, String name) {
        return com.elfmcys.yesstevemodel.compat.reflect.OptionalClientAccess.field(target, name);
    }

    /** Dynamic implementation classes are bound once; subsequent frames reuse the signature. */
    private static final class MethodSet {
        private final Class<?> owner;
        private final String name;
        private volatile MethodBinding[] bindings = new MethodBinding[0];
        private MethodSet(Class<?> owner, String name) { this.owner = owner; this.name = name; }
        private MethodBinding binding(boolean isStatic, Object[] args) {
            for (MethodBinding binding : bindings) if (binding.matches(isStatic, args)) return binding;
            return resolve(isStatic, args);
        }
        private synchronized MethodBinding resolve(boolean isStatic, Object[] args) {
            for (MethodBinding binding : bindings) if (binding.matches(isStatic, args)) return binding;
            Class<?>[] arguments = new Class<?>[args.length];
            for (int i = 0; i < args.length; i++) arguments[i] = args[i] == null ? Void.class : args[i].getClass();
            MethodBinding binding = new MethodBinding(isStatic, arguments, findMethod(owner, isStatic, name, args).orElse(null));
            MethodBinding[] next = Arrays.copyOf(bindings, bindings.length + 1);
            next[bindings.length] = binding;
            bindings = next;
            return binding;
        }
    }

    private static final class MethodBinding {
        private final boolean isStatic;
        private final Class<?>[] arguments;
        private volatile Method method;
        private MethodBinding(boolean isStatic, Class<?>[] arguments, Method method) {
            this.isStatic = isStatic; this.arguments = arguments; this.method = method;
        }
        private boolean matches(boolean candidateStatic, Object[] args) {
            if (isStatic != candidateStatic || arguments.length != args.length) return false;
            for (int i = 0; i < args.length; i++) if (arguments[i] != (args[i] == null ? Void.class : args[i].getClass())) return false;
            return true;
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
                api, exception.getClass().getSimpleName());
    }

    private record CallResult(boolean success, Object value) {
        private static final CallResult UNAVAILABLE = new CallResult(false, null);
    }
}
