package com.elfmcys.yesstevemodel.gui;

import com.elfmcys.yesstevemodel.client.gui.ModelMenuScreen;
import com.elfmcys.yesstevemodel.client.gui.ScreenRenderHelper;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.components.buttons.FooterButton;
import com.elfmcys.yesstevemodel.gui.components.buttons.TabButton;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public abstract class OptionScreen extends ModelMenuScreen {
    @Nullable
    protected final Screen parentScreen;
    protected final List<OptionGroup> groups = new ArrayList<>();
    protected final List<TabButton> tabButtons = new ArrayList<>();
    protected final List<OptionRow<?>> activeRows = new ArrayList<>();
    protected OptionGroup activeGroup;
    @Nullable
    protected OptionRow<?> hoveredRow;

    protected int panelLeft;
    protected int panelTop;
    protected int panelRight;
    protected int panelBottom;
    private ScreenRectangle frame;
    protected boolean windowed;
    protected DefaultUiTheme theme;

    protected int tabAreaLeft;
    protected int tabAreaTop;
    protected int tabAreaRight;
    protected int tabAreaBottom;

    protected int rowAreaLeft;
    protected int rowAreaTop;
    protected int rowAreaRight;
    protected int rowAreaBottom;

    protected int rowScrollOffset;
    protected float rowScrollDisplay;
    protected int maxRowScroll;
    protected int rowContentHeight;

    protected int tabScrollOffset;
    protected float tabScrollDisplay;
    protected int maxTabScroll;
    private int tabContentHeight;
    private int tabContentWidth;

    protected boolean compactTabs;

    private long lastFrameNanos;

    private boolean draggingRowScrollbar;
    private boolean draggingTabScrollbar;

    protected FooterButton applyBtn;
    protected FooterButton undoBtn;
    protected FooterButton saveBtn;
    protected FooterButton cancelBtn;

    private static final Map<Class<? extends OptionScreen>, String> lastSelectedGroup = new HashMap<>();

    public OptionScreen(Component title, @Nullable Screen parent) {
        super(title);
        this.parentScreen = parent;
    }

    protected abstract void registerGroups();

    @Override
    protected void init() {
        theme = DefaultUiTheme.configured();
        tabButtons.clear();
        activeRows.clear();
        // Resizing/reinitializing the same screen must preserve edits until Save or Cancel.
        if (groups.isEmpty()) registerGroups();

        windowed = GeneralConfig.DEFAULT_UI_MODE.get() == GeneralConfig.DefaultUiMode.WINDOWED;
        int frameWidth = windowed ? Math.clamp(width * 7 / 8, 1, maxFrameWidth()) : width;
        int frameHeight = windowed ? Math.clamp(height * 7 / 8, 1, maxFrameHeight()) : height;
        frame = new ScreenRectangle((width - frameWidth) / 2, (height - frameHeight) / 2, frameWidth, frameHeight);
        int inset = frameWidth < 500 ? 6 : 10;
        panelLeft = frame.left() + inset;
        panelTop = frame.top() + 6;
        panelRight = frame.right() - inset;
        panelBottom = frame.bottom() - 6;

        compactTabs = shouldUseCompactTabs(frameWidth);
        boolean tabs = showTabs();
        rowAreaBottom = defaultBodyBottom();

        if (!tabs) {
            tabAreaLeft = panelLeft;
            tabAreaRight = panelLeft;
            tabAreaTop = panelTop + 6 + 18;
            tabAreaBottom = tabAreaTop;

            rowAreaLeft = computeRowAreaLeft();
            rowAreaTop = panelTop + 6 + 18;
            rowAreaRight = computeRowAreaRight();
        } else if (compactTabs) {
            tabAreaLeft = panelLeft;
            tabAreaRight = panelRight;
            tabAreaTop = panelTop + 6 + 18;
            tabAreaBottom = tabAreaTop + 22;

            rowAreaLeft = panelLeft;
            rowAreaTop = tabAreaBottom + 4;
            rowAreaRight = computeRowAreaRight();
        } else {
            tabAreaLeft = panelLeft;
            tabAreaTop = panelTop + 6 + 18;
            tabAreaRight = panelLeft + 110;
            tabAreaBottom = rowAreaBottom;

            rowAreaLeft = panelLeft + 110 + 6;
            rowAreaTop = panelTop + 6 + 18;
            rowAreaRight = computeRowAreaRight();
        }

        tabContentHeight = 0;
        tabContentWidth = 0;
        if (tabs && compactTabs) {
            int tabX = tabAreaLeft;
            for (OptionGroup g : groups) {
                int textW = this.font.width(g.getTitle());
                int w = Math.clamp(textW + 16, 60, 140);
                TabButton tb = new TabButton(tabX, tabAreaTop, w, 22, theme, g, this::selectGroup);
                tb.setHorizontal(true);
                tabButtons.add(tb);
                tabX += w + 2;
            }
            tabContentWidth = tabX - tabAreaLeft;
            maxTabScroll = Math.max(0, tabContentWidth - (tabAreaRight - tabAreaLeft));
        } else if (tabs) {
            int tabY = tabAreaTop;
            for (OptionGroup g : groups) {
                TabButton tb = new TabButton(tabAreaLeft, tabY, 110, 22, theme, g, this::selectGroup);
                tabButtons.add(tb);
                tabY += tb.getHeight() + 2;
            }
            tabContentHeight = Math.max(0, tabY - tabAreaTop - 2);
            maxTabScroll = Math.max(0, tabContentHeight - (tabAreaBottom - tabAreaTop));
        }
        tabScrollOffset = 0;
        tabScrollDisplay = 0;

        int btnH = 18;
        int footerY = panelBottom - btnH;
        int btnW = Math.min(64, (panelRight - panelLeft - 16) / 4);
        int gap = 4;
        undoBtn = new FooterButton(panelLeft, footerY, btnW, btnH, theme, Component.translatable("gui.yes_steve_model.config.undo"), this::onUndo);
        applyBtn = new FooterButton(undoBtn.getRight() + gap, footerY, btnW, btnH, theme, Component.translatable("gui.yes_steve_model.config.apply"), () -> {
            onApply();
            if (!theme.equals(DefaultUiTheme.configured()) || windowed != (GeneralConfig.DEFAULT_UI_MODE.get() == GeneralConfig.DefaultUiMode.WINDOWED)) rebuildWidgets();
        });
        saveBtn = new FooterButton(panelRight - btnW, footerY, btnW, btnH, theme, Component.translatable("gui.yes_steve_model.config.save"), this::onSave);
        cancelBtn = new FooterButton(saveBtn.getX() - btnW - gap, footerY, btnW, btnH, theme, Component.translatable("gui.yes_steve_model.config.cancel"), this::onCancel);
        saveBtn.setPrimary(true);
        addRenderableWidget(undoBtn);
        addRenderableWidget(applyBtn);
        addRenderableWidget(cancelBtn);
        addRenderableWidget(saveBtn);

        if (!groups.isEmpty()) {
            OptionGroup toSelect = groups.get(0);
            String stored = lastSelectedGroup.get(getClass());
            if (stored != null) {
                for (OptionGroup candidate : groups) {
                    if (stored.equals(candidate.getTranslationKey())) {
                        toSelect = candidate;
                        break;
                    }
                }
            }
            selectGroup(toSelect);
        }
    }

    protected int maxFrameWidth() {
        return 800;
    }

    protected int maxFrameHeight() {
        return 420;
    }

    protected int computeRowAreaLeft() {
        return panelLeft;
    }

    protected int computeRowAreaRight() {
        return panelRight;
    }

    protected boolean shouldUseCompactTabs(int frameWidth) {
        return frameWidth < 500;
    }

    protected boolean showTabs() {
        return true;
    }

    protected int defaultBodyBottom() { return panelBottom - (showTabs() ? 60 : 26); }

    protected void selectGroup(OptionGroup group) {
        if (activeGroup == group && !activeRows.isEmpty()) return;
        for (OptionRow<?> r : activeRows) r.closeOverlay();
        activeRows.clear();
        activeGroup = group;
        lastSelectedGroup.put(getClass(), group.getTranslationKey());
        int selectedIndex = -1;
        for (int i = 0; i < tabButtons.size(); i++) {
            TabButton tb = tabButtons.get(i);
            tb.setSelected(tb.getGroup() == group);
            if (tb.getGroup() == group) selectedIndex = i;
        }
        if (selectedIndex >= 0 && maxTabScroll > 0) {
            TabButton sel = tabButtons.get(selectedIndex);
            if (compactTabs) {
                int btnLeft = sel.getX() - tabAreaLeft;
                int btnRight = btnLeft + sel.getWidth();
                int viewW = tabAreaRight - tabAreaLeft;
                if (btnLeft < tabScrollOffset) tabScrollOffset = btnLeft;
                else if (btnRight > tabScrollOffset + viewW) tabScrollOffset = btnRight - viewW;
            } else {
                int btnTop = sel.getY() - tabAreaTop;
                int btnBot = btnTop + sel.getHeight();
                int viewH = tabAreaBottom - tabAreaTop;
                if (btnTop < tabScrollOffset) tabScrollOffset = btnTop;
                else if (btnBot > tabScrollOffset + viewH) tabScrollOffset = btnBot - viewH;
            }
            tabScrollOffset = Math.clamp(tabScrollOffset, 0, maxTabScroll);
        }

        activeRows.addAll(group.getRows());
        layoutActiveRows();
    }

    final void layoutActiveRows() {
        int rowY = rowAreaTop;
        int rowW = rowAreaRight - rowAreaLeft;
        for (OptionRow<?> template : activeRows) {
            template.theme = theme;
            template.setX(rowAreaLeft);
            template.setY(rowY);
            template.setWidth(rowW);
            rowY += template.getHeight() + 2;
        }
        rowContentHeight = rowY - rowAreaTop;
        maxRowScroll = Math.max(0, rowContentHeight - (rowAreaBottom - rowAreaTop));
        rowScrollOffset = Math.min(rowScrollOffset, maxRowScroll);
        rowScrollDisplay = Math.min(rowScrollDisplay, maxRowScroll);
    }

    protected boolean anyDirty() {
        for (OptionGroup g : groups) if (g.isDirty()) return true;
        return false;
    }

    protected void onApply() {
        for (OptionGroup g : groups) g.apply();
    }

    protected void onSave() {
        onApply();
        Minecraft.getInstance().gui.setScreen(parentScreen);
    }

    protected void onCancel() {
        for (OptionGroup g : groups) g.undo();
        Minecraft.getInstance().gui.setScreen(parentScreen);
    }

    protected void onUndo() {
        if (activeGroup != null) activeGroup.undo();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        extractBlurredBackground(graphics);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        float partialTick = g.partialTicks();
        if (theme.isRounded()) {
            if (windowed) {
                RoundedRect.shadow(g, frame.left(), frame.top(), frame.width(), frame.height(), 10.0f, 3);
                RoundedRect.fill(g, frame.left(), frame.top(), frame.width(), frame.height(), 10.0f, theme.surface());
                RoundedRect.outline(g, frame.left(), frame.top(), frame.width(), frame.height(), 10.0f, 1.0f, theme.edge());
            } else {
                g.fill(frame.left(), frame.top(), frame.right(), frame.bottom(), theme.surface());
            }
            g.enableScissor(frame.left(), frame.top(), frame.right(), frame.bottom());
            int edgeInset = windowed ? 1 : 0;
            g.fill(frame.left() + edgeInset, panelTop + 17, frame.right() - edgeInset, panelTop + 18, theme.softEdge());
            g.fill(frame.left() + edgeInset, panelBottom - 23, frame.right() - edgeInset, panelBottom - 22, theme.softEdge());
        } else {
            g.enableScissor(frame.left(), frame.top(), frame.right(), frame.bottom());
            g.fill(frame.left(), frame.top(), frame.right(), frame.bottom(), theme.surface());
            g.fill(frame.left(), frame.top(), frame.right(), panelTop + 18, theme.cell());
            g.fill(frame.left(), panelBottom - 23, frame.right(), frame.bottom(), theme.toolbar());
            if (windowed) g.outline(frame.left(), frame.top(), frame.width(), frame.height(), theme.softEdge());
        }
        g.text(this.font, this.title, panelLeft + 6, panelTop + 5, theme.ink(), false);

        long now = System.nanoTime();
        if (lastFrameNanos == 0L) lastFrameNanos = now;
        float dt = Math.min(0.1f, (now - lastFrameNanos) / 1.0e9f);
        lastFrameNanos = now;
        float lerp = 1.0f - (float) Math.exp(-dt * 18.0f);
        rowScrollDisplay += (rowScrollOffset - rowScrollDisplay) * lerp;
        if (Math.abs(rowScrollOffset - rowScrollDisplay) < 0.5f) rowScrollDisplay = rowScrollOffset;
        tabScrollDisplay += (tabScrollOffset - tabScrollDisplay) * lerp;
        if (Math.abs(tabScrollOffset - tabScrollDisplay) < 0.5f) tabScrollDisplay = tabScrollOffset;

        int descY = panelBottom - 54;

        boolean inRowArea = mouseX >= rowAreaLeft && mouseX < rowAreaRight && mouseY >= rowAreaTop && mouseY < rowAreaBottom;
        int adjMouseY = inRowArea ? mouseY + Math.round(rowScrollDisplay) : Integer.MIN_VALUE;

        hoveredRow = null;
        if (inRowArea) {
            for (OptionRow<?> row : activeRows) {
                if (mouseX >= row.getX() && mouseX < row.getX() + row.getWidth() && adjMouseY >= row.getY() && adjMouseY < row.getY() + row.getHeight()) {
                    hoveredRow = row;
                    break;
                }
            }
        }

        updateFooterButtons();

        ScreenRenderHelper.renderWidgets(this, g, mouseX, mouseY, partialTick);

        if (!tabButtons.isEmpty()) {
            g.enableScissor(tabAreaLeft, tabAreaTop, tabAreaRight, tabAreaBottom);
            for (TabButton tb : tabButtons) {
                ScreenRenderHelper.extractScrolledWidget(tb, g, mouseX, mouseY, partialTick,
                        compactTabs ? Math.round(tabScrollDisplay) : 0,
                        compactTabs ? 0 : Math.round(tabScrollDisplay));
            }
            g.disableScissor();
            if (maxTabScroll > 0) renderTabScrollbar(g);
        }

        g.enableScissor(rowAreaLeft, rowAreaTop, rowAreaRight, rowAreaBottom);
        int rowOffset = Math.round(rowScrollDisplay);
        for (OptionRow<?> row : activeRows) {
            if (row.getBottom() - rowOffset <= rowAreaTop || row.getY() - rowOffset >= rowAreaBottom) continue;
            ScreenRenderHelper.extractScrolledWidget(row, g, mouseX, mouseY, partialTick, 0, rowOffset);
        }
        g.disableScissor();
        if (maxRowScroll > 0) renderRowScrollbar(g);

        renderDescription(g, descY);
        renderExtras(g, mouseX, mouseY, partialTick);
        g.nextStratum();
        for (OptionRow<?> row : activeRows) {
            if (row.isOverlayOpen()) {
                row.renderOverlay(g, mouseX, mouseY, partialTick, rowScrollDisplay, frame);
            }
        }
        g.disableScissor();
    }

    protected void renderExtras(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    }

    protected void updateFooterButtons() {
        applyBtn.active = anyDirty();
        undoBtn.active = activeGroup != null && activeGroup.isDirty();
    }

    private void renderRowScrollbar(GuiGraphicsExtractor g) {
        boolean rounded = theme.isRounded();
        int trackX = rowAreaRight - (rounded ? 3 : 1);
        int trackTop = rowAreaTop + 1;
        int trackBot = rowAreaBottom - 1;
        int trackH = trackBot - trackTop;
        int areaH = rowAreaBottom - rowAreaTop;
        int thumbH = Math.max(16, trackH * areaH / Math.max(1, rowContentHeight));
        int thumbY = trackTop + (int) ((trackH - thumbH) * rowScrollDisplay / Math.max(1, maxRowScroll));
        int thumbColor = draggingRowScrollbar ? theme.accent() : (rounded ? theme.edge() : theme.muted());
        if (rounded) {
            RoundedRect.pill(g, trackX, thumbY, 3.0f, thumbH, thumbColor);
        } else {
            g.fill(trackX, thumbY, trackX + 1, thumbY + thumbH, thumbColor);
        }
    }

    private void renderTabScrollbar(GuiGraphicsExtractor g) {
        boolean rounded = theme.isRounded();
        int thumbColor = draggingTabScrollbar ? theme.accent() : (rounded ? theme.edge() : theme.muted());
        if (compactTabs) {
            int trackY = tabAreaBottom - (rounded ? 2 : 1);
            int trackLeft = tabAreaLeft + 1;
            int trackRight = tabAreaRight - 1;
            int trackW = trackRight - trackLeft;
            int areaW = tabAreaRight - tabAreaLeft;
            int thumbW = Math.max(16, trackW * areaW / Math.max(1, tabContentWidth));
            int thumbX = trackLeft + (int) ((trackW - thumbW) * tabScrollDisplay / Math.max(1, maxTabScroll));
            if (rounded) {
                RoundedRect.pill(g, thumbX, trackY, thumbW, 2.0f, thumbColor);
            } else {
                g.fill(thumbX, trackY, thumbX + thumbW, trackY + 1, thumbColor);
            }
            return;
        }
        int trackX = tabAreaRight - (rounded ? 3 : 1);
        int trackTop = tabAreaTop + 1;
        int trackBot = tabAreaBottom - 1;
        int trackH = trackBot - trackTop;
        int areaH = tabAreaBottom - tabAreaTop;
        int thumbH = Math.max(16, trackH * areaH / Math.max(1, tabContentHeight));
        int thumbY = trackTop + (int) ((trackH - thumbH) * tabScrollDisplay / Math.max(1, maxTabScroll));
        if (rounded) {
            RoundedRect.pill(g, trackX, thumbY, 3.0f, thumbH, thumbColor);
        } else {
            g.fill(trackX, thumbY, trackX + 1, thumbY + thumbH, thumbColor);
        }
    }

    protected void renderDescription(GuiGraphicsExtractor g, int descY) {
        if (hoveredRow == null || hoveredRow.getOption() == null) return;
        if (theme.isRounded()) {
            WhiteRoundedUi.drawCard(g, panelLeft, descY, panelRight - panelLeft, 28, 6.0f, 0, theme.cell(), theme.softEdge());
        } else {
            g.fill(panelLeft, descY, panelRight, descY + 28, theme.cell());
        }
        Option<?> opt = hoveredRow.getOption();
        Component title = opt.getLabel();
        g.text(this.font, title, panelLeft + 6, descY + 4, theme.ink(), false);
        Component desc = opt.getDescription();
        int maxWidth = panelRight - panelLeft - 12;
        List<FormattedCharSequence> lines = this.font.split(desc, maxWidth);
        if (!lines.isEmpty()) {
            g.text(this.font, lines.get(0), panelLeft + 6, descY + 16, theme.muted(), false);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        for (OptionRow<?> row : activeRows) {
            if (row.isOverlayOpen() && row.overlayMouseClicked(mouseX, mouseY, button, rowScrollDisplay, frame)) {
                return true;
            }
        }
        for (OptionRow<?> row : activeRows) {
            if (row.isOverlayOpen()) row.closeOverlay();
        }

        if (maxRowScroll > 0 && isOnRowScrollbar(mouseX, mouseY)) {
            draggingRowScrollbar = true;
            updateRowScrollFromMouse(mouseY);
            return true;
        }
        if (maxTabScroll > 0 && isOnTabScrollbar(mouseX, mouseY)) {
            draggingTabScrollbar = true;
            updateTabScrollFromMouse(mouseX, mouseY);
            return true;
        }
        if (mouseX >= tabAreaLeft && mouseX < tabAreaRight && mouseY >= tabAreaTop && mouseY < tabAreaBottom) {
            double adjX = compactTabs ? mouseX + Math.round(tabScrollDisplay) : mouseX;
            double adjY = compactTabs ? mouseY : mouseY + Math.round(tabScrollDisplay);
            for (TabButton tb : tabButtons) {
                if (tb.mouseClicked(new MouseButtonEvent(adjX, adjY, event.buttonInfo()), doubleClick)) {
                    return true;
                }
            }
            return true;
        }
        if (mouseX >= rowAreaLeft && mouseX < rowAreaRight && mouseY >= rowAreaTop && mouseY < rowAreaBottom) {
            double adjY = mouseY + Math.round(rowScrollDisplay);
            for (OptionRow<?> row : activeRows) {
                if (row.mouseClicked(new MouseButtonEvent(mouseX, adjY, event.buttonInfo()), doubleClick)) {
                    setFocused(row);
                    if (button == InputConstants.MOUSE_BUTTON_LEFT) setDragging(true);
                    return true;
                }
            }
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (draggingRowScrollbar) {
            updateRowScrollFromMouse(mouseY);
            return true;
        }
        if (draggingTabScrollbar) {
            updateTabScrollFromMouse(mouseX, mouseY);
            return true;
        }
        if (getFocused() instanceof OptionRow<?>) {
            return super.mouseDragged(new MouseButtonEvent(mouseX, mouseY + Math.round(rowScrollDisplay), event.buttonInfo()), dx, dy);
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (draggingRowScrollbar) {
            draggingRowScrollbar = false;
            return true;
        }
        if (draggingTabScrollbar) {
            draggingTabScrollbar = false;
            return true;
        }
        if (getFocused() instanceof OptionRow<?>) {
            return super.mouseReleased(new MouseButtonEvent(mouseX, mouseY + Math.round(rowScrollDisplay), event.buttonInfo()));
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalDelta, double delta) {
        for (OptionRow<?> row : activeRows) {
            if (row.isOverlayOpen() && row.overlayMouseScrolled(mouseX, mouseY, delta, rowScrollDisplay, frame)) {
                return true;
            }
        }
        if (mouseX >= tabAreaLeft && mouseX < tabAreaRight && mouseY >= tabAreaTop && mouseY < tabAreaBottom) {
            tabScrollOffset = Math.clamp((int) (tabScrollOffset - delta * 20), 0, maxTabScroll);
            return true;
        }
        if (mouseX >= rowAreaLeft && mouseX < rowAreaRight && mouseY >= rowAreaTop && mouseY < rowAreaBottom) {
            rowScrollOffset = Math.clamp((int) (rowScrollOffset - delta * 20), 0, maxRowScroll);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalDelta, delta);
    }

    private boolean isOnRowScrollbar(double mouseX, double mouseY) {
        int trackX = rowAreaRight - 4;
        return mouseX >= trackX && mouseX < trackX + 3 && mouseY >= rowAreaTop && mouseY < rowAreaBottom;
    }

    private boolean isOnTabScrollbar(double mouseX, double mouseY) {
        if (compactTabs) {
            int trackY = tabAreaBottom - 4;
            return mouseY >= trackY && mouseY < trackY + 3 && mouseX >= tabAreaLeft && mouseX < tabAreaRight;
        }
        int trackX = tabAreaRight - 4;
        return mouseX >= trackX && mouseX < trackX + 3 && mouseY >= tabAreaTop && mouseY < tabAreaBottom;
    }

    private void updateRowScrollFromMouse(double mouseY) {
        int trackTop = rowAreaTop + 1;
        int trackBot = rowAreaBottom - 1;
        double t = Math.clamp((mouseY - trackTop) / Math.max(1, trackBot - trackTop), 0.0, 1.0);
        rowScrollOffset = (int) (t * maxRowScroll);
    }

    private void updateTabScrollFromMouse(double mouseX, double mouseY) {
        if (compactTabs) {
            int trackLeft = tabAreaLeft + 1;
            int trackRight = tabAreaRight - 1;
            double t = Math.clamp((mouseX - trackLeft) / Math.max(1, trackRight - trackLeft), 0.0, 1.0);
            tabScrollOffset = (int) (t * maxTabScroll);
            return;
        }
        int trackTop = tabAreaTop + 1;
        int trackBot = tabAreaBottom - 1;
        double t = Math.clamp((mouseY - trackTop) / Math.max(1, trackBot - trackTop), 0.0, 1.0);
        tabScrollOffset = (int) (t * maxTabScroll);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return true;
    }

    @Override
    public void onClose() {
        onCancel();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
