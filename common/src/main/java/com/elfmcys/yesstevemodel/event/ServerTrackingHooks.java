package com.elfmcys.yesstevemodel.event;

import com.elfmcys.yesstevemodel.capability.ProjectileModelCapability;
import com.elfmcys.yesstevemodel.capability.VehicleModelCapability;
import com.elfmcys.yesstevemodel.event.CapabilityEvent;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.network.message.S2CSyncProjectileModelPacket;
import com.elfmcys.yesstevemodel.network.message.S2CSyncVehicleModelPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;

public final class ServerTrackingHooks {

    private ServerTrackingHooks() {
    }

    public static void onStartTracking(Entity target, ServerPlayer viewer) {
        if (target instanceof ServerPlayer trackedPlayer) {
            CapabilityEvent.getModelInfoCap(trackedPlayer).ifPresent(cap -> {
                if (!NetworkHandler.isPlayerConnected(trackedPlayer) && !cap.isMandatory()) {
                    return;
                }
                cap.createSyncMessage(trackedPlayer, false)
                        .ifPresentOrElse(
                                message -> NetworkHandler.sendToClientPlayer(message, viewer),
                                cap::markDirty
                        );
            });
            return;
        }
        if (target instanceof Projectile projectile) {
            ProjectileModelCapability.find(projectile).ifPresent(cap -> {
                if (cap.isInitialized()) {
                    NetworkHandler.sendToClientPlayer(
                            new S2CSyncProjectileModelPacket(projectile.getId(), cap),
                            viewer
                    );
                }
            });
            return;
        }
        VehicleModelCapability.find(target).ifPresent(cap -> {
            if (cap.isInitialized()) {
                NetworkHandler.sendToClientPlayer(
                        new S2CSyncVehicleModelPacket(target.getId(), cap),
                        viewer
                );
            }
        });
    }
}
