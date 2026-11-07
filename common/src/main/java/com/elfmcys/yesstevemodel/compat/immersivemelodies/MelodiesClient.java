package com.elfmcys.yesstevemodel.compat.immersivemelodies;

import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import com.elfmcys.yesstevemodel.client.entity.LivingEntityFrameState;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import com.elfmcys.yesstevemodel.compat.immersivemelodies.ImmersiveMelodiesCompat.ImmersiveMelodiesData;
import java.util.function.ToDoubleFunction;
import static com.elfmcys.yesstevemodel.compat.reflect.OptionalClientAccess.*;

/** Immersive Melodies 0.8.0 client audio envelope; stopping must clear the last note. */
public final class MelodiesClient {
    private static final String ANIMATOR = "immersive_melodies.client.animation.EntityModelAnimator";
    private static final String MANAGER = "immersive_melodies.client.MelodyProgressManager";
    private MelodiesClient() {}
    public static boolean isLoaded() { return type(MANAGER) != null; }

    public static void update(LivingEntity entity, ImmersiveMelodiesData data) {
        reset(data);
        if (entity == null || !isLoaded() || call(type(ANIMATOR), "getInstrument", new Class<?>[]{LivingEntity.class}, entity) == null) return;
        Object progress = call(field(type(MANAGER), "INSTANCE"), "getProgress", new Class<?>[]{Entity.class}, entity);
        if (!bool(call(progress, "isPlaying"))) return;
        Minecraft minecraft = Minecraft.getInstance();
        float frame = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true) + entity.tickCount;
        // visualTick is also called by the mod renderer and is idempotent for the same animation time.
        call(progress, "visualTick", new Class<?>[]{float.class}, frame);
        data.pitch = number(call(progress, "getCurrentPitch"));
        data.volume = number(call(progress, "getCurrentVolume"));
        data.current = number(call(progress, "getCurrent"));
        data.delta = longNumber(call(progress, "delta"));
        data.time = longNumber(call(progress, "getTime"));
    }

    public static void reset(ImmersiveMelodiesData data) {
        data.pitch = data.volume = data.current = 0;
        data.delta = data.time = 0;
    }

    public static void register(CtrlBinding binding) {
        bind(binding, "im_pitch", data -> data.pitch);
        bind(binding, "im_volume", data -> data.volume);
        bind(binding, "im_current", data -> data.current);
        bind(binding, "im_delta", data -> data.delta);
        bind(binding, "im_time", data -> data.time);
    }

    private static void bind(CtrlBinding binding, String name, ToDoubleFunction<ImmersiveMelodiesData> value) {
        binding.livingEntityVar(name, context -> context.geoInstance().getPositionTracker() instanceof LivingEntityFrameState<?> tracker
                ? value.applyAsDouble(tracker.getImmersiveMelodiesData()) : 0);
    }
}
