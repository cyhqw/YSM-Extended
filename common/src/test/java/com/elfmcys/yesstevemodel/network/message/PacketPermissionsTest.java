package com.elfmcys.yesstevemodel.network.message;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

class PacketPermissionsTest {
    private ServerPlayer sender;

    @BeforeEach
    void sender() {
        sender = mock(ServerPlayer.class);
        when(sender.getUUID()).thenReturn(UUID.randomUUID());
    }

    @Test
    void playerCanControlTheirOwnEntity() {
        assertTrue(PacketPermissions.canControl(sender, sender));
    }

    @Test
    void directOwnerCanControlAnEntityWithoutResolvingItsOwner() {
        Entity target = ownedEntity();
        EntityReference<LivingEntity> owner = EntityReference.of(sender.getUUID());
        when(((OwnableEntity) target).getOwnerReference()).thenReturn(owner);

        assertTrue(PacketPermissions.canControl(sender, target));
    }

    @Test
    void otherOwnersAndMissingOwnersCannotControlAnEntity() {
        Entity target = ownedEntity();
        when(((OwnableEntity) target).getOwnerReference()).thenReturn(EntityReference.of(UUID.randomUUID()));
        assertFalse(PacketPermissions.canControl(sender, target));

        when(((OwnableEntity) target).getOwnerReference()).thenReturn(null);
        assertFalse(PacketPermissions.canControl(sender, target));
    }

    @Test
    void unrelatedAndMissingEntitiesAreRejected() {
        assertFalse(PacketPermissions.canControl(sender, mock(Entity.class)));
        assertFalse(PacketPermissions.canControl(sender, null));
    }

    private static Entity ownedEntity() {
        return mock(Entity.class, withSettings().extraInterfaces(OwnableEntity.class));
    }
}
