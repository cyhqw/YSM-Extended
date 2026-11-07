package com.elfmcys.yesstevemodel.capability.neoforge;

import com.elfmcys.yesstevemodel.capability.AuthModelsCapability;
import com.elfmcys.yesstevemodel.capability.EntityModelState;
import net.minecraft.world.entity.player.Player;
import java.util.Optional;

public final class AuthModelsCapabilityImpl {
    private AuthModelsCapabilityImpl() {}
    public static Optional<AuthModelsCapability> get(Player player) {
        if (player == null) return Optional.empty();
        if (!player.level().isClientSide()) return EntityModelState.get(player, AuthModelsCapability.class, AuthModelsCapability::new);
        return ClientStateStore.get(player, AuthModelsCapability.class, AuthModelsCapability::new);
    }
}
