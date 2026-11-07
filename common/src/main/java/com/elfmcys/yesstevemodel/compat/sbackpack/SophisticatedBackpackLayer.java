package com.elfmcys.yesstevemodel.compat.sbackpack;

import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.client.renderer.RendererManager;
import com.elfmcys.yesstevemodel.client.renderer.state.ItemLayerSnapshot;
import com.elfmcys.yesstevemodel.client.renderer.state.LayerSnapshot;
import com.elfmcys.yesstevemodel.client.renderer.state.YsmLivingRenderState;
import com.elfmcys.yesstevemodel.geckolib3.geo.GeoLayerRenderer;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.util.RenderUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.compat.equipment.EquipmentReflection;

import java.util.List;

public final class SophisticatedBackpackLayer extends GeoLayerRenderer<CustomPlayerEntity> {
    private final ItemModelResolver items;
    private final ItemDisplayContext wornContext;

    public SophisticatedBackpackLayer() {
        this(RendererManager.getContext().getItemModelResolver(), findWornContext());
    }

    SophisticatedBackpackLayer(ItemModelResolver items, ItemDisplayContext wornContext) {
        this.items = items;
        this.wornContext = wornContext;
    }

    @Override
    public void extract(CustomPlayerEntity animatable, YsmLivingRenderState state, PoseStack pose,
                        float partialTick, List<LayerSnapshot> output) {
        AnimatedGeoModel animated = animatable.getCurrentModel();
        if (animated == null || animated.backpackBones().isEmpty() || RenderUtils.isLocatorHidden(animated.backpackBones())) return;
        ItemStack stack = SBackpackIntegration.getBackpackItem(animatable.getEntity());
        if (stack.isEmpty()) return;
        pose.pushPose();
        try {
            RenderUtils.prepMatrixForLocator(pose, animated.backpackBones());
            pose.mulPose(Axis.XP.rotationDegrees(180));
            pose.mulPose(Axis.YP.rotationDegrees(180));
            pose.translate(0, -.1, 0);
            ItemStackRenderState item = new ItemStackRenderState();
            if (wornContext != null) {
                // The native WORN model extracts dye, tank/fluid, battery and displayed-item state.
                applyWornTransform(pose, animatable.getEntity());
                items.updateForTopItem(item, stack, wornContext, animatable.getEntity().level(), null, 0);
            } else {
                items.updateForLiving(item, stack, ItemDisplayContext.FIXED, animatable.getEntity());
            }
            output.add(new ItemLayerSnapshot(pose.last().pose(), item));
        } finally {
            pose.popPose();
        }
    }

    private static ItemDisplayContext findWornContext() {
        try {
            // Verified against SophisticatedBackpacks 26.2, commit 23165b1eda9e.
            return (ItemDisplayContext) Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.client.render.BackpackBlockModel")
                    .getField("WORN").get(null);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            EquipmentReflection.report("Sophisticated Backpacks WORN item model", error);
            EquipmentReflection.reportItemFallback("Sophisticated Backpacks");
            return null;
        }
    }

    static void applyWornTransform(PoseStack pose, LivingEntity entity) {
        boolean witherSkeleton = entity.getType() == EntityTypes.WITHER_SKELETON;
        boolean player = entity.getType() == EntityTypes.PLAYER;
        if (witherSkeleton) pose.scale(1.2f, 1.2f, 1.2f);
        // YSM's old attachment model had no humanoid body transform and passed wearsArmor=false.
        pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.mulPose(Axis.ZP.rotationDegrees(180));
        float y = witherSkeleton ? 0 : -.25f;
        float z = -.3f;
        if (entity.isBaby() && !player) {
            y = .15f;
            z += .145f;
        }
        pose.translate(0, y, z);
        if (entity.isBaby() && !player) pose.scale(.5f, .5f, .5f);
    }
}
