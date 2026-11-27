package com.elfmcys.yesstevemodel.compat.equipment;

import com.elfmcys.yesstevemodel.YesSteveModel;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Narrow adapter for optional equipment APIs. Never makes them required dependencies. */
public final class EquipmentReflection {
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    private EquipmentReflection() {
    }

    public static Class<?> optionalClass(String name) {
        try {
            return Class.forName(name, false, EquipmentReflection.class.getClassLoader());
        } catch (ClassNotFoundException ignored) {
            return null;
        } catch (LinkageError | RuntimeException error) {
            report(name, error);
            return null;
        }
    }

    public static void report(String integration, Throwable error) {
        if (REPORTED.add(integration)) {
            YesSteveModel.LOGGER.warn("[YSM] Optional equipment integration unavailable: {}", integration, error);
        }
    }

    public static void reportItemFallback(String integration) {
        if (REPORTED.add(integration + " native item fallback")) {
            YesSteveModel.LOGGER.warn("[YSM] {} uses native item models on 26.2; legacy layer effects are not supported", integration);
        }
    }
}
