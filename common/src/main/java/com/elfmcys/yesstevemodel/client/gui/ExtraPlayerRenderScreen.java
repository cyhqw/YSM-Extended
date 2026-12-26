package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.config.ExtraPlayerRenderConfig;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.DefaultUiTheme;
import com.elfmcys.yesstevemodel.gui.UiIcon;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import com.elfmcys.yesstevemodel.gui.components.buttons.FooterButton;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

public class ExtraPlayerRenderScreen extends ModelMenuScreen {
    private static final int MARGIN = 12;
    private static final int HEADER_HEIGHT = 22;
    private static final Component CONTROLS = Component.translatable("controls.title");
    private DefaultUiTheme theme;
    private List<FormattedCharSequence> tips;
    private int panelWidth;
    private int tipsHeight;
    private int actionHeight;
    private AbstractWidget visibility;
    private FooterButton reset;
    private int mouseStartX;
    private int mouseStartY;
    private float rotationX;
    private float rotationY;
    private boolean isDragging;
    private boolean isRightDragging;
    private int offsetX = 5;
    private int offsetY = 1;

    public ExtraPlayerRenderScreen() {
        super(Component.translatable("key.yes_steve_model.open_extra_player_render.desc"));
        this.mouseStartX = ExtraPlayerRenderConfig.PLAYER_POS_X.get();
        this.mouseStartY = ExtraPlayerRenderConfig.PLAYER_POS_Y.get();
        this.rotationX = ExtraPlayerRenderConfig.PLAYER_SCALE.get().floatValue();
        this.rotationY = ExtraPlayerRenderConfig.PLAYER_YAW_OFFSET.get().floatValue();
        if (PauseScreenButtonBuilder.isAndroid()) {
            this.offsetX = 16;
            this.offsetY = 0;
        }
    }

    @Override
    public void init() {
        clearWidgets();
        theme = DefaultUiTheme.forConfigScreen();
        boolean android = PauseScreenButtonBuilder.isAndroid();
        actionHeight = android ? 38 : 26;
        int maxWidth = Math.max(1, width - 2 * MARGIN - 16);
        Component instructions = Component.translatable("gui.yes_steve_model.extra_player_render.tips");
        tips = font.split(instructions, Math.min(maxWidth, Math.clamp(width / 2, 160, 260)));
        int availableHeight = height - 2 * MARGIN - HEADER_HEIGHT - 15 - actionHeight;
        if (tips.size() * (font.lineHeight + 2) > availableHeight) {
            tips = font.split(instructions, maxWidth);
        }
        tipsHeight = HEADER_HEIGHT + 10 + tips.size() * (font.lineHeight + 2);
        int actionTop = MARGIN + tipsHeight + 5;
        visibility = addRenderableWidget(WhiteRoundedUi.createCheckbox(font, 0, actionTop + (actionHeight - 18) / 2, 0,
                Component.translatable("gui.yes_steve_model.hide_or_show"), ExtraPlayerRenderConfig.DISABLE_PLAYER_RENDER.get(), false, selected -> {
                    ExtraPlayerRenderConfig.DISABLE_PLAYER_RENDER.set(selected);
                    ExtraPlayerRenderConfig.DISABLE_PLAYER_RENDER.save();
                }));
        int contentWidth = Math.max(visibility.getWidth(), font.width(CONTROLS) + 18);
        if (android) {
            Component label = Component.translatable("controls.reset");
            int buttonWidth = Math.max(64, font.width(label) + 16);
            reset = addRenderableWidget(new FooterButton(0, actionTop + 4, buttonWidth, 30, theme, label, this::resetTransform));
            contentWidth = Math.max(contentWidth, visibility.getWidth() + 8 + buttonWidth);
        }
        for (var line : tips) contentWidth = Math.max(contentWidth, font.width(line));
        panelWidth = Math.min(contentWidth, maxWidth) + 16;
        positionPanel();
    }

