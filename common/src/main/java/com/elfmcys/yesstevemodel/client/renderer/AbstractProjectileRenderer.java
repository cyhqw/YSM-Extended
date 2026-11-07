package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.client.renderer.state.PreviewOptions;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.geo.GeoEntityRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.entity.projectile.Projectile;
import org.jetbrains.annotations.Nullable;

public abstract class AbstractProjectileRenderer<TEntity extends Projectile, T extends AnimatableEntity<TEntity>>
        extends GeoEntityRenderer<TEntity, T> {
    protected AbstractProjectileRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected void setupModelPose(TEntity entity, PoseStack pose, float partialTick, @Nullable PreviewOptions preview) {
        boolean overridesPose = preview != null && preview.overridesPose();
        float yaw = overridesPose ? preview.bodyYaw() : Mth.rotLerp(partialTick, entity.yRotO, entity.getYRot());
        float pitch = overridesPose ? preview.pitch() : Mth.lerp(partialTick, entity.xRotO, entity.getXRot());
        if (entity instanceof FishingHook) pitch = 0;
        pose.mulPose(Axis.YP.rotationDegrees(yaw - 90));
        pose.mulPose(Axis.ZP.rotationDegrees(pitch));
    }
}
