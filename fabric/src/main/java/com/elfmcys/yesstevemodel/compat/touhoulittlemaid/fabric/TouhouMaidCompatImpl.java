package com.elfmcys.yesstevemodel.compat.touhoulittlemaid.fabric;

import com.elfmcys.yesstevemodel.network.message.FeedbackData;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;

/** Client state adapter. Network commands, remote model selection and feedback are deferred. */
public final class TouhouMaidCompatImpl {

    private TouhouMaidCompatImpl() {
    }

    public static boolean isLoaded() {
        return com.elfmcys.yesstevemodel.compat.touhoulittlemaid.MaidClient.isLoaded();
    }

    public static void init() {
    }

    public static boolean isMaidEntity(Entity entity) {
        return com.elfmcys.yesstevemodel.compat.touhoulittlemaid.MaidClient.isMaid(entity);
    }

    public static void handleProjectileOwner(Projectile projectile, Entity entity) {
    }

    public static void registerAnimationRoulette(Entity entity, String str, int i) {
    }

    public static void applyFeedback(Entity entity, FeedbackData message) {
    }

    @Environment(EnvType.CLIENT)
    public static void playMaidAnimation(Entity entity, String str) {
        com.elfmcys.yesstevemodel.compat.touhoulittlemaid.MaidRendering.model(entity).ifPresent(model -> model.playLocalAnimation(str));
    }
}

