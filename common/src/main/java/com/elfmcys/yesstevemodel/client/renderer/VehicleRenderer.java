package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.capability.VehicleCapability;
import com.elfmcys.yesstevemodel.client.entity.GeckoVehicleEntity;
import com.elfmcys.yesstevemodel.geckolib3.geo.GeoEntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.Entity;

public final class VehicleRenderer extends GeoEntityRenderer<Entity, GeckoVehicleEntity> {
    public VehicleRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected GeckoVehicleEntity getAnimatable(Entity entity) {
        return VehicleCapability.find(entity).map(cap -> {
            cap.tickModel();
            return cap;
        }).orElse(null);
    }
}
