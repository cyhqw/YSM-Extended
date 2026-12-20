package com.elfmcys.yesstevemodel.gpu;

import com.elfmcys.yesstevemodel.mixin.client.GuiGraphicsExtractorAccessor;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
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

        submit(graphics, x - feather, y - feather, width + feather * 2.0F, height + feather * 2.0F,
                buildFill(x, y, width, height, radius, applyOpacity(graphics, argb), feather));
    }

    public static void outline(GuiGraphicsExtractor graphics, float x, float y, float width, float height, float radius, float thickness, int argb) {
        if (width <= 0.0F || height <= 0.0F || thickness <= 0.0F || (argb >>> 24) == 0) {
            return;
        }

        float feather = 0.65F;
        submit(graphics, x - feather, y - feather, width + feather * 2.0F, height + feather * 2.0F,
                buildOutline(x, y, width, height, radius, thickness, applyOpacity(graphics, argb), feather));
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

    private static int applyOpacity(GuiGraphicsExtractor graphics, int argb) {
        var parameters = graphics.textRenderer().defaultParameters();
        int alpha = Math.round((argb >>> 24) * parameters.opacity());
        return argb & 0xFFFFFF | Math.clamp(alpha, 0, 255) << 24;
    }

    private static void submit(GuiGraphicsExtractor graphics, float x, float y, float width, float height, List<Vertex> vertices) {
        if (vertices.isEmpty()) {
            return;
        }

        var parameters = graphics.textRenderer().defaultParameters();
        var state = new State(parameters.pose(), parameters.scissor(), x, y, width, height, vertices);
        ((GuiGraphicsExtractorAccessor) graphics).ysm$getGuiRenderState().addGuiElement(state);
    }

    private static int cornerSteps(float radius) {
        return radius <= 0.5F ? 1 : Math.clamp((int)Math.ceil(radius * 0.9F) + 2, 4, 12);
    }

    private static float[] perimeter(float x, float y, float w, float h, float r, int steps) {
        float cr = Math.clamp(r, 0.0F, Math.min(w, h) * 0.5F);
        int count = (steps + 1) * 4;
        float[] points = new float[count * 2];
        float[] centersX = {x + w - cr, x + w - cr, x + cr, x + cr};
        float[] centersY = {y + cr, y + h - cr, y + h - cr, y + cr};
        double[] startAngles = {-Math.PI / 2, 0.0, Math.PI / 2, Math.PI};
        int index = 0;
        // Walks the outline clockwise from the top edge.
        for (int corner = 0; corner < 4; corner++) {
            for (int step = 0; step <= steps; step++) {
                double angle = startAngles[corner] + (Math.PI / 2) * step / steps;
                points[index++] = (float)(centersX[corner] + cr * Math.cos(angle));
                points[index++] = (float)(centersY[corner] + cr * Math.sin(angle));
            }
        }
        return points;
    }

    private static List<Vertex> buildFill(float x, float y, float w, float h, float radius, int color, float feather) {
        if ((color >>> 24) == 0) {
            return List.of();
        }

        float r = Math.clamp(radius, 0.0F, Math.min(w, h) * 0.5F);
        int steps = cornerSteps(r);
        float f = Math.max(0.0F, feather);
        float innerInset = Math.min(f * 0.45F, Math.min(w, h) * 0.45F);
        float outerExpand = f * 0.55F;
        float[] inner = perimeter(x + innerInset, y + innerInset, Math.max(0.0F, w - innerInset * 2.0F), Math.max(0.0F, h - innerInset * 2.0F), Math.max(0.0F, r - innerInset), steps);
        int n = inner.length / 2;
        float centerX = x + w * 0.5F;
        float centerY = y + h * 0.5F;
        var vertices = new ArrayList<Vertex>(n * 8);

        // Each fan cell is a quad with two coincident center vertices.
        var center = new Vertex(centerX, centerY, color);
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            vertices.add(center);
            vertices.add(center);
            vertices.add(vertexAt(inner, j, color));
            vertices.add(vertexAt(inner, i, color));
        }

        if (f > 0.01F) {
            float[] outer = perimeter(x - outerExpand, y - outerExpand, w + outerExpand * 2.0F, h + outerExpand * 2.0F, r + outerExpand, steps);
            addStrip(vertices, inner, color, outer, color & 0xFFFFFF, n);
        }

        return vertices;
    }

    private static List<Vertex> buildOutline(float x, float y, float w, float h, float radius, float thickness, int color, float feather) {
        if ((color >>> 24) == 0) {
            return List.of();
        }

        float t = Math.min(thickness, Math.min(w, h) * 0.5F);
        float r = Math.clamp(radius, 0.0F, Math.min(w, h) * 0.5F);
        int steps = cornerSteps(r);
        int clear = color & 0xFFFFFF;
        float halfF = Math.min(feather * 0.5F, Math.max(0.25F, t * 0.45F));
        float outerSolidInset = halfF;
        float innerSolidInset = Math.max(outerSolidInset, t - halfF);
        float[] outerClear = offsetPerimeter(x, y, w, h, r, -feather * 0.5F, steps);
        float[] outerSolid = offsetPerimeter(x, y, w, h, r, outerSolidInset, steps);
        float[] innerSolid = offsetPerimeter(x, y, w, h, r, innerSolidInset, steps);
        float[] innerClear = offsetPerimeter(x, y, w, h, r, t + feather * 0.5F, steps);
        int n = outerClear.length / 2;
        var vertices = new ArrayList<Vertex>(n * 12);
        addStrip(vertices, innerClear, clear, innerSolid, color, n);
        if (innerSolidInset > outerSolidInset + 0.01F) {
            addStrip(vertices, innerSolid, color, outerSolid, color, n);
        }

        addStrip(vertices, outerSolid, color, outerClear, clear, n);
        return vertices;
    }

    private static float[] offsetPerimeter(float x, float y, float w, float h, float r, float inset, int steps) {
        float nw = Math.max(0.0F, w - inset * 2.0F);
        float nh = Math.max(0.0F, h - inset * 2.0F);
        float nx = x + (w - nw) * 0.5F;
        float ny = y + (h - nh) * 0.5F;
        return perimeter(nx, ny, nw, nh, Math.max(0.0F, r - inset), steps);
    }

    private static void addStrip(List<Vertex> out, float[] a, int colorA, float[] b, int colorB, int count) {
        for (int i = 0; i < count; i++) {
            int j = (i + 1) % count;
            out.add(vertexAt(a, i, colorA));
            out.add(vertexAt(a, j, colorA));
            out.add(vertexAt(b, j, colorB));
            out.add(vertexAt(b, i, colorB));
        }
    }

    private static Vertex vertexAt(float[] points, int index, int color) {
        return new Vertex(points[index * 2], points[index * 2 + 1], color);
    }

    private static final class State implements GuiElementRenderState {
        private final Matrix3x2f pose;
        private final List<Vertex> vertices;
        private final @Nullable ScreenRectangle scissorArea;
        private final @Nullable ScreenRectangle bounds;

        State(Matrix3x2fc pose, @Nullable ScreenRectangle scissorArea, float x, float y, float width, float height, List<Vertex> vertices) {
            this.pose = new Matrix3x2f(pose);
            this.scissorArea = scissorArea;
            this.vertices = vertices;
            int left = (int)Math.floor(x);
            int top = (int)Math.floor(y);
            int right = (int)Math.ceil(x + width);
            int bottom = (int)Math.ceil(y + height);
            ScreenRectangle rectangle = new ScreenRectangle(left, top, Math.max(1, right - left), Math.max(1, bottom - top)).transformMaxBounds(this.pose);
            this.bounds = scissorArea == null ? rectangle : scissorArea.intersection(rectangle);
        }

        @Override
        public void buildVertices(VertexConsumer consumer) {
            for (Vertex vertex : vertices) {
                consumer.addVertexWith2DPose(pose, vertex.x(), vertex.y()).setColor(vertex.color());
            }
        }

        @Override
        public GuiPipeline pipeline() {
            return GuiPipeline.DEFAULT;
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

    private record Vertex(float x, float y, int color) {
    }
}
