package com.elfmcys.yesstevemodel.client.animation.condition;

import com.elfmcys.yesstevemodel.client.renderer.state.PreviewContext;

import com.elfmcys.yesstevemodel.compat.touhoulittlemaid.TouhouLittleMaidCompat;
import com.elfmcys.yesstevemodel.compat.slashblade.SlashBladeCompat;
import com.elfmcys.yesstevemodel.util.ItemTagsConstants;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.*;

import java.util.Locale;

public class InnerClassify {

    private static final String EMPTY = "";

    public static String doClassifyTest(String str, LivingEntity livingEntity, InteractionHand interactionHand) {
        String itemType = getItemType(PreviewContext.itemInHand(livingEntity, interactionHand));
        if (!itemType.equals("")) {
            return str + itemType;
        }
        return "";
    }

    public static String getUseAnimationName(ItemStack stack) {
        ItemUseAnimation animation = stack.getUseAnimation();
        // Vanilla SPEAR is a charge. YSM reserves :spear for trident throws.
        return animation == ItemUseAnimation.SPEAR ? "lance" : animation.name().toLowerCase(Locale.ROOT);
    }

    public static String getItemType(ItemStack itemStack) {
        Item item = itemStack.getItem();
        if (SlashBladeCompat.isSlashBladeItem(itemStack)) {
            return "slashblade";
        }
        if (ModelItemTags.matches(itemStack, ItemTagsConstants.SWORDS)) {
            return "sword";
        }
        if (TouhouLittleMaidCompat.isMaidItem(item)) {
            return "gohei";
        }
        if (ModelItemTags.matches(itemStack, ItemTagsConstants.AXES)) {
            return "axe";
        }
        if (ModelItemTags.matches(itemStack, ItemTagsConstants.PICKAXES)) {
            return "pickaxe";
        }
        if (ModelItemTags.matches(itemStack, ItemTagsConstants.SHOVELS)) {
            return "shovel";
        }
        if (ModelItemTags.matches(itemStack, ItemTagsConstants.HOES)) {
            return "hoe";
        }
        if (ModelItemTags.matches(itemStack, ItemTagsConstants.SHIELDS)) {
            return "shield";
        }
        if (ModelItemTags.matches(itemStack, ItemTagsConstants.CROSSBOWS)) {
            return "crossbow";
        }
        if (ModelItemTags.matches(itemStack, ItemTagsConstants.BOWS)) {
            return "bow";
        }
        if (ModelItemTags.matches(itemStack, ItemTagsConstants.FISHING_RODS)) {
            return "fishing_rod";
        }
        // New spears use lance animations; spear remains the legacy trident category.
        if (ModelItemTags.matches(itemStack, ItemTagsConstants.LANCES)) {
            return "lance";
        }
        if (ModelItemTags.matches(itemStack, ItemTagsConstants.TRIDENTS)) {
            return "spear";
        }
        if (ModelItemTags.matches(itemStack, ItemTagsConstants.THROWABLE_POTION)) {
            return "throwable_potion";
        }
        return "";
    }
}
