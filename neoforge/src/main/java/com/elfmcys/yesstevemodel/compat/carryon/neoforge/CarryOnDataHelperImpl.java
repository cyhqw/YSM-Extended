package com.elfmcys.yesstevemodel.compat.carryon.neoforge;

import com.elfmcys.yesstevemodel.compat.carryon.CarryOnDataHelper;
import com.elfmcys.yesstevemodel.compat.carryon.CarryOnIntegration;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

public final class CarryOnDataHelperImpl {

    private CarryOnDataHelperImpl() {
    }

    public static boolean isPlayerCarrying(LivingEntity livingEntity) {
        return CarryOnIntegration.isPlayerCarrying(livingEntity);
    }

    public static CarryOnDataHelper.CarryType getCarryType(Player player) {
        return CarryOnIntegration.getCarryType(player);
    }
}
