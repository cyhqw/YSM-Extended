package com.elfmcys.yesstevemodel.compat.playeranimator.neoforge;

import com.elfmcys.yesstevemodel.compat.playeranimator.PlayerAnimatorClientBridge;


import net.minecraft.client.player.AbstractClientPlayer;

public final class PlayerAnimatorCompatImpl {

    private PlayerAnimatorCompatImpl() {
    }


    public static boolean isLoaded() {
        return PlayerAnimatorClientBridge.isLoaded();
    }


    public static boolean isPlayerAnimated(AbstractClientPlayer abstractClientPlayer) {
        return PlayerAnimatorClientBridge.isPlayerAnimated(abstractClientPlayer);
    }
}

