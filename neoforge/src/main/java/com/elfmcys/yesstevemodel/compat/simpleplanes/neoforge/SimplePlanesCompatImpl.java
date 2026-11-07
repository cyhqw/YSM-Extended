package com.elfmcys.yesstevemodel.compat.simpleplanes.neoforge;

import com.elfmcys.yesstevemodel.client.entity.GeckoVehicleEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import org.joml.Vector3f;

import java.util.Optional;

/** Optional, read-only client integration for Minecraft 1.21.1. */
public final class SimplePlanesCompatImpl {

    private SimplePlanesCompatImpl() {
    }

    public static boolean isLoaded() {
        return com.elfmcys.yesstevemodel.compat.simpleplanes.SimplePlanesClient.isLoaded();
    }

    public static Optional<Vector3f> getSimplePlanesRotation(AnimationEvent<GeckoVehicleEntity> event) {
        return com.elfmcys.yesstevemodel.compat.simpleplanes.SimplePlanesClient.rotation(event);
    }
}
