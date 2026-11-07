package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.client.renderer.state.LayerSnapshot;
import com.elfmcys.yesstevemodel.client.renderer.state.YsmLivingRenderState;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;

public abstract class GeoLayerRenderer<T extends AnimatableEntity<?>> {
    public abstract void extract(T animatable, YsmLivingRenderState state, PoseStack localPose,
                                 float partialTick, List<LayerSnapshot> output);
}
