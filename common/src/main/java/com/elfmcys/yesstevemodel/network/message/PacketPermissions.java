package com.elfmcys.yesstevemodel.network.message;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;

final class PacketPermissions {
    private PacketPermissions() {}

    static boolean canControl(ServerPlayer sender, Entity target) {
        return target == sender || target instanceof OwnableEntity owned
                && sender.getUUID().equals(owned.getOwnerUUID());
    }
}
