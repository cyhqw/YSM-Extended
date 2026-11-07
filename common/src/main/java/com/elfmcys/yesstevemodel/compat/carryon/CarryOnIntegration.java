package com.elfmcys.yesstevemodel.compat.carryon;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import com.elfmcys.yesstevemodel.client.animation.predicate.PlayerAnimationPredicate;
import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.client.entity.IPreviewAnimatable;
import com.elfmcys.yesstevemodel.client.entity.PlayerPreviewEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.controller.CompositeAnimationController;
import com.elfmcys.yesstevemodel.geckolib3.core.controller.IAnimationController;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.util.StringPool;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.function.BiFunction;

/** Optional Carry On API access shared by Fabric and NeoForge. */
public final class CarryOnIntegration {
    private static final Api API = findApi();
    private static boolean reportedQueryFailure;

    private CarryOnIntegration() {
    }

    public static boolean isLoaded() {
        return API != null;
    }

    public static Optional<BiFunction<String, CustomPlayerEntity, IAnimationController<CustomPlayerEntity>>> getControllerFactory() {
        if (!isLoaded()) {
            return Optional.empty();
        }
        return Optional.of((name, entity) -> new CompositeAnimationController<>(entity, name, 0.1f, new PlayerAnimationPredicate()));
    }

    /** Despite the historical name, this checks whether the entity is being carried by a player. */
    public static boolean isPlayerCarrying(LivingEntity entity) {
        if (API == null || entity == null || (entity instanceof Player player && PlayerPreviewEntity.isPreviewPlayer(player))) {
            return false;
        }
        return entity.getVehicle() instanceof Player carrier
                && carrier.isAlive()
                && getCarryType(carrier) == CarryOnDataHelper.CarryType.PLAYER;
    }

    public static CarryOnDataHelper.CarryType getCarryType(Player player) {
        if (API == null || player == null || PlayerPreviewEntity.isPreviewPlayer(player)) {
            return CarryOnDataHelper.CarryType.NONE;
        }
        try {
            // Only the API lookup is cached; Carry On replaces each player's data as it synchronizes.
            Object data = API.getCarryData().invoke(null, player);
            if (data == null) {
                return CarryOnDataHelper.CarryType.NONE;
            }
            if ((boolean) API.isCarrying().invoke(data, API.block())) {
                return CarryOnDataHelper.CarryType.BLOCK;
            }
            if ((boolean) API.isCarrying().invoke(data, API.entity())) {
                return CarryOnDataHelper.CarryType.ENTITY;
            }
            if ((boolean) API.isCarrying().invoke(data, API.player())) {
                return CarryOnDataHelper.CarryType.PLAYER;
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException exception) {
            if (!reportedQueryFailure) {
                reportedQueryFailure = true;
                YesSteveModel.LOGGER.warn("[YSM] Failed to query Carry On state", exception);
            }
        }
        return CarryOnDataHelper.CarryType.NONE;
    }

    public static void registerBindings(CtrlBinding binding) {
        binding.livingEntityVar("carryon_type", ctx -> {
            if (ctx.geoInstance() instanceof IPreviewAnimatable || !(ctx.entity() instanceof Player player)) {
                return StringPool.EMPTY;
            }
            return switch (getCarryType(player)) {
                case BLOCK -> "block";
                case ENTITY -> "entity";
                case PLAYER -> "player";
                case NONE -> StringPool.EMPTY;
            };
        });
        binding.livingEntityVar("carryon_is_princess", ctx -> !(ctx.geoInstance() instanceof IPreviewAnimatable)
                && isPlayerCarrying(ctx.entity()));
    }

    private static Api findApi() {
        Class<?> manager;
        try {
            manager = Class.forName("tschipp.carryon.common.carry.CarryOnDataManager");
        } catch (ClassNotFoundException ignored) {
            return null;
        } catch (LinkageError | RuntimeException exception) {
            YesSteveModel.LOGGER.warn("[YSM] Failed to initialize optional Carry On compatibility", exception);
            return null;
        }
        try {
            Class<?> data = Class.forName("tschipp.carryon.common.carry.CarryOnData");
            Class<?> carryType = Class.forName("tschipp.carryon.common.carry.CarryOnData$CarryType");
            return new Api(manager.getMethod("getCarryData", Player.class), data.getMethod("isCarrying", carryType),
                    carryType.getField("BLOCK").get(null), carryType.getField("ENTITY").get(null),
                    carryType.getField("PLAYER").get(null));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException exception) {
            YesSteveModel.LOGGER.warn("[YSM] Failed to initialize optional Carry On compatibility", exception);
            return null;
        }
    }

    private record Api(Method getCarryData, Method isCarrying, Object block, Object entity, Object player) {
    }
}
