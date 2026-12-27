package com.elfmcys.yesstevemodel.gpu;

import com.elfmcys.yesstevemodel.mixin.client.GuiGraphicsExtractorAccessor;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

public final class RoundedRect {
    private static final float DEFAULT_FEATHER = 0.75F;

    private RoundedRect() {
    }

    public static void fill(GuiGraphicsExtractor graphics, float x, float y, float width, float height, float radius, int argb) {
        fill(graphics, x, y, width, height, radius, argb, DEFAULT_FEATHER);
    }

    public static void fill(GuiGraphicsExtractor graphics, float x, float y, float width, float height, float radius, int argb, float feather) {
        if (width <= 0.0F || height <= 0.0F || (argb >>> 24) == 0) {
            return;
        }

        submit(graphics, x, y, width, height, radius, 0, argb, feather);
    }

    public static void outline(GuiGraphicsExtractor graphics, float x, float y, float width, float height, float radius, float thickness, int argb) {
        if (width <= 0.0F || height <= 0.0F || thickness <= 0.0F || (argb >>> 24) == 0) {
            return;
        }

        submit(graphics, x, y, width, height, radius, thickness, argb, 0.65F);
    }

    public static void pill(GuiGraphicsExtractor graphics, float x, float y, float width, float height, int argb) {
        fill(graphics, x, y, width, height, Math.min(width, height) * 0.5F, argb);
    }

    public static void pillOutline(GuiGraphicsExtractor graphics, float x, float y, float width, float height, float thickness, int argb) {
        outline(graphics, x, y, width, height, Math.min(width, height) * 0.5F, thickness, argb);
    }

    public static void shadow(GuiGraphicsExtractor graphics, float x, float y, float width, float height, float radius, int elevation) {
        shadow(graphics, x, y, width, height, radius, elevation, 1.0F);
    }

    public static void shadow(GuiGraphicsExtractor graphics, float x, float y, float width, float height, float radius, int elevation, float opacity) {
        if (width <= 0.0F || height <= 0.0F || elevation <= 0 || opacity <= 0.0F) {
            return;
        }

        int level = Math.clamp(elevation, 1, 4);
        float spread = level * 1.4F;
        float offsetY = level * 0.9F;
        float alpha = Math.min(1.0F, opacity);
        int ambient = Math.round((10 + level * 4) * alpha) << 24;
        int key = Math.round((14 + level * 6) * alpha) << 24;
        fill(graphics, x - spread * 0.5F, y + offsetY * 0.5F, width + spread, height + spread * 0.6F, radius + spread * 0.5F, ambient, spread + 1.5F);
        fill(graphics, x - 0.5F, y + offsetY, width + 1.0F, height + 0.5F, radius + 0.5F, key, Math.max(1.8F, level * 1.1F));
    }

    private static void submit(GuiGraphicsExtractor graphics, float x, float y, float width, float height,
                               float radius, float thickness, int argb, float feather) {
        var parameters = graphics.textRenderer().defaultParameters();
        int alpha = Math.clamp(Math.round((argb >>> 24) * parameters.opacity()), 0, 255);
        if (alpha == 0) return;
        var state = new State(parameters.pose(), parameters.scissor(), x, y, width, height,
                radius, thickness, argb & 0xFFFFFF | alpha << 24, feather);
        if (state.bounds() != null) {
            ((GuiGraphicsExtractorAccessor) graphics).ysm$getGuiRenderState().addGuiElement(state);
        }
    }

    // Only the segment count affects these angles, even during a size animation.
    private static final int MAX_STEPS = 12;
    private static final double[][] DIRECTIONS = new double[MAX_STEPS + 1][];
    static {
        for (int steps = 1; steps <= MAX_STEPS; steps++) {
            double[] directions = new double[(steps + 1) * 8];
            int index = 0;
            for (int corner = 0; corner < 4; corner++) {
                for (int step = 0; step <= steps; step++) {
                    double angle = (corner - 1) * (Math.PI / 2) + (Math.PI / 2) * step / steps;
                    directions[index++] = Math.cos(angle);
                    directions[index++] = Math.sin(angle);
                }
            }
            DIRECTIONS[steps] = directions;
        }
    }

    private static int cornerSteps(float radius) {
        return radius <= 0.5F ? 1 : Math.clamp((int)Math.ceil(radius * 0.9F) + 2, 4, MAX_STEPS);
    }

    private static float[] perimeter(float x, float y, float w, float h, float r, int steps) {
        float cr = Math.clamp(r, 0.0F, Math.min(w, h) * 0.5F);
        double[] directions = DIRECTIONS[steps];
        float[] points = new float[directions.length];
        int index = 0;
        for (int corner = 0; corner < 4; corner++) {
            float cx = corner < 2 ? x + w - cr : x + cr;
            float cy = corner == 0 || corner == 3 ? y + cr : y + h - cr;
            for (int step = 0; step <= steps; step++) {
                points[index] = (float)(cx + cr * directions[index]);
                points[index + 1] = (float)(cy + cr * directions[index + 1]);
                index += 2;
            }
        }
        return points;
    }

