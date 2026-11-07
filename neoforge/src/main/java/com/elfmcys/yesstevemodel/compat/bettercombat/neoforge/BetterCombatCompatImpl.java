package com.elfmcys.yesstevemodel.compat.bettercombat.neoforge;

import com.elfmcys.yesstevemodel.compat.bettercombat.BetterCombatClientBridge;

import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;


public final class BetterCombatCompatImpl {

    private BetterCombatCompatImpl() {
    }


    public static boolean isLoaded() {
        return BetterCombatClientBridge.isLoaded();
    }


    public static void registerBindings(CtrlBinding binding) {
        BetterCombatClientBridge.registerBindings(binding);
    }
}

