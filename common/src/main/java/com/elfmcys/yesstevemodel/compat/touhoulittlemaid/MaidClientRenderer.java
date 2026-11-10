package com.elfmcys.yesstevemodel.compat.touhoulittlemaid;

import com.elfmcys.yesstevemodel.client.renderer.layer.CustomPlayerItemInHandLayer;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.geo.GeoReplacedEntityRenderer;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.model.provider.data.EntityModelData;
import com.elfmcys.yesstevemodel.geckolib3.util.RenderUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.compat.motion.MotionCombatItemRenderer;

import static com.elfmcys.yesstevemodel.compat.reflect.OptionalClientAccess.*;

/** Java YSM renderer; never impersonates the external mod's shaded GeckoLib interfaces. */
public final class MaidClientRenderer extends GeoReplacedEntityRenderer<LivingEntity, MaidClientModel> {
    private final CustomPlayerItemInHandLayer heldItems;
    private final ItemInHandRenderer items;

    public MaidClientRenderer(EntityRendererProvider.Context context) {
        super(context);
        items = context.getItemInHandRenderer();
        heldItems = new CustomPlayerItemInHandLayer(items);
    }

    @Override
    public void render(LivingEntity entity, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        MaidRendering.model(entity).ifPresent(model -> renderEntity(model, yaw, partialTick, pose, buffers, light));
    }

    @Override
    public ResourceLocation getTextureLocation(LivingEntity entity) {
        return MaidRendering.model(entity).map(MaidClientModel::getTextureLocation).orElse(MissingTextureAtlasSprite.getLocation());
    }

    @Override
    public void render(MaidClientModel state, float partialTick, PoseStack pose, MultiBufferSource buffers,
                       int light, AnimationEvent<?> event, EntityModelData data) {
        super.render(state, partialTick, pose, buffers, light, event, data);
        AnimatedGeoModel model = state.getCurrentModel();
        LivingEntity entity = state.getEntity();
        if (model == null) return;
        renderHand(entity, model, entity.getMainHandItem(), false, partialTick, pose, buffers, light);
        renderHand(entity, model, entity.getOffhandItem(), true, partialTick, pose, buffers, light);
        ItemStack head = entity.getItemBySlot(EquipmentSlot.HEAD);
        if (!head.isEmpty() && !(head.getItem() instanceof ArmorItem) && !model.headBones().isEmpty()
                && !RenderUtils.isLocatorHidden(model.headBones())) {
            pose.pushPose();
            try {
                RenderUtils.prepMatrixForLocator(pose, model.headBones());
                pose.scale(0.625f, 0.625f, 0.625f);
                pose.translate(0, 0.25, 0);
                items.renderItem(entity, head, ItemDisplayContext.HEAD, false, pose, buffers, light);
            } finally {
                pose.popPose();
            }
        }
    }

    private void renderHand(LivingEntity entity, AnimatedGeoModel model, ItemStack stack, boolean left, float partialTick,
                            PoseStack pose, MultiBufferSource buffers, int light) {
        if (stack.isEmpty()) return;
        if (MotionCombatItemRenderer.render(entity, model, pose, buffers, light, stack, partialTick, left)) return;
        // renderItem skips a missing primary locator (prepMatrixForLocator returns true), but still renders extra hand chains.
        heldItems.renderItem(model, entity, stack, left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND,
                left ? HumanoidArm.LEFT : HumanoidArm.RIGHT, pose, buffers, light);
    }

    @Override
    public void setupRotations(LivingEntity entity, PoseStack pose, float age, float yaw, float partialTick, float scale) {
        super.setupRotations(entity, pose, age, yaw, partialTick, scale);
        if (bool(call(entity, "isMaidInSittingPose"))) pose.translate(0, -0.5, 0);
        else if (entity.getVehicle() instanceof Player) pose.translate(-0.05, 0.19, 0.24);
        else if (entity.getVehicle() instanceof Boat || entity.getVehicle() instanceof AbstractMinecart
                || instance("com.github.tartaricacid.touhoulittlemaid.entity.item.EntityBroom", entity.getVehicle())) pose.translate(0, -0.5, 0);
    }
}
