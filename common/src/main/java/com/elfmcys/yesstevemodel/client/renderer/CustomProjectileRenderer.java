package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.capability.ProjectileCapability;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;

public final class CustomProjectileRenderer {
    private CustomProjectileRenderer() {}

    public static boolean shouldReplace(Projectile projectile) {
        var state = projectile.getOwner() instanceof Player
                ? ProjectileCapability.get(projectile) : ProjectileCapability.find(projectile);
        return state.map(cap -> cap.isModelInitialized() && cap.isModelReady()).orElse(false);
    }
}