    private int positionPanel() {
        // Keep both cards on the side opposite the preview while it moves.
        int left = mouseStartX + rotationX / 2 > width / 2 ? MARGIN : width - MARGIN - panelWidth;
        visibility.setX(left + 8);
        if (reset != null) reset.setX(left + panelWidth - 8 - reset.getWidth());
        return left;
    }

    private void renderPanel(GuiGraphicsExtractor g) {
        int left = positionPanel();
        int right = left + panelWidth;
        int actionTop = MARGIN + tipsHeight + 5;
        if (theme.isRounded()) {
            RoundedRect.fill(g, left, MARGIN, panelWidth, tipsHeight, 8, theme.surface());
        } else {
            g.fill(left, MARGIN, right, MARGIN + HEADER_HEIGHT, theme.toolbar());
            g.fill(left, MARGIN + HEADER_HEIGHT, right, MARGIN + tipsHeight, theme.cell());
        }
        theme.drawPanelCard(g, left, actionTop, panelWidth, actionHeight);
        int accent = theme.isRounded() ? WhiteRoundedUi.MODERN_ACCENT_BLUE : theme.accent();
        UiIcon.INFO.draw(g, left + 6, MARGIN + 4, 14, accent);
        g.text(font, CONTROLS, left + 24, MARGIN + 7, accent, !theme.isRounded());
        int y = MARGIN + HEADER_HEIGHT + 4;
        for (var line : tips) {
            g.text(font, line, left + 8, y, theme.ink(), !theme.isRounded());
            y += font.lineHeight + 2;
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        extractBlurredBackground(graphics);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor guiGraphics) {
        int mouseX = guiGraphics.mouseX();
        int mouseY = guiGraphics.mouseY();
        float partialTick = guiGraphics.partialTicks();
        int boxLeft = this.mouseStartX;
        int boxTop = this.mouseStartY;
        int boxRight = (int) (boxLeft + this.rotationX);
        int boxBottom = (int) (boxTop + this.rotationX * 2.0f);
        guiGraphics.nextStratum();
        int guideColor = WhiteRoundedUi.withAlpha(theme.accent(), 0.45F);
        guiGraphics.verticalLine(this.width / 2 - 1, -2, this.height + 2, guideColor);
        guiGraphics.horizontalLine(-2, this.width + 2, this.height / 2 - 1, guideColor);
        int frameColor = WhiteRoundedUi.withAlpha(theme.muted(), 0.35F);
        guiGraphics.verticalLine(10, -2, this.height + 2, frameColor);
        guiGraphics.verticalLine(this.width - 10, -2, this.height + 2, frameColor);
        guiGraphics.horizontalLine(-2, this.width + 2, 10, frameColor);
        guiGraphics.horizontalLine(-2, this.width + 2, this.height - 10, frameColor);
        int fill = WhiteRoundedUi.withAlpha(theme.accent(), 0.18F);
        if (theme.isRounded()) {
            RoundedRect.fill(guiGraphics, boxLeft, boxTop, boxRight - boxLeft, boxBottom - boxTop, 6, fill);
            RoundedRect.outline(guiGraphics, boxLeft, boxTop, boxRight - boxLeft, boxBottom - boxTop, 6, 1.4F, theme.accent());
        } else {
            guiGraphics.fill(boxLeft, boxTop, boxRight, boxBottom, fill);
            guiGraphics.outline(boxLeft, boxTop, boxRight - boxLeft, boxBottom - boxTop, theme.accent());
        }
        if (Minecraft.getInstance().player != null && !ExtraPlayerRenderConfig.DISABLE_PLAYER_RENDER.get()) {
            ModelPreviewRenderer.renderPlayerOverlay(guiGraphics, Minecraft.getInstance().player, this.mouseStartX, this.mouseStartY, this.rotationX, this.rotationY, -500, this.minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true));
        }
        guiGraphics.nextStratum();
        renderPanel(guiGraphics);
        ScreenRenderHelper.renderWidgets(this, guiGraphics, mouseX, mouseY, partialTick);
        drawHandle(guiGraphics, boxLeft, boxTop, WhiteRoundedUi.MODERN_ACCENT_GREEN);
        drawHandle(guiGraphics, boxRight, boxBottom, WhiteRoundedUi.MODERN_ACCENT_BLUE);
    }

