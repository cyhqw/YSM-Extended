package com.elfmcys.yesstevemodel.compat.elytraslot.neoforge;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.compat.elytraslot.ElytraSlotIntegration;

public final class ElytraSlotCompatImpl {
    private ElytraSlotCompatImpl() {}

    public static boolean isLoaded() { return ElytraSlotIntegration.isLoaded(); }
    public static ItemStack getElytraItem(LivingEntity entity) { return ElytraSlotIntegration.getElytraItem(entity); }
}

