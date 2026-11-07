package com.elfmcys.yesstevemodel.client.renderer.state;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

public final class ItemLayerSnapshot implements LayerSnapshot {
    private final Matrix4f transform;
    private final ItemStackRenderState item;

    public ItemLayerSnapshot(Matrix4fc transform, ItemStackRenderState item) {
        this.transform = new Matrix4f(transform);
        this.item = item;
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector nodes, int light, int outlineColor) {
        pose.pushPose();
        try {
            pose.mulPose(transform);
            item.submit(pose, nodes, light, OverlayTexture.NO_OVERLAY, outlineColor);
        } finally {
            pose.popPose();
        }
    }
}
