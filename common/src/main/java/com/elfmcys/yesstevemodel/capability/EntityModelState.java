package com.elfmcys.yesstevemodel.capability;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/** Persistent logical-server state. Render capabilities remain in the client store. */
public final class EntityModelState {
    private final Map<Class<?>, Object> values = new HashMap<>();

    public static <T> Optional<T> find(Entity entity, Class<T> type) {
        if (!(entity instanceof EntityModelStateAccess access) || entity.level().isClientSide()) return Optional.empty();
        EntityModelState state = access.ysm$findModelState();
        return state == null ? Optional.empty() : Optional.ofNullable(type.cast(state.values.get(type)));
    }

    public static <T> Optional<T> get(Entity entity, Class<T> type, Supplier<T> factory) {
        if (entity == null || entity.level().isClientSide || !(entity instanceof EntityModelStateAccess access)) {
            return Optional.empty();
        }
        return Optional.of(type.cast(access.ysm$getModelState().values.computeIfAbsent(type, key -> factory.get())));
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if (values.get(ModelInfoCapability.class) instanceof ModelInfoCapability state) tag.put("model", state.serializeNBT());
        if (values.get(AuthModelsCapability.class) instanceof AuthModelsCapability state) tag.put("auth", state.serializeNBT());
        if (values.get(StarModelsCapability.class) instanceof StarModelsCapability state) tag.put("stars", state.serializeNBT());
        if (values.get(ProjectileModelCapability.class) instanceof ProjectileModelCapability state) tag.put("projectile", state.serializeNBT());
        if (values.get(VehicleModelCapability.class) instanceof VehicleModelCapability state) tag.put("vehicle", state.serializeNBT());
        return tag;
    }

    public void load(Entity entity, CompoundTag tag) {
        values.clear();
        if (entity instanceof Player) {
            if (tag.contains("model", Tag.TAG_COMPOUND)) get(entity, ModelInfoCapability.class, ModelInfoCapability::new).ifPresent(state -> state.deserializeNBT(tag.getCompound("model")));
            if (tag.contains("auth", Tag.TAG_LIST)) get(entity, AuthModelsCapability.class, AuthModelsCapability::new).ifPresent(state -> state.deserializeNBT(tag.getList("auth", Tag.TAG_STRING)));
            if (tag.contains("stars", Tag.TAG_LIST)) get(entity, StarModelsCapability.class, () -> new StarModelsCapability(false)).ifPresent(state -> state.deserializeNBT(tag.getList("stars", Tag.TAG_STRING)));
        }
        if (entity instanceof Projectile && tag.contains("projectile", Tag.TAG_COMPOUND)) get(entity, ProjectileModelCapability.class, ProjectileModelCapability::new).ifPresent(state -> state.deserializeNBT(tag.getCompound("projectile")));
        if (tag.contains("vehicle", Tag.TAG_COMPOUND)) get(entity, VehicleModelCapability.class, VehicleModelCapability::new).ifPresent(state -> state.deserializeNBT(tag.getCompound("vehicle")));
    }
}
