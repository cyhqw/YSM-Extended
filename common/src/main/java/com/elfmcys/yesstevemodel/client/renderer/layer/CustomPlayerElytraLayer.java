package com.elfmcys.yesstevemodel.client.renderer.layer;

import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.client.renderer.state.LayerSnapshot;
import com.elfmcys.yesstevemodel.client.renderer.state.YsmLivingRenderState;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.util.StringPool;
import com.elfmcys.yesstevemodel.geckolib3.geo.GeoLayerRenderer;
import com.elfmcys.yesstevemodel.geckolib3.util.RenderUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.entity.ClientAvatarEntity;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.object.equipment.ElytraModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import org.joml.Matrix4f;
import com.elfmcys.yesstevemodel.compat.cosmeticarmorreworked.CosmeticArmorHelper;

import java.util.List;

public final class CustomPlayerElytraLayer extends GeoLayerRenderer<CustomPlayerEntity> {
    private final ElytraModel adult;
    private final ElytraModel baby;
    private final EquipmentLayerRenderer equipment;

    public CustomPlayerElytraLayer(EntityRendererProvider.Context context) {
        adult = new ElytraModel(context.bakeLayer(ModelLayers.ELYTRA));
        baby = new ElytraModel(context.bakeLayer(ModelLayers.ELYTRA_BABY));
        equipment = context.getEquipmentRenderer();
    }

    @Override
    public void extract(CustomPlayerEntity animatable, YsmLivingRenderState state, PoseStack pose,
                        float partialTick, List<LayerSnapshot> output) {
        var model = animatable.getCurrentModel();
        if (model == null || !model.bones().containsKey(StringPool.getName("Elytra"))) return;
        ItemStack stack = CosmeticArmorHelper.getElytraItem(animatable.getEntity()).copy();
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        if (equippable == null || equippable.assetId().isEmpty()) return;
        Identifier texture = null;
        if (animatable.getEntity() instanceof ClientAvatarEntity avatar) {
            var skin = avatar.getSkin();
            if (skin.elytra() != null) texture = skin.elytra().texturePath();
            else if (skin.cape() != null && animatable.getEntity().isModelPartShown(PlayerModelPart.CAPE)) {
                texture = skin.cape().texturePath();
            }
        }
        pose.pushPose();
        if (RenderUtils.prepMatrixForLocator(pose, model.elytraBones())) {
            pose.popPose();
            return;
        }
        pose.translate(0, 1.5, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(180));
        pose.scale(2, 2, 2);
        Matrix4f transform = new Matrix4f(pose.last().pose());
        pose.popPose();
        HumanoidRenderState wings = new HumanoidRenderState();
        wings.isBaby = state.isBaby;
        wings.isCrouching = state.isCrouching;
        wings.elytraRotX = state.elytraRotX;
        wings.elytraRotY = state.elytraRotY;
        wings.elytraRotZ = state.elytraRotZ;
        ElytraModel wingModel = state.isBaby ? baby : adult;
        Identifier wingTexture = texture;
        var asset = equippable.assetId().orElseThrow();
        output.add((worldPose, nodes, light, outline) -> {
            worldPose.pushPose();
            worldPose.mulPose(transform);
            equipment.renderLayers(EquipmentClientInfo.LayerType.WINGS, asset, wingModel, wings,
                    stack, worldPose, nodes, light, wingTexture, outline, 0);
            worldPose.popPose();
        });
    }
}
