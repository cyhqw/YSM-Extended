package com.elfmcys.yesstevemodel.network.message;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;

final class PacketPermissions {
    private PacketPermissions() {}

    static boolean canControl(ServerPlayer sender, Entity target) {
        if (target == sender) {
            return true;
        }
        if (target instanceof OwnableEntity owned) {
            var owner = owned.getOwnerReference();
            return owner != null && owner.matches(sender);
        }
        return false;
    }
}
