package com.elfmcys.yesstevemodel.gpu;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2fc;

import java.nio.ByteBuffer;
import java.util.List;

/** Immutable extraction marker, executed between native GUI render passes. */
public final class BlurRenderState implements GuiElementRenderState {
    static final int UNIFORM_BYTES = 7 * 16;
    private final List<BlurStack.Region> regions;
    private final float m00, m01, m10, m11, m20, m21;
    private final @Nullable ScreenRectangle clip;
    private final float opacity;
    private final ScreenRectangle bounds;

    BlurRenderState(List<BlurStack.Region> regions, Matrix3x2fc pose, @Nullable ScreenRectangle clip,
                    float opacity, int width, int height) {
        this.regions = List.copyOf(regions);
        this.m00 = pose.m00();
        this.m01 = pose.m01();
        this.m10 = pose.m10();
        this.m11 = pose.m11();
        this.m20 = pose.m20();
        this.m21 = pose.m21();
        this.clip = clip;
        this.opacity = opacity;
        this.bounds = new ScreenRectangle(0, 0, width, height);
    }

    List<BlurStack.Region> regions() {
        return regions;
    }

    @Nullable ScreenRectangle clip() {
        return clip;
    }

    void writeUniform(ByteBuffer buffer, BlurStack.Region region) {
        buffer.putFloat(m00).putFloat(m10).putFloat(m20).putFloat(0);
        buffer.putFloat(m01).putFloat(m11).putFloat(m21).putFloat(0);
        buffer.putFloat(region.x()).putFloat(region.y()).putFloat(region.w()).putFloat(region.h());
        int tint = region.tintRgba();
        buffer.putFloat(((tint >>> 16) & 255) / 255.0f).putFloat(((tint >>> 8) & 255) / 255.0f)
                .putFloat((tint & 255) / 255.0f).putFloat((tint >>> 24) / 255.0f * opacity);
        buffer.putFloat(region.isPie() ? 1 : 0).putFloat(region.cornerRadius())
                .putFloat(Math.max(1, region.blurRadius())).putFloat(6);
        buffer.putFloat(region.pieCenterX()).putFloat(region.pieCenterY())
                .putFloat(region.pieInner()).putFloat(region.pieOuter());
        buffer.putFloat(region.pieStart()).putFloat(region.pieEnd()).putFloat(1).putFloat(0);
    }

    @Override
    public void buildVertices(VertexConsumer consumer) {
        // A real dummy draw keeps blur-only frames in GuiRenderer.draw(); the mixin skips it.
        consumer.addVertex(0, 0, 0).setColor(0);
        consumer.addVertex(0, 1, 0).setColor(0);
        consumer.addVertex(1, 1, 0).setColor(0);
        consumer.addVertex(1, 0, 0).setColor(0);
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
        // Clipping belongs to the composite, never to the ordering marker itself.
        return null;
    }

    @Override
    public ScreenRectangle bounds() {
        return bounds;
    }
}
