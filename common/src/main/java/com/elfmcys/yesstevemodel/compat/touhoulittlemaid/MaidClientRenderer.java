package com.elfmcys.yesstevemodel.compat.touhoulittlemaid;

import com.elfmcys.yesstevemodel.client.renderer.layer.CustomPlayerArmorLayer;
import com.elfmcys.yesstevemodel.client.renderer.layer.CustomPlayerItemInHandLayer;
import com.elfmcys.yesstevemodel.client.renderer.state.LayerSnapshot;
import com.elfmcys.yesstevemodel.client.renderer.state.YsmLivingRenderState;
import com.elfmcys.yesstevemodel.geckolib3.geo.GeoReplacedEntityRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.boat.Boat;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import java.util.List;

import static com.elfmcys.yesstevemodel.compat.reflect.OptionalClientAccess.*;

/** Native extraction keeps the optional maid's live entity out of deferred submissions. */
public final class MaidClientRenderer extends GeoReplacedEntityRenderer<LivingEntity, MaidClientModel> {
    private final CustomPlayerItemInHandLayer heldItems;
    private final CustomPlayerArmorLayer headItems;

    public MaidClientRenderer(EntityRendererProvider.Context context) {
        super(context);
        heldItems = new CustomPlayerItemInHandLayer(context.getItemModelResolver());
        headItems = new CustomPlayerArmorLayer(context);
    }

    @Override
    protected @Nullable MaidClientModel getAnimatable(LivingEntity entity) {
        return MaidRendering.model(entity).map(model -> {
            model.tickModel();
            return model;
        }).orElse(null);
    }

    @Override
    protected void extractLayers(MaidClientModel animatable, YsmLivingRenderState state, PoseStack pose,
                                 float partialTick, List<LayerSnapshot> output) {
        var model = animatable.getCurrentModel();
        LivingEntity entity = animatable.getEntity();
        if (model == null) return;
        heldItems.extractHand(model, entity, entity.getMainHandItem(), false, pose, output);
        heldItems.extractHand(model, entity, entity.getOffhandItem(), true, pose, output);
        ItemStack head = entity.getItemBySlot(EquipmentSlot.HEAD);
        if (!HumanoidArmorLayer.shouldRender(head, EquipmentSlot.HEAD)) {
            headItems.extractHead(model, entity, head, pose, output);
        }
    }

    @Override
    public void preRenderCallback(LivingEntity entity, PoseStack pose, float partialTick) {
        if (bool(call(entity, "isMaidInSittingPose"))) pose.translate(0, -.5, 0);
        else if (entity.getVehicle() instanceof Player) pose.translate(-.05, .19, .24);
        else if (entity.getVehicle() instanceof Boat || entity.getVehicle() instanceof AbstractMinecart
                || instance("com.github.tartaricacid.touhoulittlemaid.entity.item.EntityBroom", entity.getVehicle())) {
            pose.translate(0, -.5, 0);
        }
    }
}
