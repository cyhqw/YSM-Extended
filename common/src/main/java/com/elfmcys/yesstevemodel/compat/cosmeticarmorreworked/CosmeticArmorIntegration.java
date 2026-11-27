package com.elfmcys.yesstevemodel.compat.cosmeticarmorreworked;

import com.elfmcys.yesstevemodel.client.renderer.state.PreviewContext;
import com.elfmcys.yesstevemodel.compat.CompatPolicy;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.elfmcys.yesstevemodel.compat.elytraslot.ElytraSlotIntegration;
import com.elfmcys.yesstevemodel.compat.equipment.EquipmentReflection;
import com.elfmcys.yesstevemodel.compat.equipment.VisibleEquipment;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;

/** Uses CAR's explicitly client-only inventory, without mutating or synchronizing it. */
public final class CosmeticArmorIntegration {
    private CosmeticArmorIntegration() {
    }

    public static ItemStack getArmorItem(LivingEntity entity, EquipmentSlot slot) {
        return cosmetic(entity, slot).orElseGet(() -> PreviewContext.itemBySlot(entity, slot));
    }

    public static ItemStack getElytraItem(LivingEntity entity) {
        Optional<ItemStack> cosmetic = cosmetic(entity, EquipmentSlot.CHEST);
        // A cosmetic chest replacement (including the hide toggle) also replaces the vanilla chest elytra.
        if (cosmetic.isPresent() && cosmetic.get().is(Items.ELYTRA)) return cosmetic.get();
        ItemStack accessoryElytra = ElytraSlotIntegration.getElytraItem(entity);
        if (!accessoryElytra.isEmpty()) return accessoryElytra;
        ItemStack chest = cosmetic.orElseGet(() -> PreviewContext.itemBySlot(entity, EquipmentSlot.CHEST));
        return chest.is(Items.ELYTRA) ? chest : ItemStack.EMPTY;
    }

    private static Optional<ItemStack> cosmetic(LivingEntity entity, EquipmentSlot slot) {
        // BODY is an armor slot in 1.21, but CAR has only the four humanoid armor slots.
        Api api = CompatPolicy.COSMETIC_ARMOR_REWORKED ? Api.find() : null;
        if (api == null || !(entity instanceof Player player) || !VisibleEquipment.canRead(entity)
                || !slot.isArmor() || slot == EquipmentSlot.BODY) return Optional.empty();
        try {
            Object inventory = api.inventory.invoke(null, player.getUUID());
            if ((boolean) api.skin.invoke(inventory, slot.getIndex())) return Optional.of(ItemStack.EMPTY);
            ItemStack stack = (ItemStack) api.item.invoke(inventory, slot.getIndex());
            return stack.isEmpty() ? Optional.empty() : Optional.of(stack);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            EquipmentReflection.report("Cosmetic Armor client inventory", error);
            return Optional.empty();
        }
    }

    public static boolean isHidden(LivingEntity entity, String mod, String slot) {
        if (!CompatPolicy.COSMETIC_ARMOR_REWORKED) return false;
        Api api = Api.find();
        if (api == null || !(entity instanceof Player player) || !VisibleEquipment.canRead(entity)) return false;
        try {
            return (boolean) api.hidden.invoke(api.inventory.invoke(null, player.getUUID()), mod, slot);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            EquipmentReflection.report("Cosmetic Armor accessory visibility", error);
            return false;
        }
    }

    private record Api(Method inventory, Method skin, Method item, Method hidden) {
        static Api find() {
            Class<?> api = EquipmentReflection.optionalClass("lain.mods.cos.api.CosArmorAPI");
            if (api == null) return null;
            try {
                Class<?> stacks = Class.forName("lain.mods.cos.api.inventory.CAStacksBase");
                return new Api(api.getMethod("getCAStacksClient", UUID.class), stacks.getMethod("isSkinArmor", int.class),
                        stacks.getMethod("getStackInSlot", int.class), stacks.getMethod("isHidden", String.class, String.class));
            } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                EquipmentReflection.report("Cosmetic Armor 1.21.1 API", error);
                return null;
            }
        }
    }
}
