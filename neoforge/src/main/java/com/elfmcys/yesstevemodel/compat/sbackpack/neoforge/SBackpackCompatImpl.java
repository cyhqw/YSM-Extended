package com.elfmcys.yesstevemodel.compat.sbackpack.neoforge;

import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.apache.commons.lang3.tuple.Pair;
import java.util.Optional;
import com.elfmcys.yesstevemodel.compat.sbackpack.SBackpackIntegration;

public final class SBackpackCompatImpl {
    private SBackpackCompatImpl() {}

    public static boolean isLoaded() { return SBackpackIntegration.isLoaded(); }
    public static void setupRenderLayers() { SBackpackIntegration.setupRenderLayers(); }
    public static Optional<Pair<String, String>> getInCompatibleInfo() { return SBackpackIntegration.getInCompatibleInfo(); }
    public static void registerControllerFunctions(CtrlBinding binding) { SBackpackIntegration.registerControllerFunctions(binding); }
    public static ItemStack getBackpackItem(LivingEntity entity) { return SBackpackIntegration.getBackpackItem(entity); }
}

