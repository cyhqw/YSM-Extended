package com.elfmcys.yesstevemodel.client.renderer.layer;

import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.client.renderer.state.ItemLayerSnapshot;
import com.elfmcys.yesstevemodel.client.renderer.state.LayerSnapshot;
import com.elfmcys.yesstevemodel.client.renderer.state.YsmLivingRenderState;
import com.elfmcys.yesstevemodel.geckolib3.geo.GeoLayerRenderer;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.util.RenderUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.compat.cosmeticarmorreworked.CosmeticArmorHelper;
import com.elfmcys.yesstevemodel.compat.firstperson.FirstPersonHeadVisibility;
import com.elfmcys.yesstevemodel.compat.simplehats.SimpleHatsIntegration;
import com.elfmcys.yesstevemodel.compat.simplehats.SimpleHatsNativeRenderer;
import java.util.List;

public class CustomPlayerArmorLayer extends GeoLayerRenderer<CustomPlayerEntity> {
    private final ItemModelResolver items;

    public CustomPlayerArmorLayer(EntityRendererProvider.Context context) {
        items = context.getItemModelResolver();
    }

    @Override
    public void extract(CustomPlayerEntity animatable, YsmLivingRenderState state, PoseStack pose,
                        float partialTick, List<LayerSnapshot> output) {
        if (FirstPersonHeadVisibility.shouldHide(animatable)) return;
        var entity = animatable.getEntity();
        var model = animatable.getCurrentModel();
        if (model == null) return;
        ItemStack head = CosmeticArmorHelper.getArmorItem(entity, EquipmentSlot.HEAD);
        if (!HumanoidArmorLayer.shouldRender(head, EquipmentSlot.HEAD)) extractHead(model, entity, head, pose, output);
        ItemStack hat = SimpleHatsIntegration.getHatItem(entity);
        if (!hat.isEmpty() && !SimpleHatsNativeRenderer.extract(model, entity, hat, pose, items, output)) {
            // An unavailable native hat API preserves only the ordinary item model, not layer effects.
            extractHead(model, entity, hat, pose, output);
        }
    }

    public void extractHead(AnimatedGeoModel model, LivingEntity entity, ItemStack stack,
                            PoseStack pose, List<LayerSnapshot> output) {
        if (stack.isEmpty()) return;
        pose.pushPose();
        try {
            if (!RenderUtils.prepMatrixForLocator(pose, model.headBones())) {
                pose.scale(0.625f, 0.625f, 0.625f);
                pose.translate(0, 0.25, 0);
                ItemStackRenderState item = new ItemStackRenderState();
                items.updateForLiving(item, stack, ItemDisplayContext.HEAD, entity);
                output.add(new ItemLayerSnapshot(pose.last().pose(), item));
            }
        } finally {
            pose.popPose();
        }
    }
}
