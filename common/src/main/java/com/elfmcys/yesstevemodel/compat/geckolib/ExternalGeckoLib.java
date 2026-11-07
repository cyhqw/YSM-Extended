package com.elfmcys.yesstevemodel.compat.geckolib;

import com.elfmcys.yesstevemodel.geckolib3.core.molang.binding.ContextBinding;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.context.IContext;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.funciton.entity.EntityFunction;
import com.elfmcys.yesstevemodel.molang.runtime.ExecutionContext;
import net.minecraft.world.entity.Entity;
import java.util.Map;
import static com.elfmcys.yesstevemodel.compat.reflect.OptionalClientAccess.*;

/** GeckoLib 4 entity animation observation. Does not trigger, stop, or advance another mod's controller. */
public final class ExternalGeckoLib {
    private static final String ANIMATABLE = "software.bernie.geckolib.animatable.GeoAnimatable";
    private ExternalGeckoLib() {}

    public static void register(ContextBinding binding) {
        binding.entityVar("geckolib_loaded", context -> type(ANIMATABLE) != null);
        binding.function("geckolib_animation", new ControllerQuery(Query.ANIMATION));
        binding.function("geckolib_state", new ControllerQuery(Query.STATE));
        binding.function("geckolib_triggered", new ControllerQuery(Query.TRIGGERED));
    }

    public static Object controller(Entity entity, String name) {
        if (entity == null || name == null || !instance(ANIMATABLE, entity)) return null;
        Object cache = call(entity, "getAnimatableInstanceCache");
        Object manager = call(cache, "getManagerForId", new Class<?>[]{long.class}, (long) entity.getId());
        Object controllers = call(manager, "getAnimationControllers");
        return controllers instanceof Map<?, ?> map ? map.get(name) : null;
    }

    static Object readController(Object controller, Query query) {
        if (query == Query.TRIGGERED) return bool(call(controller, "isPlayingTriggeredAnimation"));
        Object state = call(controller, "getAnimationState");
        if (!(state instanceof Enum<?> value)) return "";
        if (query == Query.STATE) return value.name().toLowerCase(java.util.Locale.ROOT);
        // GeckoLib can retain the last queued animation after STOPPED. It must not drive YSM then.
        if (value.name().equals("STOPPED")) return "";
        Object queued = call(controller, "getCurrentAnimation");
        return text(call(call(queued, "animation"), "name"));
    }

    enum Query { ANIMATION, STATE, TRIGGERED }

    private static final class ControllerQuery extends EntityFunction {
        private final Query query;
        private ControllerQuery(Query query) { this.query = query; }

        @Override
        public Object eval(ExecutionContext<IContext<Entity>> context, ArgumentCollection arguments) {
            Entity entity = context.entity().entity();
            String controller = arguments.getAsString(context, 0);
            String target = arguments.size() == 2 ? arguments.getAsString(context, 1) : "self";
            if ("vehicle".equals(target)) entity = entity.getVehicle();
            else if (!"self".equals(target)) return query == Query.TRIGGERED ? false : "";
            return readController(controller(entity, controller), query);
        }

        @Override
        public boolean validateArgumentSize(int size) { return size == 1 || size == 2; }
    }
}
