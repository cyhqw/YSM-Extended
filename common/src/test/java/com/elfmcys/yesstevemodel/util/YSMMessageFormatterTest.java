package com.elfmcys.yesstevemodel.util;

import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.server.permissions.Permissions;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class YSMMessageFormatterTest {
    @Test
    void legacyCommandLevelsUseTheMatchingNamedPermission() {
        Permission[] levels = {
                Permissions.COMMANDS_MODERATOR,
                Permissions.COMMANDS_GAMEMASTER,
                Permissions.COMMANDS_ADMIN,
                Permissions.COMMANDS_OWNER
        };
        for (int index = 0; index < levels.length; index++) {
            Permission expected = levels[index];
            PermissionSet permissions = expected::equals;
            for (int level = 1; level <= levels.length; level++) {
                if (level == index + 1) {
                    assertTrue(YSMMessageFormatter.hasPermissionLevel(permissions, level));
                } else {
                    assertFalse(YSMMessageFormatter.hasPermissionLevel(permissions, level));
                }
            }
        }
    }

    @Test
    void unprivilegedChecksStayOpenButUnknownHighLevelsDoNotClampToOwner() {
        assertTrue(YSMMessageFormatter.hasPermissionLevel(PermissionSet.NO_PERMISSIONS, 0));
        assertTrue(YSMMessageFormatter.hasPermissionLevel(PermissionSet.NO_PERMISSIONS, -1));
        assertFalse(YSMMessageFormatter.hasPermissionLevel(PermissionSet.NO_PERMISSIONS, 2));
        assertFalse(YSMMessageFormatter.hasPermissionLevel(PermissionSet.ALL_PERMISSIONS, 5));
    }
}
