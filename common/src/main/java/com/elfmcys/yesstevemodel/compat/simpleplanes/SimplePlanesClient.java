package com.elfmcys.yesstevemodel.compat.simpleplanes;

import com.elfmcys.yesstevemodel.client.entity.GeckoVehicleEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.util.MathUtil;
import com.mojang.math.Axis;
import net.minecraft.world.entity.Entity;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.Optional;
import static com.elfmcys.yesstevemodel.compat.reflect.OptionalClientAccess.*;

/** Simple Planes 1.21.1 / 5.3.9, read-only client orientation. */
public final class SimplePlanesClient {
    private static final String PLANE = "xyz.przemyk.simpleplanes.entities.PlaneEntity";
    private static final String MATH = "xyz.przemyk.simpleplanes.misc.MathUtil";
    private SimplePlanesClient() {}
    public static boolean isLoaded() { return type(PLANE) != null; }

    public static Optional<Vector3f> rotation(AnimationEvent<GeckoVehicleEntity> event) {
        Entity entity = event.getAnimatable().getEntity();
        if (!instance(PLANE, entity)) return Optional.empty();
        Object previous = call(entity, "getQ_Prev");
        Object current = call(entity, "getQ_Client");
        if (!(previous instanceof Quaternionf prev) || !(current instanceof Quaternionf next)) return Optional.empty();
        float frame = event.getFrameTime();
        Object result = call(type(MATH), "lerpQ", new Class<?>[]{float.class, Quaternionf.class, Quaternionf.class}, frame, new Quaternionf(prev), new Quaternionf(next));
        if (!(result instanceof Quaternionf orientation)) return Optional.empty();
        Quaternionf rotation = new Quaternionf(orientation).premul(Axis.YP.rotationDegrees(-entity.getViewYRot(frame)));
        float hit = number(call(entity, "getTimeSinceHit")) - frame;
        if (hit > 0) rotation.rotateZ((float) Math.sin(entity.tickCount + frame) * Math.clamp(hit / 10, -30, 30));
        Vector3f angles = new Vector3f();
        MathUtil.getEulerAnglesZYX(rotation, angles);
        angles.x = -angles.x;
        return Optional.of(angles);
    }
}
