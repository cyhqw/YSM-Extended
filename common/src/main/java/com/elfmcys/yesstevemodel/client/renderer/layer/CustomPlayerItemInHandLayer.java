package com.elfmcys.yesstevemodel.client.renderer.layer;

import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.client.renderer.state.ItemLayerSnapshot;
import com.elfmcys.yesstevemodel.client.renderer.state.LayerSnapshot;
import com.elfmcys.yesstevemodel.client.renderer.state.YsmLivingRenderState;
import com.elfmcys.yesstevemodel.compat.motion.MotionCombatItemRenderer;
import com.elfmcys.yesstevemodel.geckolib3.core.processor.IBone;
import com.elfmcys.yesstevemodel.geckolib3.geo.GeoLayerRenderer;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.util.RenderUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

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
        extractHands(animatable, model, state, pose, output);
    }

    public void extractHands(LivingAnimatable<?> animatable, AnimatedGeoModel model,
                             PoseStack pose, List<LayerSnapshot> output) {
        extractHands(animatable, model, null, pose, output);
    }

    public void extractHands(LivingAnimatable<?> animatable, AnimatedGeoModel model,
                             @Nullable YsmLivingRenderState state, PoseStack pose, List<LayerSnapshot> output) {
        LivingEntity entity = animatable.getEntity();
        var conditions = animatable.getModelConfig();
        // Swing and transition poses can restore locator scale even while the model supplies the spear.
        ItemStack main = entity.getMainHandItem();
        if (!conditions.getHoldMainhand().usesCustomSpear(main)) {
            extractHand(model, entity, main, false, state, pose, output);
        }
        ItemStack off = entity.getOffhandItem();
        if (!conditions.getHoldOffhand().usesCustomSpear(off)) {
            extractHand(model, entity, off, true, state, pose, output);
        }
    }

    public void extractHand(AnimatedGeoModel model, LivingEntity entity, ItemStack stack, boolean left,
                            PoseStack pose, List<LayerSnapshot> output) {
        extractHand(model, entity, stack, left, null, pose, output);
    }

    private void extractHand(AnimatedGeoModel model, LivingEntity entity, ItemStack stack, boolean left,
                             @Nullable YsmLivingRenderState state, PoseStack pose, List<LayerSnapshot> output) {
        if (stack.isEmpty()) return;
        if (MotionCombatItemRenderer.extract(entity, model, pose, items, output, stack, left)) return;
        var main = left ? model.leftHandBones() : model.rightHandBones();
        var extra = left ? model.rightHandChain() : model.leftHandChains();
        int shared = sharedAncestors(main, extra);
        ItemStackRenderState item = null;
        pose.pushPose();
        try {
            for (int i = -1; i < extra.size(); i++) {
                List<IBone> chain = i < 0 ? main : extra.get(i);
                if (chain.isEmpty() || RenderUtils.isLocatorHidden(chain)) continue;
                if (item == null) {
                    item = resolveItem(entity, stack, left, state);
                    for (int j = 0; j < shared; j++) RenderUtils.prepMatrixForBone(pose, main.get(j));
                }
                pose.pushPose();
                try {
                    RenderUtils.applyLocator(pose, chain, shared);
                    pose.translate(0, -0.0625, -0.1);
                    pose.mulPose(Axis.XP.rotationDegrees(-90));
                    output.add(new ItemLayerSnapshot(pose.last().pose(), item));
                } finally {
                    pose.popPose();
                }
            }
        } finally {
            pose.popPose();
        }
    }

    private static int sharedAncestors(List<IBone> main, List<List<IBone>> extra) {
        if (extra.isEmpty() || main.isEmpty()) return 0;
        int common = main.size() - 1;
        for (var chain : extra) {
            int shared = 0;
            while (shared < common && shared < chain.size() - 1 && main.get(shared) == chain.get(shared)) shared++;
            common = shared;
        }
        return common;
    }

    private ItemStackRenderState resolveItem(LivingEntity entity, ItemStack stack, boolean left,
                                             @Nullable YsmLivingRenderState state) {
        // Vanilla resolves physical arms. YSM's right locator always carries the main hand.
        if (state != null && state.mainArm == HumanoidArm.RIGHT
                && ItemStack.matches(stack, left ? state.leftHandItemStack : state.rightHandItemStack)) {
            return left ? state.leftHandItemState : state.rightHandItemState;
        }
        var item = new ItemStackRenderState();
        var context = left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        items.updateForLiving(item, stack, context, entity);
        return item;
    }
}
