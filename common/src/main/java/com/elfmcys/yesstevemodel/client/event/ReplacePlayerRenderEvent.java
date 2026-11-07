package com.elfmcys.yesstevemodel.client.event;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.util.CameraUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import com.elfmcys.yesstevemodel.compat.firstperson.FirstPersonCompat;
import com.elfmcys.yesstevemodel.compat.playeranimator.PlayerAnimatorCompat;
import com.elfmcys.yesstevemodel.compat.realcamera.RealCameraCompat;

public final class ReplacePlayerRenderEvent {
    private ReplacePlayerRenderEvent() {}

    public static boolean shouldReplace(Player entity) {
        LocalPlayer localPlayer = Minecraft.getInstance().player;
        if (entity == localPlayer && GeneralConfig.DISABLE_SELF_MODEL.get()) return false;
        if (entity != localPlayer && GeneralConfig.DISABLE_OTHER_MODEL.get() || entity.isSpectator()) return false;
        return PlayerCapability.get(entity).map(cap -> cap.isModelActive()
                && (!CameraUtil.isFirstPerson(cap)
                || FirstPersonCompat.isFirstPersonActive()
                || RealCameraCompat.isActive()
                || GeneralConfig.DISABLE_EXTERNAL_FP_ANIM.get()
                || !PlayerAnimatorCompat.isPlayerAnimated(localPlayer))).orElse(false);
    }
}
