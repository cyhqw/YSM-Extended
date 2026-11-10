package com.elfmcys.yesstevemodel.compat.gun.common;

import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.compat.gun.swarfare.SWarfareCompat;
import com.elfmcys.yesstevemodel.compat.gun.tacz.TacCompat;

import java.util.Objects;

/** Tracks weapon identity separately for each entity's hold and action predicates. */
public final class GunAnimationState {
    private Item gunItem;
    private ResourceLocation gunId;

    public void resetOnGunChange(ItemStack stack, AnimationEvent<? extends LivingAnimatable<?>> event) {
        ResourceLocation currentId = TacCompat.getGunTexture(stack);
        if (currentId == null) {
            currentId = SWarfareCompat.getGunTexture(stack);
        }
        Item currentItem = currentId == null ? null : stack.getItem();
        // TaCZ guns share an Item; ammo and other mutable components are not weapon identity.
        if (this.gunItem != currentItem || !Objects.equals(this.gunId, currentId)) {
            // A STOP/ending transition would still apply the old weapon's bones after its parts hide.
            // Cancel the clip and its request so a shared animation name also starts afresh.
            event.getController().clearAnimation();
            this.gunItem = currentItem;
            this.gunId = currentId;
        }
    }
}
