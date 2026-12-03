package com.elfmcys.yesstevemodel.gpu;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

import java.util.List;

final class PieRenderState implements GuiElementRenderState {
    private final Matrix3x2f pose;
    private final List<PieMesh.Vertex> vertices;
    private final @Nullable ScreenRectangle scissorArea;
    private final @Nullable ScreenRectangle bounds;

    PieRenderState(Matrix3x2fc pose, @Nullable ScreenRectangle scissorArea,
                   float centerX, float centerY, float innerRadius, float outerRadius,
                   float startAngle, float endAngle, int color, float feather) {
        this.pose = new Matrix3x2f(pose);
        this.scissorArea = scissorArea;
        this.vertices = PieMesh.build(centerX, centerY, innerRadius, outerRadius,
                startAngle, endAngle, color, feather);
        if (vertices.isEmpty()) {
            this.bounds = null;
        } else {
            int left = (int) Math.floor(centerX - outerRadius);
            int top = (int) Math.floor(centerY - outerRadius);
            int right = (int) Math.ceil(centerX + outerRadius);
            int bottom = (int) Math.ceil(centerY + outerRadius);
            var rectangle = new ScreenRectangle(left, top, right - left, bottom - top)
                    .transformMaxBounds(this.pose);
            this.bounds = scissorArea == null ? rectangle : scissorArea.intersection(rectangle);
        }
    }

    @Override
    public void buildVertices(VertexConsumer consumer) {
        for (var vertex : vertices) {
            consumer.addVertexWith2DPose(pose, vertex.x(), vertex.y()).setColor(vertex.color());
        }
    }

    @Override
    public RenderPipeline pipeline() {
        return RenderPipelines.GUI;
    }

    @Override
    public TextureSetup textureSetup() {
        return TextureSetup.noTexture();
    }

    @Override
    public @Nullable ScreenRectangle scissorArea() {
        return scissorArea;
    }

    @Override
    public @Nullable ScreenRectangle bounds() {
        return bounds;
    }
}
