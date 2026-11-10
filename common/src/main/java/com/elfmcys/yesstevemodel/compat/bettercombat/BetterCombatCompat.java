package com.elfmcys.yesstevemodel.compat.bettercombat;

import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;

public final class BetterCombatCompat {

    private BetterCombatCompat() {
    }

    public static boolean isLoaded() {
        return BetterCombatClientBridge.isLoaded();
    }

    public static void registerBindings(CtrlBinding binding) {
        BetterCombatClientBridge.registerBindings(binding);
    }
}
