package com.elfmcys.yesstevemodel.util.accessors;

import net.minecraft.world.InteractionHand;
import org.jetbrains.annotations.Nullable;

public interface LivingEntitySwingAccess {
    int ysm$getSwingTicks();

    @Nullable InteractionHand ysm$getLastSwingHand();
}
