package com.elfmcys.yesstevemodel.compat.reflect;

import com.elfmcys.yesstevemodel.YesSteveModel;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.InvocationTargetException;
import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Optional client APIs. Only mod-owned, verified member names belong here, never mapped Minecraft names. */
public final class OptionalClientAccess {
    private static final ConcurrentHashMap<String, Optional<Class<?>>> TYPES = new ConcurrentHashMap<>();
    private static final ClassValue<ConcurrentHashMap<String, MethodSet>> METHODS = new ClassValue<>() {
        @Override protected ConcurrentHashMap<String, MethodSet> computeValue(Class<?> type) {
            return new ConcurrentHashMap<>();
        }
    };
    private static final ClassValue<ConcurrentHashMap<String, FieldBinding>> FIELDS = new ClassValue<>() {
        @Override protected ConcurrentHashMap<String, FieldBinding> computeValue(Class<?> type) {
            return new ConcurrentHashMap<>();
        }
    };
    private static final Class<?>[] NO_PARAMETERS = new Class<?>[0];
    private static final Object[] NO_ARGUMENTS = new Object[0];
    private static final Set<Object> WARNED = ConcurrentHashMap.newKeySet();

    private OptionalClientAccess() {}

    public static Class<?> type(String name) {
        return TYPES.computeIfAbsent(name, key -> {
            try {
                return Optional.of(Class.forName(key, false, OptionalClientAccess.class.getClassLoader()));
            } catch (ClassNotFoundException | LinkageError exception) {
                return Optional.empty();
            }
        }).orElse(null);
    }

    public static boolean instance(String name, Object value) {
        Class<?> type = type(name);
        return type != null && type.isInstance(value);
    }

    public static Object call(Object receiver, String name) {
        return call(receiver, name, NO_PARAMETERS, NO_ARGUMENTS);
    }

    public static Object call(Object receiver, String name, Class<?>[] parameters, Object... arguments) {
        if (receiver == null) return null;
        for (Class<?> parameter : parameters) if (parameter == null) return null;
        Class<?> owner = receiver instanceof Class<?> clazz ? clazz : receiver.getClass();
        var methods = METHODS.get(owner);
        MethodSet set = methods.get(name);
        if (set == null) set = methods.computeIfAbsent(name, ignored -> new MethodSet(owner, name));
        return set.binding(parameters).invoke(receiver instanceof Class<?> ? null : receiver, arguments);
    }

    public static Object field(Object receiver, String name) {
        if (receiver == null) return null;
        Class<?> owner = receiver instanceof Class<?> clazz ? clazz : receiver.getClass();
        var fields = FIELDS.get(owner);
        FieldBinding binding = fields.get(name);
        if (binding == null) binding = fields.computeIfAbsent(name, ignored -> bindField(owner, name));
        return binding.get(receiver instanceof Class<?> ? null : receiver);
    }

    private static FieldBinding bindField(Class<?> owner, String name) {
        Member key = new Member(owner, name, java.util.List.of());
        for (Class<?> candidate = owner; candidate != null; candidate = candidate.getSuperclass()) {
            try {
                Field result = candidate.getDeclaredField(name);
                if (!result.trySetAccessible()) return new FieldBinding(key, null);
                return new FieldBinding(key, result);
            } catch (NoSuchFieldException ignored) {
                // Mod extensions may subclass the entity that owns these client fields.
            } catch (LinkageError | RuntimeException exception) {
                warn(key, exception);
                return new FieldBinding(key, null);
            }
        }
        warn(key, new NoSuchFieldException(name));
        return new FieldBinding(key, null);
    }

    /** An exact signature bound once per implementation class; reads allocate no cache keys. */
    private static final class MethodSet {
        private final Class<?> owner;
        private final String name;
        private volatile MethodBinding[] bindings = new MethodBinding[0];
        private MethodSet(Class<?> owner, String name) { this.owner = owner; this.name = name; }
        private MethodBinding binding(Class<?>[] parameters) {
            for (MethodBinding binding : bindings) if (Arrays.equals(binding.parameters, parameters)) return binding;
            return resolve(parameters);
        }
        private synchronized MethodBinding resolve(Class<?>[] parameters) {
            for (MethodBinding binding : bindings) if (Arrays.equals(binding.parameters, parameters)) return binding;
            Class<?>[] signature = parameters.clone();
            Member key = new Member(owner, name, java.util.List.of(signature));
            Method method = null;
            try {
                method = owner.getMethod(name, signature);
                if (!method.trySetAccessible()) method = null;
            } catch (ReflectiveOperationException | LinkageError | SecurityException exception) {
                warn(key, exception);
            }
            MethodBinding binding = new MethodBinding(signature, key, method);
            MethodBinding[] next = Arrays.copyOf(bindings, bindings.length + 1);
            next[bindings.length] = binding;
            bindings = next;
            return binding;
        }
    }

    private static final class MethodBinding {
        private final Class<?>[] parameters;
        private final Member key;
        private volatile Method method;
        private MethodBinding(Class<?>[] parameters, Member key, Method method) {
            this.parameters = parameters; this.key = key; this.method = method;
        }
        private Object invoke(Object receiver, Object[] arguments) {
            Method bound = method;
            if (bound == null) return null;
            try {
                return bound.invoke(receiver, arguments);
            } catch (InvocationTargetException exception) {
                // A not-yet-ready mod can recover. Broken binary linkage cannot.
                if (exception.getCause() instanceof LinkageError) method = null;
                warn(key, exception.getCause());
            } catch (ReflectiveOperationException | LinkageError exception) {
                method = null;
                warn(key, exception);
            } catch (RuntimeException exception) {
                warn(key, exception);
            }
            return null;
        }
    }

    private static final class FieldBinding {
        private final Member key;
        private volatile Field field;
        private FieldBinding(Member key, Field field) { this.key = key; this.field = field; }
        private Object get(Object receiver) {
            Field bound = field;
            if (bound == null) return null;
            try {
                return bound.get(receiver);
            } catch (ReflectiveOperationException | LinkageError exception) {
                field = null;
                warn(key, exception);
            } catch (RuntimeException exception) {
                warn(key, exception);
            }
            return null;
        }
    }

    public static boolean bool(Object value) { return Boolean.TRUE.equals(value); }
    public static float number(Object value) { return value instanceof Number n ? n.floatValue() : 0; }
    public static long longNumber(Object value) { return value instanceof Number n ? n.longValue() : 0; }
    public static String text(Object value) { return value == null ? "" : value.toString(); }

    private static void warn(Object key, Throwable exception) {
        if (WARNED.add(key)) YesSteveModel.LOGGER.warn("Optional client compatibility API unavailable: {} ({})", key, exception.toString());
    }

    private record Member(Class<?> owner, String name, java.util.List<Class<?>> parameters) {}
}
