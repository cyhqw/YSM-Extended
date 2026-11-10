package com.elfmcys.yesstevemodel.compat.playeranimator;

import net.minecraft.client.player.AbstractClientPlayer;
import com.elfmcys.yesstevemodel.compat.motion.OptionalMotionApi;

public final class PlayerAnimatorClientBridge {
    public static final String ACCESS = "dev.kosmx.playerAnim.minecraftApi.PlayerAnimationAccess";
    private static final Class<?>[] PLAYER_PARAMETER = {AbstractClientPlayer.class};
    private static final Class<?>[] TICK_PARAMETER = {float.class};
    private PlayerAnimatorClientBridge() { }
    public static boolean isLoaded() { return OptionalMotionApi.loaded("playeranimator", ACCESS); }
    public static boolean isPlayerAnimated(AbstractClientPlayer player) {
        if (player == null || !isLoaded()) return false;
        Object stack = OptionalMotionApi.callStatic(ACCESS, "getPlayerAnimLayer", PLAYER_PARAMETER, player);
        return "THIRD_PERSON_MODEL".equals(OptionalMotionApi.enumName(OptionalMotionApi.call(stack, "getFirstPersonMode", TICK_PARAMETER, 0.0f)));
    }
}
