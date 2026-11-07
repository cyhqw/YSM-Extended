package com.elfmcys.yesstevemodel.client;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import org.jetbrains.annotations.Nullable;

/** The launch item visible to this client, retained for the projectile's lifetime. */
public final class ProjectileLaunchItem {
    private String itemId = "";

    public String itemId() {
        return this.itemId;
    }

    public void capture(AbstractArrow arrow, @Nullable Entity owner) {
        if (!this.itemId.isEmpty()) return;

        // Vanilla keeps this on arrows created with a weapon. A network-spawned client arrow
        // normally has no weapon stack: vanilla does not include it in the spawn packet.
        ItemStack weapon = arrow.getWeaponItem();
        if (weapon != null && !weapon.isEmpty()) {
            capture(weapon);
            return;
        }
        if (!(owner instanceof LivingEntity living)) return;

        ItemStack using = living.getUseItem();
        if (living.isUsingItem() && isRangedWeapon(using)) {
            capture(using);
            return;
        }

        ItemStack mainHand = living.getMainHandItem();
        ItemStack offHand = living.getOffhandItem();
        if (!isRangedWeapon(mainHand) && isRangedWeapon(offHand)) {
            capture(offHand);
            return;
        }
        // If both hands carry a weapon, the spawn packet cannot identify the firing hand.
        // Preserve the existing main-hand fallback instead of inventing a bow/crossbow guess.
        capture(mainHand);
    }

    private static boolean isRangedWeapon(ItemStack stack) {
        return stack != null && !stack.isEmpty() && stack.getItem() instanceof ProjectileWeaponItem;
    }

    private void capture(ItemStack stack) {
        this.itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }
}
