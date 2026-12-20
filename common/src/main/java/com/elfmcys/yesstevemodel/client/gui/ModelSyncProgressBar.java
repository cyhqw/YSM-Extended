package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.client.ClientModelManager.RemoteSyncProgress;
import com.elfmcys.yesstevemodel.client.ModelTransferProgress;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jetbrains.annotations.Nullable;

public final class ModelSyncProgressBar {
    private static final int TRACK = 0xFF081426;
    private static final int GLOBAL_FILL = 0xFF0878FF;
    private static final int MODEL_FILL = 0xFF63F2FF;
    private static final int MODEL_EDGE = 0xFFD9FDFF;
    private float globalProgress;
    private float modelProgress;
    @Nullable
    private String modelId;
    private long lastFrameNanos;
    private long session;

    public void render(GuiGraphicsExtractor graphics, int x, int y, int width, int height, RemoteSyncProgress sync,
                       @Nullable ModelTransferProgress transfer, boolean catalogComplete, boolean motion) {
        if (width <= 0) return;

        long now = System.nanoTime();
        float elapsed = Math.min(0.1f, (now - lastFrameNanos) / 1.0e9f);
        boolean continuing = lastFrameNanos != 0L && session == sync.session();
        float amount = motion && continuing ? 1.0f - (float) Math.exp(-elapsed * 12.0f) : 1.0f;
        lastFrameNanos = now;
        session = sync.session();
        globalProgress = approach(globalProgress, catalogComplete ? 1.0f : sync.fraction(), amount);

        float modelFraction = transfer == null ? 0.0f : Math.clamp(transfer.fraction(), 0.0f, 1.0f);
        if (transfer != null && transfer.modelId().equals(modelId) && modelFraction < 1.0f && modelFraction >= modelProgress) {
            modelProgress = approach(modelProgress, modelFraction, amount);
        } else {
            modelProgress = modelFraction;
        }
        modelId = transfer == null ? null : transfer.modelId();

        int globalWidth = (int) (width * globalProgress);
        int modelWidth = (int) (globalWidth * modelProgress);
        if (WhiteRoundedUi.active()) {
            float radius = Math.min(height, width) * 0.5f;
            RoundedRect.fill(graphics, x, y, width, height, radius, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY_CONTAINER));
            if (globalWidth > 0) {
                RoundedRect.fill(graphics, x, y, globalWidth, height, radius, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY));
            }
            if (modelWidth > 0) {
                int modelHeight = Math.max(1, height - Math.max(1, height / 4));
                RoundedRect.fill(graphics, x, y, modelWidth, modelHeight, modelHeight * 0.5f, WhiteRoundedUi.color(WhiteRoundedUi.ACCENT_GREEN));
            }
        } else {
            graphics.fill(x, y, x + width, y + height, TRACK);
            if (globalWidth > 0) graphics.fill(x, y, x + globalWidth, y + height, GLOBAL_FILL);
            // Leave the lower edge visible when the model catches up to the global fill.
            if (modelWidth > 0) {
                int modelBottom = y + height - Math.max(1, height / 4);
                graphics.fill(x, y, x + modelWidth, modelBottom, MODEL_FILL);
                graphics.fill(x + modelWidth - 1, y, x + modelWidth, modelBottom, MODEL_EDGE);
            }
        }
    }

    public void reset() {
        lastFrameNanos = 0L;
        modelId = null;
    }

    private static float approach(float current, float target, float amount) {
        float value = current + (target - current) * amount;
        return Math.abs(target - value) < 0.001f ? target : value;
    }
}
