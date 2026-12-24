package com.elfmcys.yesstevemodel.gpu;

import com.elfmcys.yesstevemodel.mixin.client.GuiGraphicsExtractorAccessor;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class Pie {
    public static final float tau = PieMesh.TAU;

    private Pie() {
    }

    public static void draw(GuiGraphicsExtractor graphics, float centerX, float centerY, float innerRadius, float outerRadius, float startAngle, float endAngle, int rgba) {
        draw(graphics, centerX, centerY, innerRadius, outerRadius, startAngle, endAngle, rgba, 1.0f);
    }

    public static void draw(GuiGraphicsExtractor graphics, float centerX, float centerY, float innerRadius, float outerRadius, float startAngle, float endAngle, int rgba, float feather) {
        // The public text parameters snapshot the current GUI pose, opacity and nested scissor.
        var parameters = graphics.textRenderer().defaultParameters();
        int alpha = Math.round((rgba >>> 24) * parameters.opacity());
        if (alpha <= 0) return;
        int color = (rgba & 0x00FFFFFF) | (Math.clamp(alpha, 0, 255) << 24);
        var state = new PieRenderState(parameters.pose(), parameters.scissor(), centerX, centerY,
                innerRadius, outerRadius, startAngle, endAngle, color, feather);
        if (state.bounds() != null) {
            ((GuiGraphicsExtractorAccessor) graphics).ysm$getGuiRenderState().addGuiElement(state);
        }
    }
}
