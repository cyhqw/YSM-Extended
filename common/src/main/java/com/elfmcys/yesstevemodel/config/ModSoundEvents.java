package com.elfmcys.yesstevemodel.config;

import com.elfmcys.yesstevemodel.YesSteveModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import java.util.function.Supplier;

/** Local streamed audio does not add entries to a server-synchronized registry. */
public final class ModSoundEvents {
    private static final SoundEvent CUSTOM = SoundEvent.createFixedRangeEvent(
            ResourceLocation.fromNamespaceAndPath(YesSteveModel.MOD_ID, "custom"), 16.0f);
    public static final Supplier<SoundEvent> CUSTOM_SOUND = () -> CUSTOM;
    private ModSoundEvents() {}
}
