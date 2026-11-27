package com.elfmcys.yesstevemodel.compat.playeranimator;

import net.minecraft.client.player.AbstractClientPlayer;
import com.elfmcys.yesstevemodel.compat.CompatPolicy;

public final class PlayerAnimatorCompat {

    private PlayerAnimatorCompat() {
    }

    public static boolean isLoaded() {
        return CompatPolicy.PLAYER_ANIMATOR && PlayerAnimatorClientBridge.isLoaded();
    }

    public static boolean isPlayerAnimated(AbstractClientPlayer abstractClientPlayer) {
        return CompatPolicy.PLAYER_ANIMATOR && PlayerAnimatorClientBridge.isPlayerAnimated(abstractClientPlayer);
    }
}
