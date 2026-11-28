package com.elfmcys.yesstevemodel.capability.neoforge;

import com.elfmcys.yesstevemodel.capability.StarModelsCapability;
import com.elfmcys.yesstevemodel.capability.EntityModelState;
import com.elfmcys.yesstevemodel.client.ClientStarModels;
import net.minecraft.world.entity.player.Player;
import java.util.Optional;

public final class StarModelsCapabilityImpl {
    private StarModelsCapabilityImpl() {}
    public static Optional<StarModelsCapability> get(Player player) {
        if (player == null) return Optional.empty();
        if (!player.level().isClientSide()) return EntityModelState.get(player, StarModelsCapability.class, () -> new StarModelsCapability(false));
        return ClientStateStore.get(player, ClientStarModels.class, ClientStarModels::new).map(ClientStarModels::current);
    }
}
