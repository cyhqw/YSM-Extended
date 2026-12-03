package com.elfmcys.yesstevemodel.mixin.client;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;

public interface VanillaPlayerRendererAccess {
    AvatarRenderer<AbstractClientPlayer> ysm$getVanillaPlayerRenderer(AbstractClientPlayer player);
}
