package com.elfmcys.yesstevemodel.client.renderer.state;

import net.minecraft.client.renderer.entity.EntityRenderer;

/** Routes an extracted snapshot without consulting a live entity during submission. */
public interface YsmRenderState {
    EntityRenderer<?, ?> ysmRenderer();
}
