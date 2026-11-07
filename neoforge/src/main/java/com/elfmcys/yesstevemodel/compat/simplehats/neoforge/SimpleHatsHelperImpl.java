package com.elfmcys.yesstevemodel.compat.simplehats.neoforge;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.compat.simplehats.SimpleHatsIntegration;

public final class SimpleHatsHelperImpl {
    private SimpleHatsHelperImpl() {}

    public static boolean isLoaded() { return SimpleHatsIntegration.isLoaded(); }
    public static ItemStack getHatItem(LivingEntity entity) { return SimpleHatsIntegration.getHatItem(entity); }
}

