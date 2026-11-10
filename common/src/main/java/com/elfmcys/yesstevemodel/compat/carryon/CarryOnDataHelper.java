package com.elfmcys.yesstevemodel.compat.carryon;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

public final class CarryOnDataHelper {

    public enum CarryType {
        ENTITY,
        BLOCK,
        PLAYER,
        NONE
    }

    private CarryOnDataHelper() {
    }

    public static boolean isPlayerCarrying(LivingEntity livingEntity) {
        return CarryOnIntegration.isPlayerCarrying(livingEntity);
    }

    public static CarryType getCarryType(Player player) {
        return CarryOnIntegration.getCarryType(player);
    }
}
