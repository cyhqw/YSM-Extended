package com.elfmcys.yesstevemodel.compat.immersiveaircraft;

import com.elfmcys.yesstevemodel.client.entity.GeckoVehicleEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.util.MathUtil;
import com.mojang.math.Axis;
import net.minecraft.world.entity.Entity;
import org.joml.Vector3f;
import java.util.Optional;
import static com.elfmcys.yesstevemodel.compat.reflect.OptionalClientAccess.*;

/** Immersive Aircraft 1.5.2, both loaders expose the same mod-owned method names. */
public final class AircraftClient {
    private static final String AIRCRAFT = "immersive_aircraft.entity.AircraftEntity";
    private AircraftClient() {}
    public static boolean isLoaded() { return type(AIRCRAFT) != null; }

    public static Optional<Vector3f> rotation(AnimationEvent<GeckoVehicleEntity> event) {
        Entity entity = event.getAnimatable().getEntity();
        if (!instance(AIRCRAFT, entity)) return Optional.empty();
        Object wind = entity.onGround() ? new Vector3f() : call(entity, "getWindEffect");
        Object roll = call(entity, "getRoll", new Class<?>[]{float.class}, event.getFrameTime());
        if (!(wind instanceof Vector3f vector) || !(roll instanceof Number angle)) return Optional.empty();
        Vector3f result = new Vector3f();
        MathUtil.getEulerAnglesZYX(Axis.XP.rotationDegrees(vector.z)
                .rotateZ(MathUtil.degreesToRadians(vector.x))
                .rotateX(-MathUtil.degreesToRadians(entity.getViewXRot(event.getFrameTime())))
                .rotateZ(-MathUtil.degreesToRadians(angle.floatValue())), result);
        return Optional.of(result);
    }
}
