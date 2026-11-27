package com.elfmcys.yesstevemodel.compat.simpleplanes;

import com.elfmcys.yesstevemodel.client.entity.GeckoVehicleEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import org.joml.Vector3f;
import com.elfmcys.yesstevemodel.compat.CompatPolicy;

import java.util.Optional;

public final class SimplePlanesCompat {

    private SimplePlanesCompat() {
    }

    public static boolean isLoaded() {
        return CompatPolicy.SIMPLE_PLANES && SimplePlanesClient.isLoaded();
    }

    public static Optional<Vector3f> getSimplePlanesRotation(AnimationEvent<GeckoVehicleEntity> event) {
        return CompatPolicy.SIMPLE_PLANES ? SimplePlanesClient.rotation(event) : Optional.empty();
    }
}
