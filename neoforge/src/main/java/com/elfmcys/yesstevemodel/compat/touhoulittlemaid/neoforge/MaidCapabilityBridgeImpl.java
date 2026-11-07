package com.elfmcys.yesstevemodel.compat.touhoulittlemaid.neoforge;

import com.elfmcys.yesstevemodel.capability.neoforge.ClientStateStore;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import com.elfmcys.yesstevemodel.compat.touhoulittlemaid.MaidClient;
import com.elfmcys.yesstevemodel.compat.touhoulittlemaid.MaidClientModel;
import java.util.Optional;

public final class MaidCapabilityBridgeImpl {
    private MaidCapabilityBridgeImpl() {}
    public static Optional<Object> get(Entity entity) {
        if (!(entity instanceof LivingEntity living) || !MaidClient.isMaid(entity)) return Optional.empty();
        return ClientStateStore.get(entity, MaidClientModel.class, () -> new MaidClientModel(living)).map(model -> (Object) model);
    }
}
