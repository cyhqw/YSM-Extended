package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.capability.ProjectileCapability;
import com.elfmcys.yesstevemodel.client.entity.GeckoProjectileEntity;
import com.elfmcys.yesstevemodel.client.renderer.state.LayerSnapshot;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import java.util.List;

public final class ProjectileRenderer extends AbstractProjectileRenderer<Projectile, GeckoProjectileEntity> {
    public ProjectileRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected GeckoProjectileEntity getAnimatable(Projectile entity) {
        return ProjectileCapability.find(entity).map(cap -> {
            cap.tickModel();
            return cap;
        }).orElse(null);
    }

    @Override
    protected void extractLayers(Projectile entity, float partialTick, List<LayerSnapshot> output) {
        if (entity instanceof FishingHook hook) {
            LayerSnapshot line = CustomFishingHookRenderer.extractLine(hook, partialTick);
            if (line != null) output.add(line);
        }
    }
}
