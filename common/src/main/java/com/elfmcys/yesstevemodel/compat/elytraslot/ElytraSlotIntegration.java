package com.elfmcys.yesstevemodel.compat.elytraslot;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.elfmcys.yesstevemodel.compat.equipment.EquipmentReflection;
import com.elfmcys.yesstevemodel.compat.equipment.VisibleEquipment;

/** Render selection deliberately uses visible slots instead of Elytra Slot's functional flight inventory. */
public final class ElytraSlotIntegration {
    private static final boolean PRESENT = EquipmentReflection.optionalClass("com.illusivesoulworks.elytraslot.platform.services.IElytraPlatform") != null;

    private ElytraSlotIntegration() {
    }

    public static boolean isLoaded() {
        return PRESENT && VisibleEquipment.isLoaded();
    }

    public static ItemStack getElytraItem(LivingEntity entity) {
        // Accessories can provide an elytra renderer itself; no Elytra Slot dependency is needed for that case.
        if (!PRESENT && !VisibleEquipment.isAccessoriesLoaded()) return ItemStack.EMPTY;
        return VisibleEquipment.find(entity, null, stack -> stack.is(Items.ELYTRA));
    }
}
