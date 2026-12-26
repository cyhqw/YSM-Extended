package com.elfmcys.yesstevemodel.client.wheel;

import com.elfmcys.yesstevemodel.client.ClientOnlySelection;
import com.elfmcys.yesstevemodel.client.gui.ModelMenuScreen;
import com.elfmcys.yesstevemodel.client.gui.custom.configs.RangeConfig;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.gpu.Pie;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.DefaultUiTheme;
import com.elfmcys.yesstevemodel.gui.UiIcon;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import com.elfmcys.yesstevemodel.gui.components.buttons.FooterButton;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;

import java.math.BigDecimal;
import java.util.*;

import static com.elfmcys.yesstevemodel.client.wheel.WheelScreen.text;

final class WheelEditor extends ModelMenuScreen {
    private enum Tab { ACTIONS, CONTROLS, STEPS }

    private record ActionItem(WheelPreset.Action action, String name, String search) {}
    private sealed interface ControlRow permits GroupHeader, ControlItem {}
    private record GroupHeader(String id, String name, int count, boolean open) implements ControlRow {}
    private sealed interface ControlItem extends ControlRow permits ToggleControl, RadioControl, RangeControl {
        String label();
        String search();
    }
    private record ToggleControl(String label, String search, EnumMap<WheelPreset.Op, WheelPreset.Step> steps) implements ControlItem {}
    private record RadioControl(String label, String search, WheelPreset.Step step) implements ControlItem {}
    private record RangeControl(String label, String search, WheelPreset.Step baseStep, RangeConfig range) implements ControlItem {}
    private record ControlGroup(String name, List<ControlItem> items) {}

    private final WheelScreen parent;
    private final ArrayList<WheelPreset> slots;
    private final List<WheelPreset> initialSlots;
    private final List<ActionItem> allActions = new ArrayList<>();
    private final Map<String, ControlGroup> controlGroups = new LinkedHashMap<>();
    private final Set<String> collapsedGroups = new HashSet<>();
    private final Set<String> collapsedSearchGroups = new HashSet<>();
    private final List<ControlRow> controlRows = new ArrayList<>();
    private final Map<WheelPreset.Step, Component> stepLabels = new HashMap<>();

    private final List<FooterButton> modalButtons = new ArrayList<>();
    private final float[] sectorHover = new float[WheelLayout.SLOTS];
    private final EnumMap<Tab, WhiteRoundedUi.SelectionBar> tabBars = new EnumMap<>(Tab.class);

    private DefaultUiTheme theme = DefaultUiTheme.configured();
    private ScreenRectangle frame;

    private Tab tab;
    private int slot;
    private String searchQuery = "";
    private List<ActionItem> filteredActions = List.of();

    private double scrollOffset;
    private float scrollDisplay;
    private int maxScroll;
    private boolean draggingScrollbar;
    private long lastFrameNanos;

    // Wheel drag-to-swap state
    private int dragStartSector = -1;
    private double dragStartX, dragStartY;
    private boolean draggingSector;

    // Inline range slider state
    private RangeControl expandedRange;
    private double expandedRangeValue;
    private boolean draggingRangeSlider;

    // Reset inline confirm & discard modal
    private boolean useDefaults;
    private boolean confirmResetInline;
    private boolean confirmDiscardModal;
    private boolean suppressNameResponder;

    // Layout rects (aligned with OptionScreen / ModelSettingsScreen)
    private int panelL, panelT, panelR, panelB;
    private int bodyT, bodyB;
    private int stageL, stageR, pagerY, pagerH;
    private int paneL, paneR;
    private int tabsT, tabsB, listT, listB;
    private int modalX, modalY, modalW, modalH;
    private int actionClearX, actionClearY, actionClearSize;
    private WheelLayout wheel;

    private EditBox nameBox;
    private EditBox searchBox;
    private FooterButton clearSlotBtn;
    private FooterButton resetBtn, resetConfirmBtn, resetCancelBtn;
    private FooterButton saveBtn, cancelBtn;
    private FooterButton pagePrevBtn, pageNextBtn, pageAddBtn, pageDelBtn;

    WheelEditor(WheelScreen parent) {
        super(text("edit"));
        this.parent = parent;
        this.slots = new ArrayList<>(parent.currentSlots());
        padPages();
        this.initialSlots = new ArrayList<>(slots);
        buildCatalogIndex();
        if (controlGroups.size() > 1) collapsedGroups.addAll(controlGroups.keySet());
        this.tab = allActions.isEmpty() && showTabBar() ? Tab.CONTROLS : Tab.ACTIONS;
        applyFilter();
    }

