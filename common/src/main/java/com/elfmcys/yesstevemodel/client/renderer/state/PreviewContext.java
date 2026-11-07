package com.elfmcys.yesstevemodel.client.renderer.state;

import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/** Read-only overrides used while synchronously extracting one entity's preview. */
public final class PreviewContext {
    private static final ThreadLocal<Scope> CURRENT = new ThreadLocal<>();

    private PreviewContext() {
    }

    public static <T> T with(Entity entity, @Nullable PreviewOptions options, Supplier<T> action) {
        Scope previous = CURRENT.get();
        CURRENT.set(new Scope(entity, options, previous));
        try {
            return action.get();
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }

    public static Pose pose(Entity entity) {
        PreviewOptions options = options(entity);
        return options != null && options.overridesPose() ? options.pose() : entity.getPose();
    }

    public static boolean isSleeping(LivingEntity entity) {
        PreviewOptions options = options(entity);
        return options != null && options.overridesPose() ? options.pose() == Pose.SLEEPING : entity.isSleeping();
    }

    public static float bodyYaw(LivingEntity entity, float partialTick) {
        PreviewOptions options = options(entity);
        return options != null && options.overridesPose() ? options.bodyYaw()
                : Mth.lerp(partialTick, entity.yBodyRotO, entity.yBodyRot);
    }

    public static float headYaw(Entity entity, float partialTick) {
        PreviewOptions options = options(entity);
        if (options != null && options.overridesPose()) {
            return entity instanceof LivingEntity ? options.headYaw() : options.entityYaw();
        }
        return entity.getViewYRot(partialTick);
    }

    public static float pitch(Entity entity, float partialTick) {
        PreviewOptions options = options(entity);
        return options != null && options.overridesPose() ? options.pitch()
                : Mth.lerp(partialTick, entity.xRotO, entity.getXRot());
    }

    public static float viewPitch(Entity entity, float partialTick) {
        PreviewOptions options = options(entity);
        return options != null && options.overridesPose() ? options.pitch() : entity.getViewXRot(partialTick);
    }

    public static Direction direction(Entity entity) {
        PreviewOptions options = options(entity);
        return options != null && options.overridesPose() ? Direction.fromYRot(options.entityYaw()) : entity.getDirection();
    }

    public static float yawDelta(Entity entity) {
        PreviewOptions options = options(entity);
        return options != null && options.overridesPose() ? 0 : entity.getYRot() - entity.yRotO;
    }

    public static boolean hidesEquipment(Entity entity) {
        PreviewOptions options = options(entity);
        return options != null && options.hideEquipment();
    }

    public static ItemStack itemBySlot(LivingEntity entity, EquipmentSlot slot) {
        return hidesEquipment(entity) ? ItemStack.EMPTY : entity.getItemBySlot(slot);
    }

    public static ItemStack itemInHand(LivingEntity entity, InteractionHand hand) {
        return hidesEquipment(entity) ? ItemStack.EMPTY : entity.getItemInHand(hand);
    }

    @Nullable
    private static PreviewOptions options(Entity entity) {
        for (Scope scope = CURRENT.get(); scope != null; scope = scope.previous()) {
            if (scope.entity() == entity) return scope.options();
        }
        return null;
    }

    private record Scope(Entity entity, @Nullable PreviewOptions options, @Nullable Scope previous) {
    }
}
