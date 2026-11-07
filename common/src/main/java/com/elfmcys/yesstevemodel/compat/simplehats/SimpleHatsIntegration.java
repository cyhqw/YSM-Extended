package com.elfmcys.yesstevemodel.compat.simplehats;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.compat.equipment.EquipmentReflection;
import com.elfmcys.yesstevemodel.compat.equipment.VisibleEquipment;

public final class SimpleHatsIntegration {
    private static final Class<?> HAT = EquipmentReflection.optionalClass("fonnymunkey.simplehats.common.item.HatItem");

    private SimpleHatsIntegration() {}

    public static boolean isLoaded() {
        return HAT != null && VisibleEquipment.isLoaded();
    }

    public static ItemStack getHatItem(LivingEntity entity) {
        if (!isLoaded()) return ItemStack.EMPTY;
        return VisibleEquipment.find(entity, null, item -> HAT.isInstance(item.getItem()));
    }
}
