package com.elfmcys.yesstevemodel.capability.neoforge;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import java.util.Optional;

public final class PlayerCapabilityImpl {
    private PlayerCapabilityImpl() {}
    public static Optional<PlayerCapability> get(Player player) {
        if (player == null || !player.level().isClientSide()) return Optional.empty();
        if (!(player instanceof net.minecraft.client.player.AbstractClientPlayer)) return Optional.empty();
        return ClientStateStore.get(player, PlayerCapability.class, () -> new PlayerCapability(player));
    }
    public static Optional<PlayerCapability> get(Entity entity) { return entity instanceof Player player ? get(player) : Optional.empty(); }
}
