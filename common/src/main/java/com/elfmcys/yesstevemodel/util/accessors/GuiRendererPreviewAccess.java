package com.elfmcys.yesstevemodel.util.accessors;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;

/** Lets each loader's PIP injection use the shared preview renderer and slot lifetime. */
@Environment(EnvType.CLIENT)
public interface GuiRendererPreviewAccess {
    boolean ysm$preparePreview(PictureInPictureRenderState state, int guiScale);
}
