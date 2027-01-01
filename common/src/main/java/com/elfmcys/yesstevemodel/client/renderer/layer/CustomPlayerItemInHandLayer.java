package com.elfmcys.yesstevemodel.client.renderer.layer;

import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.compat.motion.MotionCombatItemRenderer;
import com.elfmcys.yesstevemodel.geckolib3.core.processor.IBone;
import com.elfmcys.yesstevemodel.geckolib3.geo.GeoLayerRenderer;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.util.RenderUtils;
import com.elfmcys.yesstevemodel.util.accessors.BufferSourceAccessor;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public class CustomPlayerItemInHandLayer extends GeoLayerRenderer<CustomPlayerEntity> {

    private final ItemInHandRenderer itemRenderer;

    public CustomPlayerItemInHandLayer(ItemInHandRenderer itemInHandRenderer) {
        this.itemRenderer = itemInHandRenderer;
    }

    @Override
    public void render(PoseStack poses, MultiBufferSource buffers, int light, CustomPlayerEntity animatable,
                       float limbSwing, float limbSwingAmount, float partialTick, float age, float yaw, float pitch) {
        AnimatedGeoModel model = animatable.getCurrentModel();
        if (model != null) renderHands(poses, buffers, light, animatable, model, partialTick);
    }

    public void renderHands(PoseStack poses, MultiBufferSource buffers, int light, LivingAnimatable<?> animatable,
                            AnimatedGeoModel model, float partialTick) {
        renderHand(poses, buffers, light, animatable, model, partialTick, InteractionHand.MAIN_HAND);
        renderHand(poses, buffers, light, animatable, model, partialTick, InteractionHand.OFF_HAND);
    }

    private void renderHand(PoseStack poses, MultiBufferSource buffers, int light, LivingAnimatable<?> animatable,
                            AnimatedGeoModel model, float partialTick, InteractionHand hand) {
        LivingEntity entity = animatable.getEntity();
        ItemStack stack = entity.getItemInHand(hand);
        // A custom charge animation owns every locator for the replaced spear.
        if (stack.isEmpty() || animatable.usesCustomSpearForCharge(hand)) return;
        boolean left = hand == InteractionHand.OFF_HAND;
        poses.pushPose();
        try {
            if (!MotionCombatItemRenderer.render(entity, model, poses, buffers, light, stack, partialTick, left)) {
                boolean hasLocator = left ? !model.leftHandBones().isEmpty() || !model.rightHandChain().isEmpty()
                        : !model.rightHandBones().isEmpty() || !model.leftHandChains().isEmpty();
                if (!hasLocator) return;
                ItemDisplayContext context = left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
                renderItem(model, entity, stack, context, left ? HumanoidArm.LEFT : HumanoidArm.RIGHT, poses, buffers, light);
            }
            if (animatable.isRenderLayersFirst() && buffers instanceof BufferSourceAccessor accessor) accessor.initialize();
        } finally {
            poses.popPose();
        }
    }

    public void renderItem(AnimatedGeoModel model, LivingEntity entity, ItemStack stack, ItemDisplayContext context,
                           HumanoidArm arm, PoseStack poses, MultiBufferSource buffers, int light) {
        if (stack.isEmpty()) return;
        boolean left = arm == HumanoidArm.LEFT;
        var extra = left ? model.rightHandChain() : model.leftHandChains();
        poses.pushPose();
        try {
            if (extra.isEmpty()) {
                if (!applyItemBoneTransform(arm, poses, model)) {
                    applyItemOffset(poses);
                    itemRenderer.renderItem(entity, stack, context, left, poses, buffers, light);
                }
                return;
            }
            var main = left ? model.leftHandBones() : model.rightHandBones();
            int shared = sharedAncestors(main, extra);
            var renderer = Minecraft.getInstance().getItemRenderer();
            BakedModel item = null;
            for (int i = -1; i < extra.size(); i++) {
                var chain = i < 0 ? main : extra.get(i);
                if (chain.isEmpty() || RenderUtils.isLocatorHidden(chain)) continue;
                if (item == null) {
                    // Match ItemInHandRenderer's override seed and resolve it once per hand.
                    item = renderer.getModel(stack, entity.level(), entity, entity.getId() + context.ordinal());
                    for (int j = 0; j < shared; j++) RenderUtils.prepMatrixForBone(poses, main.get(j));
                }
                poses.pushPose();
                try {
                    RenderUtils.applyLocator(poses, chain, shared);
                    applyItemOffset(poses);
                    renderer.render(stack, context, left, poses, buffers, light, OverlayTexture.NO_OVERLAY, item);
                } finally {
                    poses.popPose();
                }
            }
        } finally {
            poses.popPose();
        }
    }

    private static int sharedAncestors(List<IBone> main, List<List<IBone>> extra) {
        if (main.isEmpty()) return 0;
        int common = main.size() - 1;
        for (var chain : extra) {
            int shared = 0;
            while (shared < common && shared < chain.size() - 1 && main.get(shared) == chain.get(shared)) shared++;
            common = shared;
        }
        return common;
    }

    private static void applyItemOffset(PoseStack poses) {
        poses.translate(0.0d, -0.0625d, -0.1d);
        poses.mulPose(Axis.XP.rotationDegrees(-90.0f));
    }

    public boolean applyItemBoneTransform(HumanoidArm humanoidArm, PoseStack poseStack, AnimatedGeoModel model) {
        if (humanoidArm == HumanoidArm.LEFT) {
            return RenderUtils.prepMatrixForLocator(poseStack, model.leftHandBones());
        }
        return RenderUtils.prepMatrixForLocator(poseStack, model.rightHandBones());
    }
}
