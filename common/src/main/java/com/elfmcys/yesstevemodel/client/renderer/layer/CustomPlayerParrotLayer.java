package com.elfmcys.yesstevemodel.client.renderer.layer;

import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.client.renderer.state.LayerSnapshot;
import com.elfmcys.yesstevemodel.client.renderer.state.YsmLivingRenderState;
import com.elfmcys.yesstevemodel.geckolib3.geo.GeoLayerRenderer;
import com.elfmcys.yesstevemodel.geckolib3.util.RenderUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.entity.ClientAvatarEntity;
import net.minecraft.client.model.animal.parrot.ParrotModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ParrotRenderer;
import net.minecraft.client.renderer.entity.state.ParrotRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;

import java.util.List;

public final class CustomPlayerParrotLayer extends GeoLayerRenderer<CustomPlayerEntity> {
    private final ParrotModel parrotModel;

    public CustomPlayerParrotLayer(EntityRendererProvider.Context context) {
        parrotModel = new ParrotModel(context.bakeLayer(ModelLayers.PARROT));
    }

    @Override
    public void extract(CustomPlayerEntity animatable, YsmLivingRenderState state, PoseStack pose,
                        float partialTick, List<LayerSnapshot> output) {
        if (!(animatable.getEntity() instanceof ClientAvatarEntity avatar)) return;
        var model = animatable.getCurrentModel();
        if (model == null) return;
        for (boolean left : new boolean[]{true, false}) {
            var variant = avatar.getParrotVariantOnShoulder(left);
            if (variant == null) continue;
            pose.pushPose();
            if (RenderUtils.prepMatrixForLocator(pose, left ? model.leftShoulderBones() : model.rightShoulderBones())) {
                pose.popPose();
                continue;
            }
            pose.translate(0, 1.5, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(180));
            Matrix4f transform = new Matrix4f(pose.last().pose());
            pose.popPose();
            ParrotRenderState parrot = new ParrotRenderState();
            parrot.pose = ParrotModel.Pose.ON_SHOULDER;
            parrot.ageInTicks = state.ageInTicks;
            parrot.walkAnimationPos = state.walkAnimationPos;
            parrot.walkAnimationSpeed = state.walkAnimationSpeed;
            parrot.yRot = state.yRot;
            parrot.xRot = state.xRot;
            var texture = ParrotRenderer.getVariantTexture(variant);
            output.add((worldPose, nodes, light, outline) -> {
                worldPose.pushPose();
                worldPose.mulPose(transform);
                nodes.submitModel(parrotModel, parrot, worldPose, texture,
                        light, OverlayTexture.NO_OVERLAY, outline, null);
                worldPose.popPose();
            });
        }
    }
}
