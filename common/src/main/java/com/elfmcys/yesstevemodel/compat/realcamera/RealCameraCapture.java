package com.elfmcys.yesstevemodel.compat.realcamera;

import net.minecraft.world.entity.Entity;

import java.util.function.Supplier;

/** Marks only Real Camera's extraction, before its native collector receives the frozen mesh. */
public final class RealCameraCapture {
    private static final ThreadLocal<Entity> ENTITY = new ThreadLocal<>();

    private RealCameraCapture() {}

    public static boolean isCapturing() {
        return ENTITY.get() != null;
    }

    public static boolean isCapturing(Entity entity) {
        return entity != null && ENTITY.get() == entity;
    }

    public static <T> T extract(Entity entity, Supplier<T> extraction) {
        Entity previous = ENTITY.get();
        ENTITY.set(entity);
        try {
            return extraction.get();
        } finally {
            if (previous == null) ENTITY.remove();
            else ENTITY.set(previous);
        }
    }
}
