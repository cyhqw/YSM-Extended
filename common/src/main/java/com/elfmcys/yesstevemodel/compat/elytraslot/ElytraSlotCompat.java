package com.elfmcys.yesstevemodel.compat.elytraslot;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.compat.CompatPolicy;

public final class ElytraSlotCompat {

    private ElytraSlotCompat() {
    }

    public static boolean isLoaded() {
        return CompatPolicy.ELYTRA_SLOT && ElytraSlotIntegration.isLoaded();
    }

    public static ItemStack getElytraItem(LivingEntity livingEntity) {
        return CompatPolicy.ELYTRA_SLOT ? ElytraSlotIntegration.getElytraItem(livingEntity) : ItemStack.EMPTY;
    }
}
