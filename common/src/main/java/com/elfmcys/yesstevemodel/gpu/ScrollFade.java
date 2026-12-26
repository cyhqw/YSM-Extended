package com.elfmcys.yesstevemodel.gpu;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.mixin.client.GuiGraphicsExtractorAccessor;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.pipeline.variant.GuiRenderPipelineVariant;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.resources.Identifier;

/** Composite a scrolled viewport from the transparent GUI layer, including text and previews. */
public final class ScrollFade implements GuiElementRenderState {
    private static final int FADE_SIZE = 12;
    private static final GuiPipeline PIPELINE = GuiPipeline.of(() -> RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
            .withLocation(Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "pipeline/scroll_fade"))
            .withVertexShader("core/position_tex_color")
            .withFragmentShader(Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "core/scroll_fade"))
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withColorTargetState(GuiRenderPipelineVariant.TEXTURED_PREMULTIPLIED_ALPHA.colorTargetState())
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
            .build());

    private final ScreenRectangle area;
    private final boolean horizontal;
    private final float leading, trailing;
    private TextureSetup texture = TextureSetup.noTexture();
    private float uScale, vScale;

    private ScrollFade(ScreenRectangle area, boolean horizontal, float leading, float trailing) {
        this.area = area;
        this.horizontal = horizontal;
        this.leading = leading;
        this.trailing = trailing;
    }

    // Isolate the marker and composites so GUI sorting cannot move widgets across the layer boundary.
    public static void begin(GuiGraphicsExtractor g, ScreenRectangle frame) {
        g.nextStratum();
        ((GuiGraphicsExtractorAccessor) g).ysm$getGuiRenderState().addGuiElement(new Begin(frame));
        g.nextStratum();
    }

    public record Begin(ScreenRectangle bounds) implements GuiElementRenderState {
        @Override public ScreenRectangle scissorArea() { return bounds; }
        @Override public GuiPipeline pipeline() { return GuiPipeline.DEFAULT; }
        @Override public TextureSetup textureSetup() { return TextureSetup.noTexture(); }
        @Override public void buildVertices(VertexConsumer vertices) {}
    }

    public static void composite(GuiGraphicsExtractor g, int left, int top, int right, int bottom,
                                 boolean horizontal, float offset, int maxScroll) {
        if (right <= left || bottom <= top) return;
        ScreenRectangle area = new ScreenRectangle(left, top, right - left, bottom - top);
        float size = Math.min(FADE_SIZE, (horizontal ? area.width() : area.height()) * 0.25f);
        // Shrink the feather as the last few pixels of hidden content come into view.
        float leading = Math.clamp(offset, 0, size);
        float trailing = Math.clamp(maxScroll - offset, 0, size);
        ((GuiGraphicsExtractorAccessor) g).ysm$getGuiRenderState().addGuiElement(new ScrollFade(area, horizontal, leading, trailing));
    }

    public void bind(RenderTarget layer, int guiScale) {
        texture = TextureSetup.singleTexture(layer.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        uScale = (float) guiScale / layer.width;
        vScale = (float) guiScale / layer.height;
    }

    @Override public ScreenRectangle bounds() { return area; }
    @Override public ScreenRectangle scissorArea() { return area; }
    @Override public GuiPipeline pipeline() { return PIPELINE; }
    @Override public TextureSetup textureSetup() { return texture; }

    @Override
    public void buildVertices(VertexConsumer vertices) {
        float start = horizontal ? area.left() : area.top();
        float end = horizontal ? area.right() : area.bottom();
        if (leading > 0) strip(vertices, start, start + leading, 0, 255);
        strip(vertices, start + leading, end - trailing, 255, 255);
        if (trailing > 0) strip(vertices, end - trailing, end, 255, 0);
    }

    private void strip(VertexConsumer vertices, float start, float end, int from, int to) {
        float left = horizontal ? start : area.left();
        float right = horizontal ? end : area.right();
        float top = horizontal ? area.top() : start;
        float bottom = horizontal ? area.bottom() : end;
        vertex(vertices, left, top, from);
        vertex(vertices, left, bottom, horizontal ? from : to);
        vertex(vertices, right, bottom, to);
        vertex(vertices, right, top, horizontal ? to : from);
    }

    private void vertex(VertexConsumer vertices, float x, float y, int opacity) {
        vertices.addVertex(x, y, 0).setUv(x * uScale, 1 - y * vScale).setColor(255, 255, 255, opacity);
    }
}
