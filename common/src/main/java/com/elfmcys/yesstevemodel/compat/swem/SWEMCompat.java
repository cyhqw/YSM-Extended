package com.elfmcys.yesstevemodel.compat.swem;

import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import com.elfmcys.yesstevemodel.compat.CompatPolicy;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.util.StringPool;
import net.minecraft.world.entity.LivingEntity;

/** Retains the unsupported-integration fallback shared by both loaders. */
public final class SWEMCompat {

    private SWEMCompat() {
    }

    public static boolean isLoaded() {
        return CompatPolicy.SWEM;
    }

    public static String getHorseGaitName(LivingEntity livingEntity) {
        return "";
    }

    public static void registerControllerFunctions(CtrlBinding ctrlBinding) {
        ctrlBinding.livingEntityVar("swem_is_ride", ctx -> false);
        ctrlBinding.livingEntityVar("swem_state", ctx -> StringPool.EMPTY);
    }
}
