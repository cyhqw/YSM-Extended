package com.elfmcys.yesstevemodel.client.renderer.layer;

import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;

import com.elfmcys.yesstevemodel.geckolib3.geo.GeoLayerRenderer;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.util.RenderUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.compat.cosmeticarmorreworked.CosmeticArmorHelper;
import com.elfmcys.yesstevemodel.compat.firstperson.FirstPersonHeadVisibility;
import com.elfmcys.yesstevemodel.compat.realcamera.RealCameraCompat;
import com.elfmcys.yesstevemodel.compat.simplehats.SimpleHatsIntegration;

public class CustomPlayerArmorLayer extends GeoLayerRenderer<CustomPlayerEntity> {

    private final ItemInHandRenderer itemRenderer;
    private final Object simpleHatsLayer = SimpleHatsIntegration.createLayer();

    public CustomPlayerArmorLayer(EntityRendererProvider.Context context) {
        this.itemRenderer = context.getItemInHandRenderer();
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource bufferSource, int packedLightIn, CustomPlayerEntity entityLivingBaseIn, float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks, float netHeadYaw, float headPitch) {
        if (!RealCameraCompat.isVertexCapture(bufferSource) && FirstPersonHeadVisibility.shouldHide(entityLivingBaseIn)) return;
        Player player = entityLivingBaseIn.getEntity();
        AnimatedGeoModel model = entityLivingBaseIn.getCurrentModel();
        if (model != null && !model.headBones().isEmpty() && !RenderUtils.isLocatorHidden(model.headBones())) {
            ItemStack itemBySlot = CosmeticArmorHelper.getArmorItem(player, EquipmentSlot.HEAD);
            if (!itemBySlot.isEmpty() && !isArmorItem(itemBySlot)) {
                renderArmorPiece(poseStack, bufferSource, packedLightIn, model, player, itemBySlot);
            }
            ItemStack hat = SimpleHatsIntegration.getHatItem(player);
            if (!hat.isEmpty()) {
                boolean rendered;
                poseStack.pushPose();
                try {
                    RenderUtils.prepMatrixForLocator(poseStack, model.headBones());
                    rendered = SimpleHatsIntegration.render(simpleHatsLayer, hat, poseStack, bufferSource, packedLightIn,
                            player, limbSwing, limbSwingAmount, partialTick, ageInTicks, netHeadYaw, headPitch);
                } finally {
                    poseStack.popPose();
                }
                if (!rendered) renderArmorPiece(poseStack, bufferSource, packedLightIn, model, player, hat);
            }
        }
    }

    private boolean isArmorItem(ItemStack stack) {
        Item item = stack.getItem();
        return (item instanceof ArmorItem) && ((ArmorItem) item).getEquipmentSlot() == EquipmentSlot.HEAD;
    }

    private void renderArmorPiece(PoseStack poseStack, MultiBufferSource bufferSource, int i, AnimatedGeoModel model, Player player, ItemStack stack) {
        poseStack.pushPose();
        RenderUtils.prepMatrixForLocator(poseStack, model.headBones());
        poseStack.scale(0.625f, 0.625f, 0.625f);
        poseStack.translate(0.0f, 0.25f, 0.0f);
        this.itemRenderer.renderItem(player, stack, ItemDisplayContext.HEAD, false, poseStack, bufferSource, i);
        poseStack.popPose();
    }
}
