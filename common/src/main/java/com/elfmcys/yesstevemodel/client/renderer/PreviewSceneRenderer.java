package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.client.renderer.state.PreviewSceneRenderState;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/** The native PIP target supplies backend-neutral color and reversed-Z depth. */
public final class PreviewSceneRenderer extends PictureInPictureRenderer<PreviewSceneRenderState> {
    @Override
    protected void renderToTexture(PreviewSceneRenderState state, PoseStack pose, SubmitNodeCollector nodes) {
        Minecraft client = Minecraft.getInstance();
        client.gameRenderer.lighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
        CameraRenderState camera = new CameraRenderState();
        camera.orientation = state.cameraRotation().conjugate().rotateY((float) Math.PI);
        pose.translate(state.offsetX(), state.offsetY(), 0);
        for (PreviewSceneRenderState.Entry entry : state.entries()) {
            pose.pushPose();
            try {
                pose.mulPose(entry.transform());
                entry.submit(client.getEntityRenderDispatcher(), camera, pose, nodes);
            } finally {
                pose.popPose();
            }
        }
    }

    @Override
    protected float getTranslateY(int height, int guiScale) {
        return height * 0.5f;
    }

    @Override
    public Class<PreviewSceneRenderState> getRenderStateClass() {
        return PreviewSceneRenderState.class;
    }

    @Override
    protected String getTextureLabel() {
        return "YSM model preview";
    }
}
