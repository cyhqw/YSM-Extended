package com.elfmcys.yesstevemodel.compat.immersivemelodies.neoforge;

import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import net.minecraft.world.entity.LivingEntity;
import com.elfmcys.yesstevemodel.compat.immersivemelodies.ImmersiveMelodiesCompat;

/** Optional, read-only client integration for Minecraft 1.21.1. */
public final class ImmersiveMelodiesCompatImpl {

    private ImmersiveMelodiesCompatImpl() {
    }

    public static boolean isLoaded() {
        return com.elfmcys.yesstevemodel.compat.immersivemelodies.MelodiesClient.isLoaded();
    }

    public static void updateMelodyProgress(LivingEntity livingEntity, ImmersiveMelodiesCompat.ImmersiveMelodiesData imData) {
        com.elfmcys.yesstevemodel.compat.immersivemelodies.MelodiesClient.update(livingEntity, imData);
    }

    public static void registerBindings(CtrlBinding binding) {
        com.elfmcys.yesstevemodel.compat.immersivemelodies.MelodiesClient.register(binding);
    }
}
