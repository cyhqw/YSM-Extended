package com.elfmcys.yesstevemodel.compat.equipment;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HeadedModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.player.Player;

import java.util.List;
import java.util.Map;

/** The YSM locator already supplies the pose; external layers must not apply a second humanoid pose. */
public final class AttachmentModel extends EntityModel<Player> implements HeadedModel {
    private final ModelPart head = new ModelPart(List.of(), Map.of());

    @Override
    public ModelPart getHead() {
        return head;
    }

    @Override
    public void setupAnim(Player player, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
    }

    @Override
    public void renderToBuffer(PoseStack pose, VertexConsumer buffer, int light, int overlay, int color) {
    }
}