    private void drawHandle(GuiGraphicsExtractor g, int x, int y, int color) {
        int size = offsetX * 2;
        if (theme.isRounded()) {
            RoundedRect.fill(g, x - offsetX, y - offsetX, size, size, 3, color);
            RoundedRect.outline(g, x - offsetX, y - offsetX, size, size, 3, 1, theme.ink());
        } else {
            g.fill(x - offsetX, y - offsetX, x + offsetX, y + offsetX, color);
            g.outline(x - offsetX, y - offsetX, size, size, theme.ink());
        }
    }

    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        boolean inLeftHandleX = this.mouseStartX - this.offsetX < mouseX && mouseX < this.mouseStartX + this.offsetX;
        boolean inLeftHandleY = this.mouseStartY - this.offsetX < mouseY && mouseY < this.mouseStartY + this.offsetX;
        if (button == InputConstants.MOUSE_BUTTON_LEFT && inLeftHandleX && inLeftHandleY) {
            this.isDragging = true;
        }
        int rightHandleX = (int) (this.mouseStartX + this.rotationX);
        int rightHandleY = (int) (this.mouseStartY + this.rotationX * 2.0f);
        boolean inRightHandleX = rightHandleX - this.offsetX < mouseX && mouseX < rightHandleX + this.offsetX;
        boolean inRightHandleY = rightHandleY - this.offsetX < mouseY && mouseY < rightHandleY + this.offsetX;
        if (button == InputConstants.MOUSE_BUTTON_LEFT && inRightHandleX && inRightHandleY) {
            this.isRightDragging = true;
        }
        return isDragging || isRightDragging || super.mouseClicked(event, doubleClick);
    }

    public boolean mouseReleased(MouseButtonEvent event) {
        this.isDragging = false;
        this.isRightDragging = false;
        return super.mouseReleased(event);
    }

    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (this.isRightDragging) {
            this.rotationX = (float) Math.clamp(Math.min(mouseX - this.mouseStartX, (mouseY - this.mouseStartY) / 2.0d), 8.0, 360.0);
            return true;
        }
        if (this.isDragging) {
            this.mouseStartX = (int) mouseX;
            this.mouseStartY = (int) mouseY;
            return true;
        }
        if (button == this.offsetY) {
            this.rotationY += (float) (dragX * 2.0d);
            return true;
        }
        return false;
    }

    public boolean keyPressed(KeyEvent event) {
        if (event.shortcutKey() == InputConstants.KEYCODE_R && event.hasAltDown()) {
            resetTransform();
            return true;
        }
        return super.keyPressed(event);
    }

    private void resetTransform() {
        this.mouseStartX = 10;
        this.mouseStartY = 10;
        this.rotationX = 40.0f;
        this.rotationY = 5.0f;
    }

    @Override
    public void removed() {
        // Persist even when another screen replaces this one without calling onClose.
        ExtraPlayerRenderConfig.PLAYER_POS_X.set(Math.max(0, this.mouseStartX));
        ExtraPlayerRenderConfig.PLAYER_POS_Y.set(Math.max(0, this.mouseStartY));
        ExtraPlayerRenderConfig.PLAYER_SCALE.set(Math.clamp(this.rotationX, 8.0, 360.0));
        ExtraPlayerRenderConfig.PLAYER_YAW_OFFSET.set((double) this.rotationY);
        ExtraPlayerRenderConfig.PLAYER_POS_X.save();
        super.removed();
    }
}
