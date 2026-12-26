package com.elfmcys.yesstevemodel.gui;

import com.elfmcys.yesstevemodel.client.gui.ModelMenuScreen;
import com.elfmcys.yesstevemodel.client.gui.ScreenRenderHelper;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.gpu.GpuCapability;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gpu.ScrollFade;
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
    private static final int SECTION_PADDING = 3;
    private static final int SECTION_GAP = 6;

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
    private double rowThumbGrabOffset;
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

    protected DefaultUiTheme screenTheme() {
        return DefaultUiTheme.forConfigScreen();
    }

    @Override
    protected void init() {
        theme = screenTheme();
        for (OptionRow<?> row : activeRows) row.closeOverlay();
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
        boolean tabs = showTabs() && !groups.isEmpty();
        rowAreaBottom = defaultBodyBottom();
        layoutAreas(tabs);

        tabContentHeight = 0;
        tabContentWidth = 0;
        maxTabScroll = 0;
        int tabGap = theme.isDefaultConfig() ? 0 : 2;
        if (tabs && compactTabs) {
            int tabX = tabAreaLeft;
            for (OptionGroup g : groups) {
                int remaining = groups.size() - tabButtons.size();
                int share = (tabAreaRight - tabX - tabGap * (remaining - 1)) / remaining;
                int w = Math.max(share, Math.clamp(font.width(g.getTitle()) + 12, 44, 60));
                TabButton tb = new TabButton(tabX, tabAreaTop, w, 22, theme, g, this::selectGroup);
                tb.setHorizontal(true);
                tabButtons.add(tb);
                tabX += w + tabGap;
            }
            tabContentWidth = Math.max(0, tabX - tabAreaLeft - tabGap);
            maxTabScroll = Math.max(0, tabContentWidth - (tabAreaRight - tabAreaLeft));
        } else if (tabs) {
            int tabY = tabAreaTop;
            for (OptionGroup g : groups) {
                TabButton tb = new TabButton(tabAreaLeft, tabY, tabAreaRight - tabAreaLeft, 22, theme, g, this::selectGroup);
                tabButtons.add(tb);
                tabY += tb.getHeight() + tabGap;
            }
            tabContentHeight = Math.max(0, tabY - tabAreaTop - tabGap);
            maxTabScroll = Math.max(0, tabContentHeight - (tabAreaBottom - tabAreaTop));
        }
        tabScrollOffset = 0;
        tabScrollDisplay = 0;

        int btnH = theme.isDefaultConfig() ? 21 : 18;
        int footerY = panelBottom - btnH;
        int btnW = Math.min(theme.isDefaultConfig() ? 72 : 64, (panelRight - panelLeft - 16) / 4);
        int gap = 4;
        undoBtn = new FooterButton(panelLeft, footerY, btnW, btnH, theme, Component.translatable("gui.yes_steve_model.config.undo"), this::onUndo);
        applyBtn = new FooterButton(undoBtn.getRight() + gap, footerY, btnW, btnH, theme, Component.translatable("gui.yes_steve_model.config.apply"), () -> {
            onApply();
            if (!theme.equals(screenTheme()) || windowed != (GeneralConfig.DEFAULT_UI_MODE.get() == GeneralConfig.DefaultUiMode.WINDOWED)) rebuildWidgets();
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

    protected void useDoneButton() {
        removeWidget(applyBtn);
        removeWidget(undoBtn);
        removeWidget(cancelBtn);
        saveBtn.setMessage(Component.translatable("gui.yes_steve_model.config.done"));
    }

    protected void layoutAreas(boolean tabs) {
        rowAreaLeft = computeRowAreaLeft();
        rowAreaTop = panelTop;
        if (tabs) {
            int padding = navigationPadding();
            if (compactTabs) {
                int titleWidth = Math.min((panelRight - panelLeft) / 2, font.width(title) + 32);
                tabAreaLeft = panelLeft + titleWidth;
                tabAreaRight = panelRight - padding;
                tabAreaTop = panelTop + padding;
                tabAreaBottom = tabAreaTop + 22;
                rowAreaTop = tabAreaBottom + padding + panelGap();
            } else {
                tabAreaLeft = panelLeft + padding;
                tabAreaRight = panelLeft + sidebarWidth() - padding;
                tabAreaTop = panelTop + (theme.isRounded() ? 24 : 22);
                tabAreaBottom = rowAreaBottom - padding;
                rowAreaLeft = tabAreaRight + padding + panelGap();
            }
        }
        rowAreaRight = computeRowAreaRight();
    }

    protected int sidebarWidth() {
        return Math.clamp(font.width(title) + 32, 110, 160);
    }

    protected final int navigationPadding() {
        return theme.isRounded() ? 3 : 0;
    }

    protected final int panelGap() {
        return theme.isRounded() ? 8 : 5;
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

    protected int defaultBodyBottom() { return panelBottom - 26; }

    protected void selectGroup(OptionGroup group) {
        if (activeGroup == group && !activeRows.isEmpty()) return;
        if (activeGroup != group) {
            rowScrollOffset = 0;
            rowScrollDisplay = 0;
        }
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

    private boolean usesSectionCards() {
        return theme.isRounded() && !activeRows.isEmpty() && activeRows.getFirst().usesSectionBackground();
    }

    final void layoutActiveRows() {
        int rowWidth = rowAreaRight - rowAreaLeft;
        int availableHeight = rowAreaBottom - rowAreaTop;
        rowContentHeight = positionRows(rowWidth);
        if (rowContentHeight > availableHeight) {
            // Text and texture grids can gain rows when the scrollbar takes up space.
            rowContentHeight = positionRows(rowWidth - (theme.isRounded() ? 6 : 8));
        }
        maxRowScroll = Math.max(0, rowContentHeight - availableHeight);
        rowScrollOffset = Math.min(rowScrollOffset, maxRowScroll);
        rowScrollDisplay = Math.min(rowScrollDisplay, maxRowScroll);
    }

    private int positionRows(int rowWidth) {
        boolean cards = usesSectionCards();
        int rowY = rowAreaTop + (cards ? SECTION_PADDING : 0);
        for (OptionRow<?> row : activeRows) {
            if (row != activeRows.getFirst()) {
                if (cards) rowY += row.startsSection ? SECTION_PADDING * 2 + SECTION_GAP : 2;
                else if (!row.usesSectionBackground() || row.startsSection) rowY += SECTION_GAP;
            }
            row.theme = theme;
            row.setX(rowAreaLeft);
            row.setY(rowY);
            row.setWidth(Math.max(1, rowWidth));
            rowY += row.getHeight();
        }
        return rowY - rowAreaTop + (cards ? SECTION_PADDING : 0);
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

    protected UiIcon titleIcon() {
        return UiIcon.SLIDERS;
    }

    protected final int navigationBottom() {
        return Math.min(tabAreaBottom, tabButtons.getLast().getBottom()) + navigationPadding();
    }

    private void renderNavigation(GuiGraphicsExtractor g) {
        if (tabButtons.isEmpty()) return;
        int titleRight = compactTabs ? tabAreaLeft : tabAreaRight;
        if (theme.isRounded()) {
            theme.drawPanelCard(g, panelLeft, panelTop, tabAreaRight + navigationPadding() - panelLeft,
                    navigationBottom() - panelTop);
        } else {
            g.fill(panelLeft, panelTop, titleRight, panelTop + 22, theme.surface());
        }
        int centerY = compactTabs ? tabAreaTop + 11 : (panelTop + tabAreaTop) / 2;
        theme.drawInlineTitle(g, font, titleIcon(), title, panelLeft + 6, centerY, titleRight - 6);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        float partialTick = g.partialTicks();
        renderNavigation(g);
        g.enableScissor(frame.left(), frame.top(), frame.right(), frame.bottom());

        long now = System.nanoTime();
        if (lastFrameNanos == 0L) lastFrameNanos = now;
        float dt = Math.min(0.1f, (now - lastFrameNanos) / 1.0e9f);
        lastFrameNanos = now;
        float lerp = 1.0f - (float) Math.exp(-dt * 18.0f);
        rowScrollDisplay += (rowScrollOffset - rowScrollDisplay) * lerp;
        if (Math.abs(rowScrollOffset - rowScrollDisplay) < 0.5f) rowScrollDisplay = rowScrollOffset;
        tabScrollDisplay += (tabScrollOffset - tabScrollDisplay) * lerp;
        if (Math.abs(tabScrollOffset - tabScrollDisplay) < 0.5f) tabScrollDisplay = tabScrollOffset;

        int rowOffset = Math.round(rowScrollDisplay);
        boolean inRowArea = mouseX >= rowAreaLeft && mouseX < rowAreaRight && mouseY >= rowAreaTop && mouseY < rowAreaBottom;
        int adjMouseY = mouseY + rowOffset;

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

        boolean fade = theme.isRounded() && (maxRowScroll > 0 || maxTabScroll > 0) && GpuCapability.isAvailable();
        if (fade) ScrollFade.begin(g, frame);
        if (!tabButtons.isEmpty()) {
            g.enableScissor(tabAreaLeft, tabAreaTop, tabAreaRight, tabAreaBottom);
            for (TabButton tb : tabButtons) {
                ScreenRenderHelper.extractScrolledWidget(tb, g, mouseX, mouseY, partialTick,
                        compactTabs ? Math.round(tabScrollDisplay) : 0,
                        compactTabs ? 0 : Math.round(tabScrollDisplay));
            }
            g.disableScissor();
        }

        g.enableScissor(rowAreaLeft, rowAreaTop, rowAreaRight, rowAreaBottom);
        if (usesSectionCards()) renderSectionCards(g, rowOffset);
        for (OptionRow<?> row : activeRows) {
            if (row.getBottom() - rowOffset <= rowAreaTop || row.getY() - rowOffset >= rowAreaBottom) continue;
            ScreenRenderHelper.extractScrolledWidget(row, g, mouseX, mouseY, partialTick, 0, rowOffset);
        }
        g.disableScissor();
        if (fade) {
            g.nextStratum();
            if (!tabButtons.isEmpty()) {
                ScrollFade.composite(g, tabAreaLeft, tabAreaTop, tabAreaRight, tabAreaBottom,
                        compactTabs, tabScrollDisplay, maxTabScroll);
            }
            ScrollFade.composite(g, rowAreaLeft, rowAreaTop, rowAreaRight, rowAreaBottom,
                    false, rowScrollDisplay, maxRowScroll);
            g.nextStratum();
        }
        if (maxTabScroll > 0) renderTabScrollbar(g);
        if (maxRowScroll > 0) renderRowScrollbar(g);

        renderExtras(g, mouseX, mouseY, partialTick);
        g.nextStratum();
        boolean overlayOpen = false;
        for (OptionRow<?> row : activeRows) {
            if (row.isOverlayOpen()) {
                overlayOpen = true;
                row.renderOverlay(g, mouseX, mouseY, partialTick, rowScrollDisplay, frame);
            }
        }
        if (!overlayOpen && !draggingRowScrollbar) renderDescription(g, rowOffset);
        g.disableScissor();
    }

    private void renderSectionCards(GuiGraphicsExtractor g, int rowOffset) {
        int first = 0;
        for (int i = 0; i < activeRows.size(); i++) {
            if (i + 1 < activeRows.size() && !activeRows.get(i + 1).startsSection) continue;
            OptionRow<?> row = activeRows.get(first);
            int top = row.getY() - rowOffset - SECTION_PADDING;
            int bottom = activeRows.get(i).getBottom() - rowOffset + SECTION_PADDING;
            theme.drawPanelCard(g, row.getX(), top, row.getWidth(), bottom - top);
            first = i + 1;
        }
        if (hoveredRow != null) {
            RoundedRect.fill(g, hoveredRow.getX() + 3, hoveredRow.getY() - rowOffset,
                    hoveredRow.getWidth() - 6, hoveredRow.getHeight(), 5, theme.softEdge());
        }
    }

    protected void renderExtras(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    }

    protected void updateFooterButtons() {
        applyBtn.active = anyDirty();
        undoBtn.active = activeGroup != null && activeGroup.isDirty();
    }

    private int rowThumbHeight() {
        int area = rowAreaBottom - rowAreaTop;
        return Math.max(16, (area - 2) * area / Math.max(1, rowContentHeight));
    }

    private int rowThumbTop() {
        int travel = rowAreaBottom - rowAreaTop - 2 - rowThumbHeight();
        return rowAreaTop + 1 + (int) (travel * rowScrollDisplay / Math.max(1, maxRowScroll));
    }

    private void renderRowScrollbar(GuiGraphicsExtractor g) {
        boolean rounded = theme.isRounded();
        int thumbH = rowThumbHeight();
        int thumbY = rowThumbTop();
        int thumbColor = draggingRowScrollbar ? theme.accent() : (rounded ? WhiteRoundedUi.MODERN_OUTLINE_STRONG : theme.muted());
        if (rounded) {
            RoundedRect.pill(g, rowAreaRight - 3, thumbY, 3.0f, thumbH, thumbColor);
        } else {
            int left = rowAreaRight - 6;
            g.fill(left, rowAreaTop, rowAreaRight, rowAreaBottom, theme.cell());
            g.outline(left, rowAreaTop, 6, rowAreaBottom - rowAreaTop, theme.edge());
            g.fill(left + 1, thumbY, rowAreaRight - 1, thumbY + thumbH, thumbColor);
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

    protected void renderDescription(GuiGraphicsExtractor g, int rowOffset) {
        if (hoveredRow == null || hoveredRow.getOption() == null) return;
        Component description = hoveredRow.getOption().getDescription();
        if (description.getString().isBlank()) return;

        boolean rounded = theme.isRounded();
        int paddingX = rounded ? 8 : 3;
        int paddingY = rounded ? 5 : 3;
        int gap = rounded ? 3 : 0;
        int boxWidth = hoveredRow.getWidth();
        if (boxWidth <= 2 * paddingX) return;
        List<FormattedCharSequence> lines = font.split(description, boxWidth - 2 * paddingX);
        int lineHeight = font.lineHeight + 2;
        int aboveEnd = hoveredRow.getY() - rowOffset - gap;
        int belowStart = hoveredRow.getBottom() - rowOffset + gap;
        int above = aboveEnd - rowAreaTop;
        int below = rowAreaBottom - belowStart;
        int lineCount = Math.min(lines.size(), (Math.max(above, below) - 2 * paddingY) / lineHeight);
        if (lineCount <= 0) return;

        int boxHeight = lineCount * lineHeight + 2 * paddingY;
        int x = hoveredRow.getX();
        int y = below >= boxHeight ? belowStart : aboveEnd - boxHeight;
        if (rounded) {
            int textWidth = 0;
            for (int i = 0; i < lineCount; i++) {
                textWidth = Math.max(textWidth, font.width(lines.get(i)));
            }
            boxWidth = Math.min(boxWidth, textWidth + 2 * paddingX);
            int opaquePopup = theme.popup() | 0xFF000000;
            WhiteRoundedUi.drawCard(g, x, y, boxWidth, boxHeight, 6.0F, 2, opaquePopup, theme.edge());
        } else {
            g.fill(x, y, x + boxWidth, y + boxHeight, 0xE6000000);
            g.outline(x, y, boxWidth, boxHeight, theme.accent());
        }
        for (int i = 0; i < lineCount; i++) {
            g.text(font, lines.get(i), x + paddingX, y + paddingY + i * lineHeight, rounded ? theme.muted() : theme.ink(), !rounded);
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
            if (theme.isDefaultConfig() && row.isOverlayOpen() && mouseY >= rowAreaTop && mouseY < rowAreaBottom
                    && row.isMouseOver(mouseX, mouseY + Math.round(rowScrollDisplay))) {
                row.closeOverlay();
                return true;
            }
        }
        for (OptionRow<?> row : activeRows) {
            if (row.isOverlayOpen()) row.closeOverlay();
        }

        if (maxRowScroll > 0 && isOnRowScrollbar(mouseX, mouseY)) {
            draggingRowScrollbar = true;
            double grab = mouseY - rowThumbTop();
            rowThumbGrabOffset = grab >= 0 && grab < rowThumbHeight() ? grab : rowThumbHeight() / 2.0;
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
            if (theme.isDefaultConfig()) {
                for (OptionRow<?> row : activeRows) row.closeOverlay();
            }
            rowScrollOffset = Math.clamp((int) (rowScrollOffset - delta * 20), 0, maxRowScroll);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalDelta, delta);
    }

    private boolean isOnRowScrollbar(double mouseX, double mouseY) {
        return mouseX >= rowAreaRight - 6 && mouseX < rowAreaRight && mouseY >= rowAreaTop && mouseY < rowAreaBottom;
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
        int travel = Math.max(1, trackBot - trackTop - rowThumbHeight());
        double fraction = (mouseY - trackTop - rowThumbGrabOffset) / travel;
        rowScrollOffset = (int) Math.round(Math.clamp(fraction, 0.0, 1.0) * maxRowScroll);
        rowScrollDisplay = rowScrollOffset;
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
