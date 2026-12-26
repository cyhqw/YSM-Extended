package com.elfmcys.yesstevemodel.client.renderer.layer;

import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.client.renderer.state.ItemLayerSnapshot;
import com.elfmcys.yesstevemodel.client.renderer.state.LayerSnapshot;
import com.elfmcys.yesstevemodel.client.renderer.state.YsmLivingRenderState;
import com.elfmcys.yesstevemodel.geckolib3.core.processor.IBone;
import com.elfmcys.yesstevemodel.geckolib3.geo.GeoLayerRenderer;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.util.RenderUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.compat.motion.MotionCombatItemRenderer;
import java.util.List;

public class CustomPlayerItemInHandLayer extends GeoLayerRenderer<CustomPlayerEntity> {
    private final ItemModelResolver items;

    public CustomPlayerItemInHandLayer(ItemModelResolver items) {
        this.items = items;
    }

    @Override
    public void extract(CustomPlayerEntity animatable, YsmLivingRenderState state, PoseStack pose,
                        float partialTick, List<LayerSnapshot> output) {
        AnimatedGeoModel model = animatable.getCurrentModel();
        if (model == null) return;
        extractHands(animatable, model, pose, output);
    }

    public void extractHands(LivingAnimatable<?> animatable, AnimatedGeoModel model,
                             PoseStack pose, List<LayerSnapshot> output) {
        LivingEntity entity = animatable.getEntity();
        // The default charge scales the hand locator back up. Skip all locators for the replaced item.
        if (!animatable.usesCustomSpearForCharge(InteractionHand.MAIN_HAND)) {
            extractHand(model, entity, entity.getMainHandItem(), false, pose, output);
        }
        if (!animatable.usesCustomSpearForCharge(InteractionHand.OFF_HAND)) {
            extractHand(model, entity, entity.getOffhandItem(), true, pose, output);
        }
    }

    public void extractHand(AnimatedGeoModel model, LivingEntity entity, ItemStack stack, boolean left,
                            PoseStack pose, List<LayerSnapshot> output) {
        if (stack.isEmpty()) return;
        if (MotionCombatItemRenderer.extract(entity, model, pose, items, output, stack, left)) return;
        ItemDisplayContext context = left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        extractLocator(left ? model.leftHandBones() : model.rightHandBones(), entity, stack, context, pose, output);
        for (var chain : left ? model.rightHandChain() : model.leftHandChains()) {
            extractLocator(chain, entity, stack, context, pose, output);
        }
    }

    private void extractLocator(List<IBone> chain, LivingEntity entity, ItemStack stack,
                                ItemDisplayContext context, PoseStack pose, List<LayerSnapshot> output) {
        pose.pushPose();
        try {
            if (!RenderUtils.prepMatrixForLocator(pose, chain)) {
                pose.translate(0, -0.0625, -0.1);
                pose.mulPose(Axis.XP.rotationDegrees(-90));
                ItemStackRenderState item = new ItemStackRenderState();
                items.updateForLiving(item, stack, context, entity);
                output.add(new ItemLayerSnapshot(pose.last().pose(), item));
            }
        } finally {
            pose.popPose();
        }
    }
}
