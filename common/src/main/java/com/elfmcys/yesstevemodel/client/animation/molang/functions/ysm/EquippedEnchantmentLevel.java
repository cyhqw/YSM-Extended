package com.elfmcys.yesstevemodel.client.animation.molang.functions.ysm;

import com.elfmcys.yesstevemodel.client.renderer.state.PreviewContext;

import com.elfmcys.yesstevemodel.geckolib3.core.molang.context.IContext;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.funciton.entity.LivingEntityFunction;
import com.elfmcys.yesstevemodel.geckolib3.util.MolangUtils;
import com.elfmcys.yesstevemodel.molang.runtime.ExecutionContext;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

public class EquippedEnchantmentLevel extends LivingEntityFunction {
    private static final ResourceLocation LEGACY_SWEEPING = ResourceLocation.withDefaultNamespace("sweeping");

    @Override
    public Object eval(ExecutionContext<IContext<LivingEntity>> context, ArgumentCollection arguments) {
        EquipmentSlot slotType = MolangUtils.parseSlotType(context, arguments, 0);
        if (slotType == null) {
            return null;
        }
        ItemStack stack = PreviewContext.itemBySlot(context.entity().entity(), slotType);
        if (stack.isEmpty()) {
            return 0;
        }
        var registry = context.entity().entity().registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        int enchantmentLevel = 0;
        for (int i = 1; i < arguments.size(); i++) {
            ResourceLocation id = arguments.getResourceLocation(context, i);
            if (id != null) {
                var enchantment = registry.getHolder(id);
                // Older models use the pre-1.21 ID. Respect an actual data-pack entry first,
                // and resolve against the current world instead of caching registry holders.
                if (enchantment.isEmpty() && LEGACY_SWEEPING.equals(id)) {
                    enchantment = registry.getHolder(Enchantments.SWEEPING_EDGE);
                }
                if (enchantment.isPresent()) {
                    enchantmentLevel += EnchantmentHelper.getItemEnchantmentLevel(enchantment.get(), stack);
                }
            }
        }
        return enchantmentLevel;
    }

    @Override
    public boolean validateArgumentSize(int size) {
        return size >= 2;
    }
}
