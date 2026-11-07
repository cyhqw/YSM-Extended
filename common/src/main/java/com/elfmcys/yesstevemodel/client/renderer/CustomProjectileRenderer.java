package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.capability.ProjectileCapability;
import net.minecraft.world.entity.projectile.Projectile;

public final class CustomProjectileRenderer {
    private CustomProjectileRenderer() {}

    public static boolean shouldReplace(Projectile projectile) {
        return ProjectileCapability.get(projectile)
                .map(cap -> cap.isModelInitialized() && cap.isModelReady()).orElse(false);
    }
}
