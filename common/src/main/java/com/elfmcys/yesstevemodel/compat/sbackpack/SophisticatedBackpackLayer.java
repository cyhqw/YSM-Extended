package com.elfmcys.yesstevemodel.compat.sbackpack;

import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.geckolib3.geo.GeoLayerRenderer;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.util.RenderUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.compat.equipment.AttachmentModel;

public final class SophisticatedBackpackLayer extends GeoLayerRenderer<CustomPlayerEntity> {
    private final AttachmentModel model = new AttachmentModel();

    @Override
    public void render(PoseStack pose, MultiBufferSource buffers, int light, CustomPlayerEntity entity,
                       float swing, float amount, float partialTick, float age, float yaw, float pitch) {
        AnimatedGeoModel animated = entity.getCurrentModel();
        if (animated == null || animated.backpackBones().isEmpty() || RenderUtils.isLocatorHidden(animated.backpackBones())) return;
        ItemStack stack = SBackpackIntegration.getBackpackItem(entity.getEntity());
        if (stack.isEmpty()) return;
        pose.pushPose();
        try {
            RenderUtils.prepMatrixForLocator(pose, animated.backpackBones());
            pose.mulPose(Axis.XP.rotationDegrees(180));
            pose.mulPose(Axis.YP.rotationDegrees(180));
            pose.translate(0, -0.1, 0);
            SBackpackIntegration.render(model, entity.getEntity(), pose, buffers, light, stack);
        } finally {
            pose.popPose();
        }
    }
}
