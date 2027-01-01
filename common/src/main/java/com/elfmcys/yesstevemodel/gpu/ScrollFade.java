package com.elfmcys.yesstevemodel.gpu;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.TextureUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.GameRenderer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/** Blend the background back over the edges after drawing text, widgets and previews. */
public final class ScrollFade implements AutoCloseable {
    private static final int FADE_SIZE = 12;
    private int texture;
    private int width, height;
    private float uScale, vScale;

    public void begin(GuiGraphics graphics, ScreenRectangle frame) {
        graphics.flush();
        var minecraft = Minecraft.getInstance();
        var target = minecraft.getMainRenderTarget();
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        if (texture == 0 || width != target.width || height != target.height) {
            if (texture == 0) texture = TextureUtil.generateTextureId();
            width = target.width;
            height = target.height;
            // The main target's alpha also contains world rendering data. Only its RGB is the backdrop.
            TextureUtil.prepareImage(NativeImage.InternalGlFormat.RGB, texture, width, height);
            RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            RenderSystem.texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        } else {
            RenderSystem.bindTexture(texture);
        }
        float scale = (float) minecraft.getWindow().getGuiScale();
        uScale = scale / width;
        vScale = scale / height;
        int x = Math.clamp((int) Math.floor(frame.left() * scale), 0, width);
        int y = Math.clamp(height - (int) Math.ceil(frame.bottom() * scale), 0, height);
        int right = Math.clamp((int) Math.ceil(frame.right() * scale), x, width);
        int top = Math.clamp(height - (int) Math.floor(frame.top() * scale), y, height);
        GlStateManager._glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, x, y, x, y, right - x, top - y);
    }

    public void composite(int left, int top, int right, int bottom, boolean horizontal, float offset, int maxScroll) {
        if (right <= left || bottom <= top || maxScroll <= 0) return;
        float start = horizontal ? left : top;
        float end = horizontal ? right : bottom;
        float size = Math.min(FADE_SIZE, (end - start) * 0.25f);
        float leading = Math.clamp(offset, 0, size);
        float trailing = Math.clamp(maxScroll - offset, 0, size);
        int previousTexture = RenderSystem.getShaderTexture(0);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        try {
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, texture);
            var vertices = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            if (leading > 0) {
                strip(vertices, left, top, horizontal ? left + leading : right, horizontal ? bottom : top + leading,
                        horizontal, 255, 0);
            }
            if (trailing > 0) {
                strip(vertices, horizontal ? right - trailing : left, horizontal ? top : bottom - trailing, right, bottom,
                        horizontal, 0, 255);
            }
            BufferUploader.drawWithShader(vertices.buildOrThrow());
        } finally {
            RenderSystem.setShaderTexture(0, previousTexture);
            RenderSystem.enableDepthTest();
            RenderSystem.disableBlend();
        }
    }

    private void strip(VertexConsumer vertices, float left, float top, float right, float bottom,
                       boolean horizontal, int from, int to) {
        vertex(vertices, left, top, from);
        vertex(vertices, left, bottom, horizontal ? from : to);
        vertex(vertices, right, bottom, to);
        vertex(vertices, right, top, horizontal ? to : from);
    }

    private void vertex(VertexConsumer vertices, float x, float y, int opacity) {
        vertices.addVertex(x, y, 0).setUv(x * uScale, 1 - y * vScale).setColor(255, 255, 255, opacity);
    }

    @Override
    public void close() {
        if (texture == 0) return;
        TextureUtil.releaseTextureId(texture);
        texture = 0;
    }
}
