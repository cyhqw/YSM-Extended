package com.elfmcys.yesstevemodel.compat.curios.neoforge;

import com.elfmcys.yesstevemodel.geckolib3.core.molang.binding.ContextBinding;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import java.util.List;
import com.elfmcys.yesstevemodel.compat.curios.CuriosIntegration;

public final class CuriosCompatImpl {
    private CuriosCompatImpl() {}

    public static boolean isLoaded() { return CuriosIntegration.isLoaded(); }
    public static boolean hasItemInSlot(LivingEntity entity, String slot, ReferenceOpenHashSet<Item> items) { return CuriosIntegration.hasItemInSlot(entity, slot, items); }
    public static boolean hasTaggedItemInSlot(LivingEntity entity, String slot, List<TagKey<Item>> tags) { return CuriosIntegration.hasTaggedItemInSlot(entity, slot, tags); }
    public static boolean hasNoTaggedItemInSlot(LivingEntity entity, String slot, List<TagKey<Item>> tags) { return CuriosIntegration.hasNoTaggedItemInSlot(entity, slot, tags); }
    public static void registerCuriosItems(ContextBinding binding) { CuriosIntegration.registerCuriosItems(binding); }
}

