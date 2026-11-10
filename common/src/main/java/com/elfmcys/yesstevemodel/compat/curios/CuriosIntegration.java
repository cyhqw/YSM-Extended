package com.elfmcys.yesstevemodel.compat.curios;

import com.elfmcys.yesstevemodel.client.animation.molang.functions.ysm.curios.HasAnyCurios;
import com.elfmcys.yesstevemodel.client.animation.molang.functions.ysm.curios.HasAnyCuriosWithAllTags;
import com.elfmcys.yesstevemodel.client.animation.molang.functions.ysm.curios.HasAnyCuriosWithAnyTag;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.binding.ContextBinding;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import com.elfmcys.yesstevemodel.compat.equipment.VisibleEquipment;

import java.util.List;

/** Existing Curios MoLang names also cover the equivalent visible Accessories/Trinkets slots. */
public final class CuriosIntegration {
    private CuriosIntegration() {
    }

    public static boolean isLoaded() {
        return VisibleEquipment.isLoaded();
    }

    public static boolean hasItemInSlot(LivingEntity entity, String slot, ReferenceOpenHashSet<Item> items) {
        return !VisibleEquipment.find(entity, slot, stack -> items.isEmpty() || items.contains(stack.getItem())).isEmpty();
    }

    public static boolean hasTaggedItemInSlot(LivingEntity entity, String slot, List<TagKey<Item>> tags) {
        return !VisibleEquipment.find(entity, slot, stack -> tags.stream().anyMatch(stack::is)).isEmpty();
    }

    /** Historical Java method name: the public MoLang function means ALL tags, not no tags. */
    public static boolean hasNoTaggedItemInSlot(LivingEntity entity, String slot, List<TagKey<Item>> tags) {
        return !VisibleEquipment.find(entity, slot, stack -> tags.stream().allMatch(stack::is)).isEmpty();
    }

    public static void registerCuriosItems(ContextBinding binding) {
        binding.function("has_any_curios", new HasAnyCurios());
        binding.function("has_any_curios_with_all_tags", new HasAnyCuriosWithAllTags());
        binding.function("has_any_curios_with_any_tag", new HasAnyCuriosWithAnyTag());
        binding.livingEntityVar("dump_curios", context -> {
            if (context.isDebugMode()) {
                for (VisibleEquipment.Entry entry : VisibleEquipment.items(context.entity())) {
                    context.logWarning(entry.source() + ":" + entry.slot() + "#" + entry.index() + " "
                            + BuiltInRegistries.ITEM.getKey(entry.stack().getItem()));
                    entry.stack().getTags().forEach(tag -> context.logWarning("Tag " + tag.location()));
                }
            }
            return null;
        });
    }
}