    private void buildCatalogIndex() {
        record ToggleKey(String group, String control) {}
        Map<ToggleKey, ToggleControl> toggles = new HashMap<>();

        for (var choice : parent.catalog.choices) {
            if (choice.action() != null) {
                String name = WheelLabel.normalize(choice.label());
                String cat = choice.action().category();
                allActions.add(new ActionItem(choice.action(), name, (cat + " " + name).toLowerCase(Locale.ROOT)));
                continue;
            }
            var step = choice.step();
            var control = parent.catalog.resolve(step);
            if (control == null) continue;
            var group = controlGroups.computeIfAbsent(step.group(), id -> {
                String name = WheelLabel.normalize(parent.catalog.groupName(id)).replace('\n', ' ').strip();
                if (name.isEmpty()) name = id.isBlank() ? text("steps_section").getString() : id;
                return new ControlGroup(name, new ArrayList<>());
            });
            String label = WheelLabel.normalize(choice.label());
            String search = (group.name() + " " + label).toLowerCase(Locale.ROOT);
            switch (step.op()) {
                case TOGGLE, ON, OFF -> {
                    stepLabels.put(step, text("choice", label, text(step.op().name().toLowerCase(Locale.ROOT))));
                    var key = new ToggleKey(step.group(), step.control());
                    var toggle = toggles.computeIfAbsent(key, ignored -> {
                        var item = new ToggleControl(label, search, new EnumMap<>(WheelPreset.Op.class));
                        group.items().add(item);
                        return item;
                    });
                    toggle.steps().put(step.op(), step);
                }
                case RADIO -> {
                    stepLabels.put(step, Component.literal(label));
                    group.items().add(new RadioControl(label, search, step));
                }
                case RANGE -> {
                    if (control.form() instanceof RangeConfig range) {
                        group.items().add(new RangeControl(label, search, step, range));
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ state helpers

    private void padPages() {
        while (slots.size() < WheelLayout.pages(slots.size()) * WheelLayout.SLOTS) {
            slots.add(WheelPreset.EMPTY);
        }
    }

    private boolean lastPageEmpty() {
        int pages = WheelLayout.pages(slots.size());
        if (pages <= 1) return false;
        int start = (pages - 1) * WheelLayout.SLOTS;
        for (int i = start; i < slots.size(); i++) {
            if (!slots.get(i).equals(WheelPreset.EMPTY)) return false;
        }
        return true;
    }

    private WheelPreset current() { return slots.get(slot); }
    private boolean isDirty() { return useDefaults || !slots.equals(initialSlots); }
    private boolean canSave() { return parent.executor.current(); }
    private boolean showTabBar() { return !controlGroups.isEmpty(); }
    boolean typing() { return getFocused() instanceof EditBox; }
    void unfocus() { clearFocus(); }

    private void updateSlot(WheelPreset next) {
        slots.set(slot, next);
        useDefaults = false;
        confirmResetInline = false;
        syncSlotWidgets();
    }

    private void selectSlot(int index) {
        int clamped = Math.clamp(index, 0, slots.size() - 1);
        boolean pageChanged = (clamped / WheelLayout.SLOTS) != (slot / WheelLayout.SLOTS);
        slot = clamped;
        confirmResetInline = false;
        if (tab == Tab.STEPS) {
            scrollOffset = 0;
            scrollDisplay = 0;
        }
        syncSlotWidgets();
        if (pageChanged) syncPageButtons();
    }

    private void turnPage(int delta) {
        int page = slot / WheelLayout.SLOTS;
        int pages = WheelLayout.pages(slots.size());
        int next = Math.clamp(page + delta, 0, pages - 1);
        if (next != page) {
            selectSlot(Math.min(next * WheelLayout.SLOTS + (slot % WheelLayout.SLOTS), slots.size() - 1));
        }
    }

    private void switchTab(Tab next) {
        if (tab == next) return;
        tab = next;
        scrollOffset = 0;
        scrollDisplay = 0;
        expandedRange = null;
        draggingRangeSlider = false;
        confirmResetInline = false;
        if (searchBox != null) {
            boolean showSearch = tab != Tab.STEPS;
            searchBox.setVisible(showSearch);
            searchBox.active = showSearch && !confirmDiscardModal;
            searchBox.setMessage(searchLabel());
            if (!showSearch && getFocused() == searchBox) clearFocus();
        }
        computeListBounds();
        recomputeMaxScroll();
    }

    private void applyFilter() {
        String needle = searchQuery.strip().toLowerCase(Locale.ROOT);
        filteredActions = needle.isEmpty() ? allActions
                : allActions.stream().filter(a -> a.search.contains(needle)).toList();
        rebuildControlRows(needle);
    }

    private void rebuildControlRows(String needle) {
        controlRows.clear();
        var collapsed = needle.isEmpty() ? collapsedGroups : collapsedSearchGroups;
        controlGroups.forEach((id, group) -> {
            var items = needle.isEmpty() ? group.items()
                    : group.items().stream().filter(item -> item.search().contains(needle)).toList();
            if (items.isEmpty()) return;
            boolean open = !collapsed.contains(id);
            controlRows.add(new GroupHeader(id, group.name(), items.size(), open));
            if (open) controlRows.addAll(items);
        });
        if (expandedRange != null && !controlRows.contains(expandedRange)) {
            expandedRange = null;
            draggingRangeSlider = false;
        }
        recomputeMaxScroll();
    }

    private void toggleGroup(GroupHeader header, int top) {
        String needle = searchQuery.strip().toLowerCase(Locale.ROOT);
        var collapsed = needle.isEmpty() ? collapsedGroups : collapsedSearchGroups;
        if (header.open()) collapsed.add(header.id());
        else collapsed.remove(header.id());
        rebuildControlRows(needle);
        if (!header.open()) revealRows(top, controlRowHeight(header) + CONTROL_HEIGHT);
        clickSound();
    }

    private void syncSlotWidgets() {
        if (nameBox != null) {
            suppressNameResponder = true;
            try {
                if (!nameBox.getValue().equals(current().name())) {
                    nameBox.setValue(current().name());
                }
            } finally {
                suppressNameResponder = false;
            }
        }
        if (clearSlotBtn != null) {
            clearSlotBtn.active = !confirmDiscardModal && !current().equals(WheelPreset.EMPTY);
        }
        if (saveBtn != null) {
            saveBtn.active = !confirmDiscardModal && (!isDirty() || canSave());
        }
        syncResetButtons();
        recomputeMaxScroll();
    }

    private void syncPageButtons() {
        int page = slot / WheelLayout.SLOTS;
        int pages = WheelLayout.pages(slots.size());
        if (pagePrevBtn != null) pagePrevBtn.active = !confirmDiscardModal && page > 0;
        if (pageNextBtn != null) pageNextBtn.active = !confirmDiscardModal && page + 1 < pages;
        if (pageDelBtn != null) {
            boolean canDel = lastPageEmpty();
            pageDelBtn.setVisible(canDel);
            pageDelBtn.active = !confirmDiscardModal && canDel;
        }
    }

    private void syncResetButtons() {
        if (resetBtn == null) return;
        resetBtn.setVisible(!confirmResetInline);
        resetBtn.active = !confirmDiscardModal && !confirmResetInline;
        resetConfirmBtn.setVisible(confirmResetInline);
        resetConfirmBtn.active = !confirmDiscardModal && confirmResetInline;
        resetCancelBtn.setVisible(confirmResetInline);
        resetCancelBtn.active = !confirmDiscardModal && confirmResetInline;
    }

    private void clickSound() {
        minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK));
    }

    // ------------------------------------------------------------------ theme helpers (aligned with OptionScreen)

    private int dangerColor() {
        return theme.isRounded() ? WhiteRoundedUi.MODERN_DANGER : 0xFFFF6B6B;
    }

    private int dangerFill() {
        return theme.isRounded() ? WhiteRoundedUi.MODERN_DANGER_CONTAINER : 0x44FF5555;
    }

    private int onSelectedInk() {
        return theme.isRounded() ? WhiteRoundedUi.MODERN_ON_PRIMARY_CONTAINER : theme.ink();
    }

    private Component searchLabel() {
        return text(tab == Tab.ACTIONS ? "search_actions" : "search_controls");
    }

    private EditBox editorField(int x, int y, int width, Component title, boolean search) {
        if (theme.isRounded()) {
            return addRenderableWidget(WhiteRoundedUi.createSearchBox(font, x, y, width, 18, title, search));
        }
        var box = new WhiteRoundedUi.RoundedEditBox(font, x, y, width, 18, title) {
            @Override public boolean isBordered() { return false; }

            @Override
            public void extractWidgetRenderState(GuiGraphicsExtractor g) {
                g.fill(getX(), getY(), getRight(), getBottom(), isHovered() ? theme.control() : theme.cell());
                if (isFocused()) g.fill(getX(), getBottom() - 1, getRight(), getBottom(), theme.accent());
                super.extractWidgetRenderState(g);
            }
        };
        box.setTextShadow(false);
        box.setTextColor(theme.ink());
        return addRenderableWidget(box);
    }

    // ------------------------------------------------------------------ init & layout

    @Override
    protected void init() {
        theme = DefaultUiTheme.forConfigScreen();
        boolean windowed = GeneralConfig.DEFAULT_UI_MODE.get() == GeneralConfig.DefaultUiMode.WINDOWED;

        clearFocus();
        clearWidgets();
        modalButtons.clear();
        setDragging(false);
        draggingScrollbar = false;
        draggingSector = false;
        draggingRangeSlider = false;
        dragStartSector = -1;

        // Exact same windowed/fullscreen sizing convention as OptionScreen / ModelSettingsScreen
        int frameW = windowed ? Math.clamp(width * 7 / 8, 1, 740) : width;
        int frameH = windowed ? Math.clamp(height * 7 / 8, 1, 396) : height;
        frame = new ScreenRectangle((width - frameW) / 2, (height - frameH) / 2, frameW, frameH);
        int inset = frameW < 500 ? 6 : 16;
        panelL = frame.left() + inset;
        panelT = frame.top() + 6;
        panelR = frame.right() - inset;
        panelB = frame.bottom() - 6;

        bodyT = panelT + 4;
        bodyB = panelB - 31;

        int stageW = Math.clamp((panelR - panelL) * 40 / 100, 110, 260);
        stageL = panelL;
        stageR = stageL + stageW;
        paneL = stageR + 14;
        paneR = panelR - 6;

        // Wheel stage geometry
        pagerH = 18;
        pagerY = bodyB - pagerH - 6;
        int wheelTop = bodyT + 22;
        int wheelBot = pagerY - 8;
        int radius = Math.max(26, Math.min((stageR - stageL) / 2 - 10, (wheelBot - wheelTop) / 2 - 2));
        wheel = new WheelLayout((stageL + stageR) / 2, (wheelTop + wheelBot) / 2, radius, false);

        // Page buttons below wheel
        int navW = stageW < 150 ? 16 : 20;
        int gap = stageW < 150 ? 1 : 4;
        int pageCtrlW = Math.min(stageW - navW - gap, 136);
        int px = Math.max(stageL + navW + gap, (stageL + stageR - pageCtrlW) / 2);
        int pr = px + pageCtrlW;
        pagePrevBtn = addRenderableWidget(new FooterButton(px, pagerY, navW, pagerH, theme,
                Component.translatable("gui.yes_steve_model.pre_page"), () -> turnPage(-1)));
        pageAddBtn = addRenderableWidget(new FooterButton(pr - navW, pagerY, navW, pagerH, theme, text("page_add"), () -> {
            int target = slots.size();
            slots.addAll(Collections.nCopies(WheelLayout.SLOTS, WheelPreset.EMPTY));
            useDefaults = false;
            selectSlot(target);
            syncPageButtons();
        }));
        pageAddBtn.setTooltip(Tooltip.create(text("page_add")));
        pageNextBtn = addRenderableWidget(new FooterButton(pr - navW * 2 - gap, pagerY, navW, pagerH, theme,
                Component.translatable("gui.yes_steve_model.next_page"), () -> turnPage(1)));
        pageDelBtn = addRenderableWidget(new FooterButton(px - navW - gap, pagerY, navW, pagerH, theme, text("clear"), () -> {
            if (!lastPageEmpty()) return;
            int newSize = slots.size() - WheelLayout.SLOTS;
            while (slots.size() > newSize) slots.removeLast();
            slot = Math.clamp(slot, 0, slots.size() - 1);
            useDefaults = false;
            syncSlotWidgets();
            syncPageButtons();
        }));
        pagePrevBtn.setIcon(UiIcon.CHEVRON_LEFT);
        pageNextBtn.setIcon(UiIcon.CHEVRON_RIGHT);
        pageAddBtn.setIcon(UiIcon.PLUS);
        pageDelBtn.setIcon(UiIcon.MINUS);
        pageDelBtn.setTooltip(Tooltip.create(text("clear")));

        int clearW = Math.max(42, font.width(text("clear")) + 12);
        clearSlotBtn = addRenderableWidget(new FooterButton(paneR - clearW, bodyT, clearW, 18, theme, text("clear"), () -> {
            if (!current().equals(WheelPreset.EMPTY)) updateSlot(WheelPreset.EMPTY);
        }));

        boolean compact = bodyB - bodyT < 170;
        int nameY = bodyT + (compact ? 20 : 24);
        int nameX = paneL + font.width(text("name_label")) + 8;
        nameBox = editorField(nameX, nameY, paneR - nameX, text("name"), false);
        nameBox.setHint(text("name").copy().withColor(theme.muted()));
        nameBox.setMaxLength(64);
        nameBox.setValue(current().name());
        nameBox.setResponder(val -> {
            if (suppressNameResponder) return;
            updateSlot(new WheelPreset(val, current().steps(), current().action()));
        });

        tabsT = nameBox.getBottom() + (compact ? 3 : 8);
        tabsB = showTabBar() ? tabsT + (compact ? 18 : 22) : tabsT;
        int searchT = showTabBar() ? tabsB + (compact ? 4 : 8) : tabsT;
        searchBox = editorField(paneL, searchT, paneR - paneL, searchLabel(), true);
        searchBox.setMaxLength(100);
        searchBox.setValue(searchQuery);
        searchBox.setVisible(tab != Tab.STEPS);
        searchBox.setResponder(val -> {
            searchQuery = val;
            collapsedSearchGroups.clear();
            scrollOffset = 0;
            scrollDisplay = 0;
            applyFilter();
        });

        computeListBounds();

        // Footer
        int btnH = theme.isRounded() ? 18 : 21;
        int footerY = panelB - btnH;
        int gapFooter = 4;

        Component resetLbl = text("defaults");
        int resetW = Math.max(64, font.width(resetLbl) + 14);
        resetBtn = addRenderableWidget(new FooterButton(panelL, footerY, resetW, btnH, theme, resetLbl, () -> {
            confirmResetInline = true;
            syncResetButtons();
        }));

        Component okResetLbl = text("reset_confirm");
        int okResetW = Math.max(64, font.width(okResetLbl) + 14);
        resetConfirmBtn = addRenderableWidget(new FooterButton(panelL, footerY, okResetW, btnH, theme, okResetLbl, () -> {
            slots.clear();
            slots.addAll(parent.catalog.defaults);
            padPages();
            useDefaults = true;
            confirmResetInline = false;
            slot = Math.clamp(slot, 0, slots.size() - 1);
            syncSlotWidgets();
            syncPageButtons();
        }));
        resetConfirmBtn.setPrimary(true);

        Component cancelLbl = Component.translatable("gui.yes_steve_model.config.cancel");
        int cancelMiniW = Math.max(48, font.width(cancelLbl) + 12);
        resetCancelBtn = addRenderableWidget(new FooterButton(panelL + okResetW + gapFooter, footerY, cancelMiniW, btnH, theme, cancelLbl, () -> {
            confirmResetInline = false;
            syncResetButtons();
        }));

        Component saveLbl = Component.translatable("gui.yes_steve_model.config.save");
        int btnW = Math.max(64, Math.max(font.width(saveLbl), font.width(cancelLbl)) + 16);
        saveBtn = addRenderableWidget(new FooterButton(panelR - btnW, footerY, btnW, btnH, theme, saveLbl, this::saveAndExit));
        saveBtn.setPrimary(true);
        cancelBtn = addRenderableWidget(new FooterButton(saveBtn.getX() - btnW - gapFooter, footerY, btnW, btnH, theme, cancelLbl, this::requestExit));
        if (!canSave() && isDirty()) saveBtn.setTooltip(Tooltip.create(text("save_unavailable")));
        for (var button : List.of(pagePrevBtn, pageNextBtn, pageAddBtn, pageDelBtn, clearSlotBtn)) {
            button.setFlat(true);
        }

        syncSlotWidgets();
        syncPageButtons();
        applyFilter();

        if (confirmDiscardModal) buildDiscardModal();
    }

    private void computeListBounds() {
        listT = (tab == Tab.STEPS ? tabsB : searchBox.getBottom()) + 4;
        listB = bodyB;
    }

    private void buildDiscardModal() {
        for (var child : List.copyOf(children())) {
            if (child instanceof AbstractWidget w) {
                w.active = false;
                w.setFocused(false);
            }
        }
        clearFocus();

        modalW = Math.min(frame.width() - 32, 300);
        int detailLines = Math.max(1, font.split(text("discard_detail"), modalW - 24).size());
        modalH = 66 + detailLines * (font.lineHeight + 2);
        modalX = frame.left() + (frame.width() - modalW) / 2;
        modalY = Math.max(8, Math.min(height - modalH - 8, frame.top() + (frame.height() - modalH) / 2));

        int bh = 18;
        int by = modalY + modalH - 26;
        int rx = modalX + modalW - 12;

        Component discardLbl = text("discard_confirm");
        int discardW = Math.max(58, font.width(discardLbl) + 14);
        var discard = new FooterButton(rx - discardW, by, discardW, bh, theme, discardLbl, this::leaveToParent);
        modalButtons.add(discard);
        addWidget(discard);
        rx -= discardW + 4;

        if (canSave()) {
            Component saveLbl = text("save_and_exit");
            int saveW = Math.max(68, font.width(saveLbl) + 14);
            var saveExit = new FooterButton(rx - saveW, by, saveW, bh, theme, saveLbl, () -> {
                saveWheelNow();
                leaveToParent();
            });
            saveExit.setPrimary(true);
            modalButtons.add(saveExit);
            addWidget(saveExit);
            rx -= saveW + 4;
        }

        Component cancelLbl = Component.translatable("gui.yes_steve_model.config.cancel");
        int cancelW = Math.max(52, font.width(cancelLbl) + 14);
        var cancel = new FooterButton(rx - cancelW, by, cancelW, bh, theme, cancelLbl, () -> {
            confirmDiscardModal = false;
            init();
        });
        modalButtons.add(cancel);
        addWidget(cancel);
        setFocused(cancel);
    }

    // ------------------------------------------------------------------ list geometry & scrolling

    private static final int CONTROL_HEIGHT = 22;
    private static final int TOGGLE_WIDTH = 38;
    private static final int ON_OFF_WIDTH = 26;
    private static final int ADD_WIDTH = 44;

    private int listContentW() { return (paneR - paneL) - (maxScroll > 0 ? 6 : 0); }

    private int controlTextX() {
        return paneL + (paneR - paneL < 200 ? 20 : 28);
    }

    private int controlRowHeight(ControlRow row) {
        if (row instanceof GroupHeader) return 24;
        return row == expandedRange ? 46 : CONTROL_HEIGHT;
    }

    private void revealRows(int top, int height) {
        int viewHeight = listB - listT;
        int minOffset = Math.max(0, top + height - viewHeight);
        scrollOffset = Math.clamp(scrollDisplay, Math.min(top, minOffset), Math.min(maxScroll, top));
    }

    private int actionColumns() { return (paneR - paneL) >= 240 ? 2 : 1; }

    private int totalContentHeight() {
        return switch (tab) {
            case ACTIONS -> {
                int cols = actionColumns();
                int rows = (filteredActions.size() + cols - 1) / cols;
                yield rows == 0 ? 0 : rows * 24 - 2;
            }
            case CONTROLS -> {
                int h = 0;
                for (var row : controlRows) h += controlRowHeight(row);
                yield h;
            }
            case STEPS -> (current().steps().size() * 24) + 28;
        };
    }

    private void recomputeMaxScroll() {
        int viewH = Math.max(1, listB - listT);
        maxScroll = Math.max(0, totalContentHeight() - viewH);
        scrollOffset = Math.clamp(scrollOffset, 0, maxScroll);
        scrollDisplay = Math.clamp(scrollDisplay, 0, maxScroll);
    }

    // ------------------------------------------------------------------ exit & save

    private void requestExit() {
        if (isDirty()) {
            confirmDiscardModal = true;
            confirmResetInline = false;
            init();
        } else {
            leaveToParent();
        }
    }

    void handleEscape() {
        if (confirmDiscardModal) {
            confirmDiscardModal = false;
            init();
            return;
        }
        if (confirmResetInline) {
            confirmResetInline = false;
            syncResetButtons();
            return;
        }
        requestExit();
    }

    @Override
    public void onClose() { requestExit(); }

    private void leaveToParent() { minecraft.gui.setScreen(parent); }

    private void saveWheelNow() {
        if (!canSave()) return;
        ClientOnlySelection.saveWheel(parent.executor.context, parent.executor.modelId, useDefaults ? null : slots);
        ClientOnlySelection.flush();
    }

    private void saveAndExit() {
        if (isDirty()) {
            if (!canSave()) return;
            saveWheelNow();
        }
        leaveToParent();
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (confirmDiscardModal) {
            if (event.isEscape()) {
                confirmDiscardModal = false;
                init();
                return true;
            }
            return super.keyPressed(event);
        }
        if (typing()) {
            if (event.isEscape()) {
                unfocus();
                return true;
            }
            if (event.isConfirmation() && getFocused() == searchBox && tab == Tab.ACTIONS && !filteredActions.isEmpty()) {
                toggleBindAction(filteredActions.getFirst().action);
                return true;
            }
            return super.keyPressed(event);
        }
        if (event.isEscape()) {
            handleEscape();
            return true;
        }
        if (event.key() >= InputConstants.KEY_1 && event.key() <= InputConstants.KEY_8) {
            int target = (slot / WheelLayout.SLOTS) * WheelLayout.SLOTS + (event.key() - InputConstants.KEY_1);
            if (target < slots.size()) {
                selectSlot(target);
                clickSound();
            }
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();
        int btn = event.button();

        if (confirmDiscardModal) return super.mouseClicked(event, doubleClick);

        if (confirmResetInline && !resetConfirmBtn.isMouseOver(mx, my) && !resetCancelBtn.isMouseOver(mx, my)) {
            confirmResetInline = false;
            syncResetButtons();
        }

        if (super.mouseClicked(event, doubleClick)) return true;
        if (typing()) clearFocus();

        // 1. Wheel sector click / drag-to-swap / right-click clear
        int hitSector = wheel.sector(mx, my);
        if (hitSector >= 0) {
            int target = (slot / WheelLayout.SLOTS) * WheelLayout.SLOTS + hitSector;
            if (target < slots.size()) {
                if (btn == InputConstants.MOUSE_BUTTON_RIGHT) {
                    if (!slots.get(target).equals(WheelPreset.EMPTY)) {
                        slots.set(target, WheelPreset.EMPTY);
                        useDefaults = false;
                        if (target == slot) syncSlotWidgets();
                        clickSound();
                    }
                    return true;
                }
                if (btn == InputConstants.MOUSE_BUTTON_LEFT) {
                    dragStartSector = hitSector;
                    dragStartX = mx;
                    dragStartY = my;
                    draggingSector = false;
                    return true;
                }
            }
        }

        if (btn != InputConstants.MOUSE_BUTTON_LEFT) return false;

        // 2. Clear the bound action
        if (current().action() != null && actionClearSize > 0
                && mx >= actionClearX && mx < actionClearX + actionClearSize
                && my >= actionClearY && my < actionClearY + actionClearSize) {
            updateSlot(new WheelPreset(current().name(), current().steps(), null));
            clickSound();
            return true;
        }

        // 3. Horizontal Tabs
        if (showTabBar() && my >= tabsT && my < tabsB && mx >= paneL && mx < paneR) {
            switchTab(mx < tabLeft(1) ? Tab.ACTIONS : mx < tabLeft(2) ? Tab.CONTROLS : Tab.STEPS);
            clickSound();
            return true;
        }

        // 4. Scrollbar
        if (maxScroll > 0 && mx >= paneR - 5 && mx <= paneR && my >= listT && my < listB) {
            draggingScrollbar = true;
            updateScrollFromMouse(my);
            return true;
        }

        // 5. Scrollable list content
        if (mx >= paneL && mx < paneL + listContentW() && my >= listT && my < listB) {
            return handleListClick(mx, my - listT + Math.round(scrollDisplay));
        }

        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (confirmDiscardModal) return super.mouseDragged(event, dx, dy);
        if (draggingScrollbar) {
            updateScrollFromMouse(event.y());
            return true;
        }
        if (draggingRangeSlider && expandedRange != null) {
            updateRangeFromMouse(event.x());
            return true;
        }
        if (dragStartSector >= 0) {
            if (!draggingSector && Math.hypot(event.x() - dragStartX, event.y() - dragStartY) >= 6.0) {
                draggingSector = true;
            }
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (confirmDiscardModal) return super.mouseReleased(event);
        if (draggingScrollbar) { draggingScrollbar = false; return true; }
        if (draggingRangeSlider) { draggingRangeSlider = false; return true; }
        if (dragStartSector >= 0) {
            int pageBase = (slot / WheelLayout.SLOTS) * WheelLayout.SLOTS;
            int fromSlot = pageBase + dragStartSector;
            int dropSector = wheel.sector(event.x(), event.y());
            if (draggingSector && dropSector >= 0 && dropSector != dragStartSector) {
                int toSlot = pageBase + dropSector;
                if (fromSlot < slots.size() && toSlot < slots.size()) {
                    Collections.swap(slots, fromSlot, toSlot);
                    useDefaults = false;
                    selectSlot(toSlot);
                    clickSound();
                }
            } else if (!draggingSector && fromSlot < slots.size()) {
                selectSlot(fromSlot);
                clickSound();
            }
            dragStartSector = -1;
            draggingSector = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (confirmDiscardModal || vertical == 0) return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
        if (mouseX >= stageL && mouseX < stageR && mouseY >= bodyT && mouseY < bodyB) {
            turnPage(vertical > 0 ? -1 : 1);
            return true;
        }
        if (mouseX >= paneL && mouseX < paneR && mouseY >= listT && mouseY < listB && maxScroll > 0) {
            scrollOffset = Math.clamp(scrollOffset - vertical * 20, 0, maxScroll);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    private void updateScrollFromMouse(double mouseY) {
        double t = Math.clamp((mouseY - listT) / Math.max(1, listB - listT), 0.0, 1.0);
        scrollOffset = t * maxScroll;
        scrollDisplay = (float) scrollOffset;
    }

    private void updateRangeFromMouse(double mouseX) {
        if (expandedRange == null) return;
        int trackL = controlTextX() + 2;
        int trackR = paneL + listContentW() - ADD_WIDTH - 14;
        double t = Math.clamp((mouseX - trackL) / Math.max(1, trackR - trackL), 0.0, 1.0);
        RangeConfig r = expandedRange.range();
        expandedRangeValue = WheelCatalog.snap(r, r.getMin() + t * (r.getMax() - r.getMin()));
    }

    private boolean handleListClick(double mx, double contentY) {
        int contentW = listContentW();
        if (tab == Tab.ACTIONS) {
            int cols = actionColumns();
            int gap = 4;
            int cellW = (contentW - gap * (cols - 1)) / cols;
            int row = (int) (contentY / 24);
            if (row < 0 || (contentY % 24) > 22) return false;
            int col = cols == 1 ? 0 : (mx - paneL < cellW ? 0 : (mx - paneL >= cellW + gap ? 1 : -1));
            if (col < 0) return false;
            int idx = row * cols + col;
            if (idx >= 0 && idx < filteredActions.size()) {
                toggleBindAction(filteredActions.get(idx).action);
                return true;
            }
            return false;
        }

        if (tab == Tab.CONTROLS) {
            int top = 0;
            for (var row : controlRows) {
                int height = controlRowHeight(row);
                if (contentY < top + height) {
                    return clickControlRow(row, top, mx, contentY - top);
                }
                top += height;
            }
            return false;
        }

        // Tab.STEPS
        var steps = current().steps();
        int idx = (int) (contentY / 24);
        if (idx >= 0 && idx < steps.size() && (contentY % 24) <= 22) {
            int right = paneL + contentW - 4;
            int delX = right - 18;
            int downX = delX - 18;
            int upX = downX - 18;
            if (mx >= delX && mx < delX + 18) {
                var next = new ArrayList<>(steps);
                next.remove(idx);
                updateSlot(new WheelPreset(current().name(), next, current().action()));
                clickSound();
                return true;
            }
            if (mx >= downX && mx < downX + 18 && idx + 1 < steps.size()) {
                var next = new ArrayList<>(steps);
                Collections.swap(next, idx, idx + 1);
                updateSlot(new WheelPreset(current().name(), next, current().action()));
                clickSound();
                return true;
            }
            if (mx >= upX && mx < upX + 18 && idx > 0) {
                var next = new ArrayList<>(steps);
                Collections.swap(next, idx, idx - 1);
                updateSlot(new WheelPreset(current().name(), next, current().action()));
                clickSound();
                return true;
            }
        }
        return false;
    }

    private boolean clickControlRow(ControlRow row, int top, double mx, double localY) {
        int right = paneL + listContentW() - 4;
        switch (row) {
            case GroupHeader header -> toggleGroup(header, top);
            case ToggleControl toggle -> {
                WheelPreset.Op op = WheelPreset.Op.TOGGLE;
                if (mx >= right - ON_OFF_WIDTH) op = WheelPreset.Op.OFF;
                else if (mx >= right - 2 * ON_OFF_WIDTH) op = WheelPreset.Op.ON;
                var step = toggle.steps().get(op);
                if (step == null) return false;
                appendStep(step);
            }
            case RadioControl radio -> appendStep(radio.step());
            case RangeControl range -> {
                if (expandedRange != range) {
                    expandedRange = range;
                    expandedRangeValue = WheelCatalog.snap(range.range(), range.baseStep().value());
                    recomputeMaxScroll();
                    int newTop = 0;
                    for (var other : controlRows) {
                        if (other == range) break;
                        newTop += controlRowHeight(other);
                    }
                    revealRows(newTop, controlRowHeight(range));
                    clickSound();
                } else if (localY < CONTROL_HEIGHT) {
                    expandedRange = null;
                    recomputeMaxScroll();
                    clickSound();
                } else if (mx >= right - ADD_WIDTH) {
                    var step = range.baseStep();
                    expandedRange = null;
                    appendStep(new WheelPreset.Step(step.group(), step.control(), step.op(), step.choice(), expandedRangeValue));
                } else {
                    draggingRangeSlider = true;
                    updateRangeFromMouse(mx);
                }
            }
        }
        return true;
    }

    private void toggleBindAction(WheelPreset.Action action) {
        WheelPreset.Action next = action.equals(current().action()) ? null : action;
        updateSlot(new WheelPreset(current().name(), current().steps(), next));
        clickSound();
    }

    private void appendStep(WheelPreset.Step step) {
        var next = new ArrayList<>(current().steps());
        next.add(step);
        updateSlot(new WheelPreset(current().name(), next, current().action()));
        clickSound();
    }

    // ------------------------------------------------------------------ rendering (matches OptionScreen & ModelSettingsScreen)

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        extractBlurredBackground(graphics);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        long now = System.nanoTime();
        if (lastFrameNanos == 0L) lastFrameNanos = now;
        float dt = Math.min(0.1F, (now - lastFrameNanos) / 1.0e9F);
        lastFrameNanos = now;

        float lerp = 1.0F - (float) Math.exp(-dt * 18.0F);
        scrollDisplay += (scrollOffset - scrollDisplay) * lerp;
        if (Math.abs(scrollOffset - scrollDisplay) < 0.5F) scrollDisplay = (float) scrollOffset;

        int mx = confirmDiscardModal ? -1000 : g.mouseX();
        int my = confirmDiscardModal ? -1000 : g.mouseY();
        boolean rounded = theme.isRounded();

        g.enableScissor(frame.left(), frame.top(), frame.right(), frame.bottom());
        int cardHeight = bodyB + 4 - panelT;
        theme.drawPanelCard(g, stageL, panelT, stageR - stageL, cardHeight);
        theme.drawPanelCard(g, paneL - 6, panelT, paneR - paneL + 12, cardHeight);
        drawWheelTitle(g);
        drawWheelCanvas(g, mx, my, dt);
        drawSlotSummary(g, mx, my);
        if (showTabBar()) drawTabs(g, mx, my);
        drawListArea(g, mx, my);
        super.extractRenderState(g);
        if (searchBox.isVisible() && searchBox.getValue().isEmpty() && !searchBox.isFocused()) {
            WhiteRoundedUi.drawSearchHint(g, font, searchBox, searchBox.getMessage(), theme.muted());
        }

        g.disableScissor();

        // Discard confirmation modal on top stratum
        if (confirmDiscardModal) {
            g.nextStratum();
            g.fill(0, 0, width, height, rounded ? WhiteRoundedUi.MODERN_BACKDROP : 0x99000000);
            if (rounded) {
                WhiteRoundedUi.drawCard(g, modalX, modalY, modalW, modalH, 10.0F, 3, theme.popup() | 0xFF000000, theme.edge());
            } else {
                g.fill(modalX, modalY, modalX + modalW, modalY + modalH, theme.popup());
                g.outline(modalX, modalY, modalW, modalH, theme.edge());
            }
            g.text(font, text("discard_question"), modalX + 12, modalY + 11, theme.ink(), false);
            int ly = modalY + 26;
            for (var line : font.split(text("discard_detail"), modalW - 24)) {
                g.text(font, line, modalX + 12, ly, theme.muted(), false);
                ly += font.lineHeight + 2;
            }
            for (var b : modalButtons) b.extractRenderState(g);
        }
    }

    private void drawWheelTitle(GuiGraphicsExtractor g) {
        int right = stageR - 8;
        int centerY = bodyT + 9;
        Component hint = text("key_hint");
        if (isDirty()) {
            String status = WhiteRoundedUi.fitText(font, text("unsaved").getString(), right - stageL - 32);
            right -= font.width(status);
            g.text(font, status, right, centerY - 4, theme.accent(), !theme.isRounded());
            right -= 8;
        }
        if (right - stageL >= 32 + font.width(title) + font.width(hint)) {
            right -= font.width(hint);
            g.text(font, hint, right, centerY - 4, theme.muted(), !theme.isRounded());
            right -= 8;
        }
        theme.drawInlineTitle(g, font, UiIcon.SMILE, title, stageL + 6, centerY, right);
    }

    private void drawWheelCanvas(GuiGraphicsExtractor g, int mx, int my, float dt) {
        boolean rounded = theme.isRounded();
        int page = slot / WheelLayout.SLOTS;
        int pages = WheelLayout.pages(slots.size());
        int hoveredSector = wheel.sector(mx, my);
        int selectedSector = slot % WheelLayout.SLOTS;

        for (int i = 0; i < WheelLayout.SLOTS; i++) {
            int idx = page * WheelLayout.SLOTS + i;
            WheelPreset p = idx < slots.size() ? slots.get(idx) : WheelPreset.EMPTY;
            boolean isSelected = i == selectedSector;
            boolean isHovered = i == hoveredSector;
            boolean isDragSource = draggingSector && i == dragStartSector;
            boolean isDragTarget = draggingSector && isHovered && i != dragStartSector;

            float targetAnim = (isSelected || isHovered || isDragTarget) ? 1.0F : 0.0F;
            sectorHover[i] += (targetAnim - sectorHover[i]) * Math.min(1.0F, dt * 16.0F);

            float outerR = wheel.radius() + sectorHover[i] * 2.5F;
            float innerR = wheel.hubRadius() + 1.5F;
            float start = (float) (i * WheelLayout.ANGLE + 0.018);
            float end = (float) ((i + 1) * WheelLayout.ANGLE - 0.018);

            boolean empty = p.empty();
            boolean invalid = !empty && !parent.catalog.valid(p);

            int fill;
            int rim;
            if (isDragTarget) {
                fill = theme.selected();
                rim = theme.accent();
            } else if (isDragSource) {
                fill = theme.toolbar();
                rim = theme.softEdge();
            } else {
                fill = isSelected ? theme.selected()
                        : isHovered ? theme.cell(false, true)
                        : empty ? theme.toolbar() : theme.cell();
                rim = isSelected ? theme.accent()
                        : isHovered ? theme.edge()
                        : empty ? theme.softEdge() : theme.edge();
            }

            Pie.draw(g, wheel.x(), wheel.y(), innerR, outerR, start, end, fill);
            Pie.draw(g, wheel.x(), wheel.y(), outerR - (isSelected || isDragTarget ? 2.4F : isHovered ? 1.6F : 1.0F), outerR, start, end, rim);

            double angle = (i + 0.5) * WheelLayout.ANGLE;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            String num = Integer.toString(i + 1);
            int numCol = isSelected ? onSelectedInk() : isHovered ? theme.ink() : empty ? theme.disabledInk() : theme.muted();

            if (!empty && wheel.radius() >= 42) {
                int nx = (int) Math.round(wheel.x() + cos * outerR * 0.40);
                int ny = (int) Math.round(wheel.y() + sin * outerR * 0.40);
                g.text(font, num, nx - font.width(num) / 2, ny - 4, numCol, !rounded);

                String rawName = parent.catalog.label(p);
                int maxW = Math.max(18, (int) (outerR * 0.48F));
                WheelLabel fitted = WheelLabel.fit(font, rawName, maxW, outerR >= 58 ? 2 : 1);
                int lx = (int) Math.round(wheel.x() + cos * outerR * 0.72);
                int ly = (int) Math.round(wheel.y() + sin * outerR * 0.72);
                int lineY = ly - (fitted.lines().size() * font.lineHeight) / 2;
                int lblCol = invalid ? dangerColor() : isSelected ? onSelectedInk() : theme.ink();
                for (FormattedCharSequence line : fitted.lines()) {
                    g.text(font, line, lx - font.width(line) / 2, lineY, lblCol, !rounded);
                    lineY += font.lineHeight;
                }
            } else {
                int nx = (int) Math.round(wheel.x() + cos * outerR * 0.64);
                int ny = (int) Math.round(wheel.y() + sin * outerR * 0.64);
                g.text(font, num, nx - font.width(num) / 2, ny - 4, numCol, !rounded);
            }

            if (invalid) {
                float dotR = outerR - 6.0F;
                Pie.draw(g, wheel.x() + (float) (cos * dotR), wheel.y() + (float) (sin * dotR), 0, 2.2F, 0, Pie.tau, dangerColor());
            }

            if (isHovered && !draggingSector) {
                String label = empty && p.name().isBlank() ? text("empty_slot").getString() : parent.catalog.label(p);
                Component tip = text("slot_label", i + 1, label);
                if (invalid) tip = tip.copy().append("\n").append(text("invalid"));
                g.setTooltipForNextFrame(font, font.split(tip, 180), mx, my);
            }
        }

        // Center hub (matches ExpressionWheelSkin.hub)
        Pie.draw(g, wheel.x(), wheel.y(), 0, wheel.hubRadius(), 0, Pie.tau, theme.surface());
        Pie.draw(g, wheel.x(), wheel.y(), wheel.hubRadius() - 1.3F, wheel.hubRadius(), 0, Pie.tau, theme.edge());
        String hubText = "#" + (selectedSector + 1);
        g.text(font, hubText, wheel.x() - font.width(hubText) / 2, wheel.y() - 4, theme.ink(), !rounded);

        // Page indicator centered between ‹ and ›
        String pageStr = (page + 1) + " / " + pages;
        int midL = pagePrevBtn.getRight();
        int midR = pageNextBtn.getX();
        g.text(font, pageStr, midL + (midR - midL - font.width(pageStr)) / 2, pagerY + (pagerH - 8) / 2, theme.muted(), false);
    }

    private void drawSlotSummary(GuiGraphicsExtractor g, int mx, int my) {
        Component slotLabel = text("slot", (slot % WheelLayout.SLOTS) + 1);
        int y = bodyT + 5;
        g.text(font, slotLabel, paneL, y, theme.ink(), false);
        int actionX = paneL + font.width(slotLabel) + 10;
        int available = clearSlotBtn.getX() - actionX - 2;
        var action = current().action();
        if (action != null) {
            var preset = new WheelPreset("", List.of(), action);
            String name = WheelLabel.normalize(parent.catalog.label(preset));
            actionClearSize = 16;
            int ink = parent.catalog.valid(preset) ? theme.muted() : dangerColor();
            UiIcon.PLAY.draw(g, actionX, y - 1, 10, ink);
            String fitted = WhiteRoundedUi.fitText(font, name, available - actionClearSize - 12);
            g.text(font, fitted, actionX + 12, y, ink, false);
            actionClearX = actionX + 12 + font.width(fitted);
            actionClearY = y - 4;
            boolean hover = mx >= actionClearX && mx < actionClearX + actionClearSize
                    && my >= actionClearY && my < actionClearY + actionClearSize;
            UiIcon.CLOSE.draw(g, actionClearX + 2, actionClearY + 2, 12, hover ? dangerColor() : theme.muted());
        } else {
            actionClearSize = 0;
            g.text(font, WhiteRoundedUi.fitText(font, text("no_action_short").getString(), available), actionX, y, theme.muted(), false);
        }
        g.text(font, text("name_label"), paneL, nameBox.getY() + 5, theme.muted(), false);
    }

    private int tabLeft(int index) {
        return paneL + index * (paneR - paneL) / 3;
    }

    private void drawTabs(GuiGraphicsExtractor g, int mx, int my) {
        int stepCount = current().steps().size();
        for (var section : Tab.values()) {
            int left = tabLeft(section.ordinal());
            int right = tabLeft(section.ordinal() + 1);
            boolean selected = tab == section;
            boolean hover = mx >= left && mx < right && my >= tabsT && my < tabsB;
            String title = switch (section) {
                case ACTIONS -> text("action_label").getString();
                case CONTROLS -> text("steps_section").getString();
                case STEPS -> text("on_release").getString() + (stepCount > 0 ? " (" + stepCount + ")" : "");
            };
            String label = WhiteRoundedUi.fitText(font, title, right - left - 4);
            int labelWidth = font.width(label);
            int x = left + (right - left - labelWidth) / 2;
            int y = tabsT + (tabsB - tabsT - 10) / 2;
            if (selected || hover) fillCell(g, left + 1, tabsT, right - left - 2, tabsB - tabsT, theme.cell(selected, hover));
            int ink = selected && theme.isRounded() ? WhiteRoundedUi.MODERN_ACCENT_BLUE : selected || hover ? theme.ink() : theme.muted();
            g.text(font, label, x, y, ink, !theme.isRounded());
            if (theme.isRounded()) {
                var bar = tabBars.computeIfAbsent(section, key -> new WhiteRoundedUi.SelectionBar());
                bar.drawHorizontal(g, x - 2, tabsB, labelWidth + 4, selected, hover);
            } else if (selected || hover) {
                g.fill(x - 2, tabsB - 2, x + labelWidth + 2, tabsB, selected ? theme.accent() : theme.edge());
            }
        }
    }

    private void drawListArea(GuiGraphicsExtractor g, int mx, int my) {
        int contentW = listContentW();
        g.enableScissor(paneL, listT, paneR, listB);

        int yOff = listT - Math.round(scrollDisplay);
        if (tab == Tab.ACTIONS) drawActionsGrid(g, mx, my, yOff, contentW);
        else if (tab == Tab.CONTROLS) drawControlsList(g, mx, my, yOff, contentW);
        else drawStepsPipeline(g, mx, my, yOff, contentW);

        g.disableScissor();

        if (maxScroll > 0) {
            boolean rounded = theme.isRounded();
            int trackX = paneR - (rounded ? 3 : 1);
            int trackTop = listT + 1;
            int trackH = Math.max(1, (listB - 1) - trackTop);
            int thumbH = Math.max(16, trackH * (listB - listT) / (maxScroll + listB - listT));
            int thumbY = trackTop + (int) ((trackH - thumbH) * scrollDisplay / Math.max(1, maxScroll));
            int thumbColor = draggingScrollbar ? theme.accent() : (rounded ? WhiteRoundedUi.MODERN_OUTLINE_STRONG : theme.muted());
            if (rounded) RoundedRect.pill(g, trackX, thumbY, 3.0F, thumbH, thumbColor);
            else g.fill(trackX, thumbY, trackX + 1, thumbY + thumbH, thumbColor);
        }
    }

    private void fillCell(GuiGraphicsExtractor g, int x, int y, int width, int height, int color) {
        if (theme.isRounded()) RoundedRect.fill(g, x, y, width, height, 5, color);
        else g.fill(x, y, x + width, y + height, color);
    }

    private void drawActionsGrid(GuiGraphicsExtractor g, int mx, int my, int startY, int contentW) {
        if (filteredActions.isEmpty()) {
            Component msg = text(allActions.isEmpty() ? "no_actions" : "no_matches");
            g.text(font, msg, paneL + (contentW - font.width(msg)) / 2, listT + 16, theme.muted(), false);
            return;
        }
        int cols = actionColumns();
        int gap = 4;
        int cellW = (contentW - gap * (cols - 1)) / cols;
        var bound = current().action();

        for (int i = 0; i < filteredActions.size(); i++) {
            int row = i / cols;
            int col = i % cols;
            int cx = paneL + col * (cellW + gap);
            int cy = startY + row * 24;
            if (cy + 22 < listT || cy > listB) continue;

            var item = filteredActions.get(i);
            boolean selected = item.action.equals(bound);
            boolean hover = my >= listT && my < listB && mx >= cx && mx < cx + cellW && my >= cy && my < cy + 22;

            fillCell(g, cx, cy, cellW, 22, theme.cell(selected, hover));

            String fitted = WhiteRoundedUi.fitText(font, item.name, Math.max(10, cellW - (selected ? 22 : 12)));
            g.text(font, fitted, cx + 6, cy + 7, selected ? onSelectedInk() : theme.ink(), false);
            if (selected) UiIcon.CHECK.draw(g, cx + cellW - 13, cy + 5, 11, theme.accent());
        }
    }

    private void drawControlsList(GuiGraphicsExtractor g, int mx, int my, int startY, int contentW) {
        if (controlRows.isEmpty()) {
            Component msg = text(controlGroups.isEmpty() ? "no_config" : "no_matches");
            g.text(font, msg, paneL + (contentW - font.width(msg)) / 2, listT + 16, theme.muted(), false);
            return;
        }
        int y = startY;
        int right = paneL + contentW;
        boolean inList = my >= listT && my < listB && mx >= paneL && mx < right;
        for (var row : controlRows) {
            if (y >= listB) break;
            int height = controlRowHeight(row);
            if (y + height > listT) {
                boolean hover = inList && my >= y && my < y + height;
                if (hover || row == expandedRange || row instanceof GroupHeader) {
                    fillCell(g, paneL, y + 1, contentW, height - 2, theme.cell(false, hover));
                }
                switch (row) {
                    case GroupHeader header -> drawGroupHeader(g, header, y, right, hover, mx, my);
                    case RadioControl radio -> drawControlLabel(g, radio.label(), controlTextX(), y + 7, right - 6, hover, mx, my);
                    case ToggleControl toggle -> {
                        int onX = right - 4 - 2 * ON_OFF_WIDTH;
                        int toggleX = onX - TOGGLE_WIDTH;
                        drawControlLabel(g, toggle.label(), controlTextX(), y + 7, toggleX - 4, hover, mx, my);
                        drawToggleOption(g, toggleX, y, TOGGLE_WIDTH, "toggle", hover, mx);
                        drawToggleOption(g, onX, y, ON_OFF_WIDTH, "on", hover, mx);
                        drawToggleOption(g, onX + ON_OFF_WIDTH, y, ON_OFF_WIDTH, "off", hover, mx);
                    }
                    case RangeControl range -> drawRange(g, range, y, right, hover, mx, my);
                }
            }
            y += height;
        }
    }

    private void drawGroupHeader(GuiGraphicsExtractor g, GroupHeader header, int y, int right, boolean hover, int mx, int my) {
        int color = header.open() || hover ? theme.accent() : theme.muted();
        UiIcon arrow = header.open() ? UiIcon.CHEVRON_DOWN : UiIcon.CHEVRON_RIGHT;
        arrow.draw(g, paneL + 3, y + 6, 12, color);
        Component count = text("match_count", header.count());
        int countX = right - 6 - font.width(count);
        g.text(font, count, countX, y + 8, theme.muted(), false);
        drawControlLabel(g, header.name(), paneL + 18, y + 8, countX - 8, hover, mx, my);
    }

    private void drawControlLabel(GuiGraphicsExtractor g, String label, int x, int y, int right, boolean hover, int mx, int my) {
        String fitted = WhiteRoundedUi.fitText(font, label, right - x);
        g.text(font, fitted, x, y, theme.ink(), false);
        if (hover && mx < right && !fitted.equals(label)) {
            g.setTooltipForNextFrame(font, font.split(Component.literal(label), 180), mx, my);
        }
    }

    private void drawToggleOption(GuiGraphicsExtractor g, int x, int y, int width, String key, boolean hover, int mx) {
        boolean active = hover && mx >= x && mx < x + width;
        if (active) fillCell(g, x, y + 2, width, CONTROL_HEIGHT - 4, theme.selected());
        String label = WhiteRoundedUi.fitText(font, text(key).getString(), width - 2);
        g.text(font, label, x + (width - font.width(label)) / 2, y + 7, active ? onSelectedInk() : theme.muted(), false);
    }

    private void drawRange(GuiGraphicsExtractor g, RangeControl range, int y, int right, boolean hover, int mx, int my) {
        boolean expanded = range == expandedRange;
        RangeConfig config = range.range();
        String value = expanded ? decimal(expandedRangeValue) : decimal(config.getMin()) + "–" + decimal(config.getMax());
        String hint = WhiteRoundedUi.fitText(font, value, (right - paneL) / 2);
        int hintX = right - 6 - font.width(hint);
        drawControlLabel(g, range.label(), controlTextX(), y + 7, hintX - 8, hover && my < y + CONTROL_HEIGHT, mx, my);
        g.text(font, hint, hintX, y + 7, expanded ? theme.accent() : theme.muted(), false);
        if (!expanded) return;

        int trackL = controlTextX() + 2;
        int trackR = right - ADD_WIDTH - 14;
        int midY = y + 33;
        double span = config.getMax() - config.getMin();
        double fraction = span > 0 ? (expandedRangeValue - config.getMin()) / span : 0;
        if (theme.isRounded()) {
            WhiteRoundedUi.drawSlider(g, trackL, trackR, midY, fraction, draggingRangeSlider, true, 1.0F);
        } else {
            int thumb = trackL + (int) Math.round(Math.clamp(fraction, 0.0, 1.0) * (trackR - trackL));
            g.fill(trackL, midY - 1, trackR, midY + 1, theme.edge());
            g.fill(trackL, midY - 1, thumb, midY + 1, theme.accent());
            g.fill(thumb - 2, midY - 3, thumb + 2, midY + 3, theme.ink());
        }
        int addX = right - 4 - ADD_WIDTH;
        boolean addHover = hover && mx >= addX && my >= y + CONTROL_HEIGHT;
        fillCell(g, addX, midY - 8, ADD_WIDTH, 16, addHover ? theme.primary() : theme.selected());
        String add = WhiteRoundedUi.fitText(font, text("add_control").getString(), ADD_WIDTH - 4);
        g.text(font, add, addX + (ADD_WIDTH - font.width(add)) / 2, midY - 4, addHover ? theme.onPrimary() : onSelectedInk(), false);
    }

    private void drawStepsPipeline(GuiGraphicsExtractor g, int mx, int my, int startY, int contentW) {
        var steps = current().steps();
        int y = startY;
        if (steps.isEmpty()) {
            Component msg = text("empty_steps");
            g.text(font, msg, paneL + (contentW - font.width(msg)) / 2, listT + 16, theme.muted(), false);
            return;
        }
        boolean inList = my >= listT && my < listB;
        for (int i = 0; i < steps.size(); i++) {
            if (y + 22 >= listT && y <= listB) {
                var step = steps.get(i);
                boolean missing = parent.catalog.expression(step, false) == null;
                boolean hover = inList && mx >= paneL && mx < paneL + contentW && my >= y && my < y + 22;
                fillCell(g, paneL, y, contentW, 22, missing ? dangerFill() : theme.cell(false, hover));

                g.text(font, (i + 1) + ".", paneL + 6, y + 7, theme.muted(), false);
                Component title = stepTitle(step);
                int right = paneL + contentW - 4;
                int delX = right - 18;
                int downX = delX - 18;
                int upX = downX - 18;

                String fitted = WhiteRoundedUi.fitText(font, title.getString(), Math.max(16, upX - (paneL + 22) - 4));
                g.text(font, fitted, paneL + 22, y + 7, missing ? dangerColor() : theme.ink(), false);

                drawStepIcon(g, upX, y + 2, UiIcon.UP, i > 0, false, mx, my, inList);
                drawStepIcon(g, downX, y + 2, UiIcon.DOWN, i + 1 < steps.size(), false, mx, my, inList);
                drawStepIcon(g, delX, y + 2, UiIcon.CLOSE, true, true, mx, my, inList);
            }
            y += 24;
        }

        if (y + 22 >= listT && y <= listB) {
            var act = current().action();
            g.fill(paneL, y, paneL + contentW, y + 1, theme.softEdge());
            String label = act == null
                    ? text("action_label").getString() + " · " + text("no_action_short").getString()
                    : WheelLabel.normalize(parent.catalog.label(new WheelPreset("", List.of(), act)));
            int inset = act == null ? 6 : 18;
            if (act != null) UiIcon.PLAY.draw(g, paneL + 6, y + 6, 10, theme.accent());
            g.text(font, WhiteRoundedUi.fitText(font, label, contentW - inset - 6), paneL + inset, y + 7, act == null ? theme.muted() : theme.accent(), false);
        }
    }

    private void drawStepIcon(GuiGraphicsExtractor g, int x, int y, UiIcon icon, boolean enabled, boolean danger, int mx, int my, boolean inList) {
        boolean hover = enabled && inList && mx >= x && mx < x + 18 && my >= y && my < y + 18;
        if (hover) fillCell(g, x, y, 18, 18, danger ? dangerFill() : theme.selected());
        int col = !enabled ? theme.disabledInk() : danger ? (hover ? dangerColor() : theme.muted()) : (hover ? theme.accent() : theme.ink());
        icon.draw(g, x + 3, y + 3, 12, col);
    }

    private Component stepTitle(WheelPreset.Step step) {
        var control = parent.catalog.resolve(step);
        if (control == null) return text("missing_step");
        if (step.op() == WheelPreset.Op.RANGE) return text("choice", control.label(), decimal(step.value()));
        return stepLabels.getOrDefault(step, text("missing_step"));
    }

    private static String decimal(double v) {
        return BigDecimal.valueOf(v).stripTrailingZeros().toPlainString();
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
