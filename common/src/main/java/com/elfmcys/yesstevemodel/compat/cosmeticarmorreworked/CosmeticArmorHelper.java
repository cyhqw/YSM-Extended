package com.elfmcys.yesstevemodel.compat.cosmeticarmorreworked;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewContext;
import com.elfmcys.yesstevemodel.compat.CompatPolicy;

public final class CosmeticArmorHelper {

    private CosmeticArmorHelper() {
    }

    public static ItemStack getArmorItem(LivingEntity entity, EquipmentSlot slot) {
        return CompatPolicy.COSMETIC_ARMOR_REWORKED
                ? CosmeticArmorIntegration.getArmorItem(entity, slot) : PreviewContext.itemBySlot(entity, slot);
    }

    public static ItemStack getElytraItem(LivingEntity livingEntity) {
        return CompatPolicy.COSMETIC_ARMOR_REWORKED
                ? CosmeticArmorIntegration.getElytraItem(livingEntity)
                : PreviewContext.itemBySlot(livingEntity, EquipmentSlot.CHEST);
    }
}
