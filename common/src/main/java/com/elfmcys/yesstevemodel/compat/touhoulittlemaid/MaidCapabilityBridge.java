package com.elfmcys.yesstevemodel.compat.touhoulittlemaid;

import dev.architectury.injectables.annotations.ExpectPlatform;
import net.minecraft.world.entity.Entity;

import java.util.Optional;

public final class MaidCapabilityBridge {

    private MaidCapabilityBridge() {
    }

    @ExpectPlatform
    public static Optional<MaidClientModel> get(Entity entity) {
        throw new AssertionError();
    }
}
