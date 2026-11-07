package com.elfmcys.yesstevemodel.compat.cosmeticarmorreworked.neoforge;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.compat.cosmeticarmorreworked.CosmeticArmorIntegration;

public final class CosmeticArmorHelperImpl {
    private CosmeticArmorHelperImpl() {}

    public static ItemStack getArmorItem(LivingEntity entity, EquipmentSlot slot) { return CosmeticArmorIntegration.getArmorItem(entity, slot); }
    public static ItemStack getElytraItem(LivingEntity entity) { return CosmeticArmorIntegration.getElytraItem(entity); }
}

