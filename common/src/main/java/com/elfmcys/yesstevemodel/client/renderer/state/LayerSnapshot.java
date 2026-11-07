package com.elfmcys.yesstevemodel.client.renderer.state;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;

/** Implementations own their extracted item/model state and locator transform. */
@FunctionalInterface
public interface LayerSnapshot {
    void submit(PoseStack worldPose, SubmitNodeCollector nodes, int light, int outlineColor);
}
