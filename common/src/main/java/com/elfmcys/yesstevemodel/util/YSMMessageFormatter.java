package com.elfmcys.yesstevemodel.util;

import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;
import com.elfmcys.yesstevemodel.api.PlatformAPI;

public class YSMMessageFormatter {

    private static final String PREFIX = "§6§l【§aYSM§6§l】§r";

    public static Component withPrefix(Component component) {
        return Component.literal(PREFIX).append(component);
    }

    public static boolean isCurrentClientPlayer(Entity entity) {
        return entity != null && !PlatformAPI.isServer() && entity.getUUID().equals(Minecraft.getInstance().getUser().getProfileId());
    }

    public static boolean hasPermission(@Nullable Entity entity, int level) {
        if (entity == null) {
            return false;
        }
        return level <= 0 || entity instanceof Player player && hasPermissionLevel(player.permissions(), level)
                || isCurrentClientPlayer(entity);
    }

    public static boolean hasCommandPermission(CommandSourceStack commandSourceStack, int level) {
        if (hasPermissionLevel(commandSourceStack.permissions(), level)) {
            return true;
        }
        return commandSourceStack.getEntity() != null && isCurrentClientPlayer(commandSourceStack.getEntity());
    }

    static boolean hasPermissionLevel(PermissionSet permissions, int level) {
        return switch (level) {
            case 1 -> permissions.hasPermission(Permissions.COMMANDS_MODERATOR);
            case 2 -> permissions.hasPermission(Permissions.COMMANDS_GAMEMASTER);
            case 3 -> permissions.hasPermission(Permissions.COMMANDS_ADMIN);
            case 4 -> permissions.hasPermission(Permissions.COMMANDS_OWNER);
            default -> level <= 0;
        };
    }

    public static void sendServerMessage(@Nullable CommandSourceStack commandSourceStack, Component component, boolean broadcastToOps) {
        if (commandSourceStack != null) {
            commandSourceStack.getServer().execute(() -> commandSourceStack.sendSuccess(() -> component, broadcastToOps));
        }
    }
}