    private static float[] offsetPerimeter(float x, float y, float w, float h, float r, float inset, int steps) {
        float nw = Math.max(0.0F, w - inset * 2.0F);
        float nh = Math.max(0.0F, h - inset * 2.0F);
        float nx = x + (w - nw) * 0.5F;
        float ny = y + (h - nh) * 0.5F;
        return perimeter(nx, ny, nw, nh, Math.max(0.0F, r - inset), steps);
    }

    // Keep just the shape parameters until the render pass consumes this state.
    private static final class State implements GuiElementRenderState {
        private final Matrix3x2f pose;
        private final @Nullable ScreenRectangle scissorArea;
        private final @Nullable ScreenRectangle bounds;
        private final float x, y, w, h, radius, thickness, feather;
        private final int color;

        State(Matrix3x2fc pose, @Nullable ScreenRectangle scissorArea, float x, float y, float w, float h,
              float radius, float thickness, int color, float feather) {
            this.pose = new Matrix3x2f(pose);
            this.scissorArea = scissorArea;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.radius = radius;
            this.thickness = thickness;
            this.feather = feather;
            this.color = color;
            int left = (int)Math.floor(x - feather);
            int top = (int)Math.floor(y - feather);
            int right = (int)Math.ceil(x - feather + (w + feather * 2.0F));
            int bottom = (int)Math.ceil(y - feather + (h + feather * 2.0F));
            ScreenRectangle rectangle = new ScreenRectangle(left, top, Math.max(1, right - left), Math.max(1, bottom - top)).transformMaxBounds(this.pose);
            this.bounds = scissorArea == null ? rectangle : scissorArea.intersection(rectangle);
        }

        @Override
        public void buildVertices(VertexConsumer consumer) {
            if (thickness > 0) buildOutline(consumer);
            else buildFill(consumer);
        }

        private void buildFill(VertexConsumer consumer) {
            float r = Math.clamp(radius, 0.0F, Math.min(w, h) * 0.5F);
            int steps = cornerSteps(r);
            float f = Math.max(0.0F, feather);
            float innerInset = Math.min(f * 0.45F, Math.min(w, h) * 0.45F);
            float outerExpand = f * 0.55F;
            float[] inner = perimeter(x + innerInset, y + innerInset, Math.max(0.0F, w - innerInset * 2.0F), Math.max(0.0F, h - innerInset * 2.0F), Math.max(0.0F, r - innerInset), steps);
            int n = inner.length / 2;
            float centerX = x + w * 0.5F;
            float centerY = y + h * 0.5F;

            // Each fan cell is a quad with two coincident center vertices.
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                consumer.addVertexWith2DPose(pose, centerX, centerY).setColor(color);
                consumer.addVertexWith2DPose(pose, centerX, centerY).setColor(color);
                vertex(consumer, inner, j, color);
                vertex(consumer, inner, i, color);
            }

            if (f > 0.01F) {
                float[] outer = perimeter(x - outerExpand, y - outerExpand, w + outerExpand * 2.0F, h + outerExpand * 2.0F, r + outerExpand, steps);
                addStrip(consumer, inner, color, outer, color & 0xFFFFFF, n);
            }
        }

        private void buildOutline(VertexConsumer consumer) {
            float t = Math.min(thickness, Math.min(w, h) * 0.5F);
            float r = Math.clamp(radius, 0.0F, Math.min(w, h) * 0.5F);
            int steps = cornerSteps(r);
            int clear = color & 0xFFFFFF;
            float halfF = Math.min(feather * 0.5F, Math.max(0.25F, t * 0.45F));
            float outerSolidInset = halfF;
            float innerSolidInset = Math.max(outerSolidInset, t - halfF);
            float[] outerClear = offsetPerimeter(x, y, w, h, r, -feather * 0.5F, steps);
            float[] outerSolid = offsetPerimeter(x, y, w, h, r, outerSolidInset, steps);
            float[] innerSolid = innerSolidInset == outerSolidInset ? outerSolid : offsetPerimeter(x, y, w, h, r, innerSolidInset, steps);
            float[] innerClear = offsetPerimeter(x, y, w, h, r, t + feather * 0.5F, steps);
            int n = outerClear.length / 2;
            addStrip(consumer, innerClear, clear, innerSolid, color, n);
            if (innerSolidInset > outerSolidInset + 0.01F) {
                addStrip(consumer, innerSolid, color, outerSolid, color, n);
            }

            addStrip(consumer, outerSolid, color, outerClear, clear, n);
        }

        private void addStrip(VertexConsumer consumer, float[] a, int colorA, float[] b, int colorB, int count) {
            for (int i = 0; i < count; i++) {
                int j = (i + 1) % count;
                vertex(consumer, a, i, colorA);
                vertex(consumer, a, j, colorA);
                vertex(consumer, b, j, colorB);
                vertex(consumer, b, i, colorB);
            }
        }

        private void vertex(VertexConsumer consumer, float[] points, int index, int argb) {
            consumer.addVertexWith2DPose(pose, points[index * 2], points[index * 2 + 1]).setColor(argb);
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
}
