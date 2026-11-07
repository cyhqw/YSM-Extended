package com.elfmcys.yesstevemodel.gpu;

import com.elfmcys.yesstevemodel.mixin.client.GuiGraphicsExtractorAccessor;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.state.gui.GuiRenderState;

import java.util.ArrayList;
import java.util.List;

public final class BlurStack {
    private static final List<Region> regions = new ArrayList<>();

    private BlurStack() {}

    public static void pushBlur(float x, float y, float w, float h, float cornerRadius, float blurRadius) {
        pushBlur(x, y, w, h, cornerRadius, blurRadius, 0xFFFFFFFF);
    }

    public static void pushBlur(float x, float y, float w, float h, float cornerRadius, float blurRadius, int tintRgba) {
        regions.add(new Region(false, x, y, w, h, cornerRadius, 0, 0, 0, 0, 0, 0, blurRadius, tintRgba));
    }

    public static void pushBlurPie(float centerX, float centerY, float innerRadius, float outerRadius, float startAngle, float endAngle, float blurRadius) {
        pushBlurPie(centerX, centerY, innerRadius, outerRadius, startAngle, endAngle, blurRadius, 0xFFFFFFFF);
    }

    public static void pushBlurPie(float centerX, float centerY, float innerRadius, float outerRadius, float startAngle, float endAngle, float blurRadius, int tintRgba) {
        float extent = outerRadius + 1.0f;
        regions.add(new Region(true, centerX - extent, centerY - extent, extent * 2, extent * 2,
                0, centerX, centerY, innerRadius, outerRadius, startAngle, endAngle, blurRadius, tintRgba));
    }

    public static void popBlur() {
        if (!regions.isEmpty()) regions.removeLast();
    }

    public static void clear() {
        regions.clear();
    }

    public static boolean isEmpty() {
        return regions.isEmpty();
    }

    public static void flush(GuiGraphicsExtractor graphics) {
        if (regions.isEmpty()) return;
        var parameters = graphics.textRenderer().defaultParameters();
        var batch = new BlurRenderState(regions, parameters.pose(), parameters.scissor(),
                parameters.opacity(), graphics.guiWidth(), graphics.guiHeight());
        enqueue(((GuiGraphicsExtractorAccessor) graphics).ysm$getGuiRenderState(), batch);
        regions.clear();
    }

    static void enqueue(GuiRenderState gui, BlurRenderState batch) {
        // Sorting may reorder a stratum, but never move geometry across a capture boundary.
        gui.nextStratum();
        gui.addGuiElement(batch);
        gui.nextStratum();
    }

    record Region(boolean isPie, float x, float y, float w, float h, float cornerRadius,
                  float pieCenterX, float pieCenterY, float pieInner, float pieOuter,
                  float pieStart, float pieEnd, float blurRadius, int tintRgba) {}
}
