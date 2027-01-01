package com.elfmcys.yesstevemodel.client.wheel;

import com.elfmcys.yesstevemodel.gui.UiIcon;
import com.elfmcys.yesstevemodel.client.ClientOnlySelection;
import com.elfmcys.yesstevemodel.client.event.AnimationLockEvent;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.DefaultUiTheme;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.*;
import java.util.function.Supplier;

final class WheelScreen extends Screen {
    final WheelActionExecutor executor;
    final WheelCatalog catalog;
    final boolean quick;
    private record Place(String category, int page) {}
    private final Deque<Place> back = new ArrayDeque<>();
    private String category = "";
    private final long opened = System.nanoTime();
    private int page;
    private WheelLayout layout;
    private Button lock;
    private static final Component CANCEL = Component.translatable("gui.cancel");
    private List<WheelPreset> slots;
    private final String[] labels = new String[8], headerLabels = new String[8];
    private final WheelLabel[] sectorLabels = new WheelLabel[8];
    private final boolean[] enabled = new boolean[8];
    ClassicActionConfigPanel panel;
    private int gearFocus = -1;
    private boolean swallowRelease;

    static Component text(String key, Object... args) { return Component.translatable("gui.yes_steve_model.wheel." + key, args); }
    WheelScreen(WheelActionExecutor executor, boolean quick, String initialCategory) {
        super(text(quick ? "quick" : "title"));
        this.executor = executor; catalog = executor.catalog; this.quick = quick;
        if (!initialCategory.isEmpty()) { back.push(new Place("", 0)); category = initialCategory; }
    }
    List<WheelPreset> currentSlots() {
        var saved = ClientOnlySelection.wheel(executor.modelId);
        return saved == null ? catalog.defaults : saved;
    }
    @Override protected void init() {
        clearWidgets();
        layout = WheelLayout.fit(width, height, quick);
        if (panel != null) { panel.attach(layout); return; }
        slots = currentSlots();
        page = Math.clamp(page, 0, WheelLayout.pages(count()) - 1);
        refreshLabels();
        if (quick) return;
        int left = layout.x() - layout.radius(), span = layout.radius() * 2;
        int footer = layout.y() + layout.radius() + 3, header = layout.y() - layout.radius() - 30;
        if (WheelLayout.pages(count()) > 1) {
            addRenderableWidget(ExpressionWheelSkin.button(left, header, 20, Component.translatable("gui.yes_steve_model.pre_page"),
                    () -> turn(-1), false, UiIcon.CHEVRON_LEFT)).active = page > 0;
            addRenderableWidget(ExpressionWheelSkin.button(left + span - 20, header, 20, Component.translatable("gui.yes_steve_model.next_page"),
                    () -> turn(1), false, UiIcon.CHEVRON_RIGHT)).active = page + 1 < WheelLayout.pages(count());
        }
        int half = (span - 3) / 2;
        if (!back.isEmpty()) button(left, footer, half, Component.translatable("gui.yes_steve_model.model.return"), this::previous);
        button(back.isEmpty() ? left : left + half + 3, footer, back.isEmpty() ? span : half, text("edit"), () -> RouletteSessionController.showChild(new WheelEditor(this)));
        var lockTitle = text(AnimationLockEvent.isLocked() ? "locked" : "free");
        Runnable toggle = () -> { AnimationLockEvent.toggleLock(); init(); };
        int hub = (int)Math.ceil(layout.hubRadius());
        lock = addRenderableWidget(new Button(layout.x() - hub, layout.y() - hub, hub * 2, hub * 2, lockTitle, ignored -> toggle.run(), Supplier::get) {
            @Override public boolean isMouseOver(double mouseX, double mouseY) { return isActive() && layout.inHub(mouseX, mouseY); }
            @Override protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
                isHovered = isMouseOver(mouseX, mouseY);
            }
        });
        lock.setTooltip(Tooltip.create(Component.translatable("gui.yes_steve_model.roulette." + (AnimationLockEvent.isLocked() ? "lock_on" : "lock_off"))));
    }
    private Button button(int x, int y, int width, Component title, Runnable action) {
        return addRenderableWidget(ExpressionWheelSkin.button(x, y, width, title, action, false));
    }
    private int count() { return quick ? slots.size() : catalog.entries(category).size(); }
    private void refreshLabels() {
        for (int slot = 0; slot < 8; slot++) {
            int index = page * 8 + slot;
            enabled[slot] = index < count();
            String name = "";
            if (enabled[slot]) {
                if (quick) { var preset = slots.get(index); name = catalog.label(preset); enabled[slot] = catalog.valid(preset); }
                else name = catalog.entries(category).get(index).name();
            }
            labels[slot] = WheelLabel.normalize(name);
            headerLabels[slot] = font.plainSubstrByWidth(labels[slot].replace('\n', ' '), layout.radius() * 2);
            sectorLabels[slot] = WheelLabel.fit(font, labels[slot], Math.max(10, (int)(layout.radius() * .44)), Math.clamp((int)(layout.radius() * .28) / font.lineHeight, 1, 3));
        }
    }
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}
    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        float partial = partialTick;
        float popupProgress = panel == null ? 0 : panel.progress();
        if (panel != null && panel.closing() && popupProgress == 0) finishPanel();
        float wheelOpacity = panel == null ? 1 : 1 - popupProgress * (panel.overlaps() ? 1 : .50f);
        if (wheelOpacity > .01f) drawWheel(graphics, mouseX, mouseY, partial, wheelOpacity);
        if (panel != null) panel.draw(graphics, mouseX, mouseY, partial, popupProgress);
    }
    private void drawWheel(GuiGraphics graphics, int mouseX, int mouseY, float partial, float opacity) {
        int centerX = layout.x(), centerY = layout.y(), selected = panel != null ? panel.sourceSlot : gearFocus >= 0 ? gearFocus : layout.sector(mouseX, mouseY);
        float progress = (float)Math.clamp((System.nanoTime() - opened) / 140_000_000d, 0, 1);
        float radius = layout.radius() * (1 - .10f * (1 - progress) * (1 - progress));
        double heading = panel != null || gearFocus >= 0 ? (selected + .5) * WheelLayout.ANGLE : Math.atan2(mouseY - centerY, mouseX - centerX);
        boolean focus = panel == null && (layout.inHub(mouseX, mouseY) || !quick && lock.isFocused() && minecraft.getLastInputType().isKeyboard());
        var theme = DefaultUiTheme.configured();
        boolean whiteRounded = theme.isRounded();
        ExpressionWheelSkin.hub(graphics, layout, theme, quick ? CANCEL : lock.getMessage(), heading, selected >= 0 && enabled[selected], focus, opacity);
        for (int slot = 0; slot < 8; slot++) {
            float start = (float)(slot * WheelLayout.ANGLE + .016), end = (float)((slot + 1) * WheelLayout.ANGLE - .016);
            boolean active = slot == selected && enabled[slot];
            int index = page * 8 + slot;
            boolean gear = !quick && index < count() && catalog.entries(category).get(index).group() != null;
            boolean gearSelected = active && (gearFocus >= 0 || layout.inner(mouseX, mouseY));
            ExpressionWheelSkin.sector(graphics, layout, theme, radius, start, end, enabled[slot], active, gear, gearSelected, opacity);
            double angle = (slot + .5) * WheelLayout.ANGLE;
            int labelX = centerX + (int)(Math.cos(angle) * radius * .74), labelY = centerY + (int)(Math.sin(angle) * radius * .74);
            var lines = sectorLabels[slot].lines();
            int lineY = labelY - lines.size() * font.lineHeight / 2;
            if (enabled[slot] && 15 + lines.size() * font.lineHeight <= radius * .40) {
                lineY += 7;
                ExpressionWheelSkin.slotIcon(graphics, labelX, lineY - 9, quick ? null : catalog.entries(category).get(index), quick && !slots.get(index).steps().isEmpty(), slot, opacity);
            }
            int labelColor = enabled[slot] ? theme.ink() : theme.muted();
            if (whiteRounded && active) labelColor = WhiteRoundedUi.color(WhiteRoundedUi.ON_PRIMARY_CONTAINER);
            for (var line : lines) {
                graphics.drawString(font, line, labelX - font.width(line) / 2, lineY, ClassicActionConfigPanel.fade(labelColor, opacity), !whiteRounded);
                lineY += font.lineHeight;
            }
            if (gear) {
                int gearInk = gearSelected ? theme.onPrimary() : theme.muted();
                int gearSize = Math.clamp((int) (radius * .18), 6, 12);
                int gearX = centerX + (int)(Math.cos(angle) * radius * .39) - gearSize / 2;
                int gearY = centerY + (int)(Math.sin(angle) * radius * .39) - gearSize / 2;
                UiIcon.SETTINGS.draw(graphics, gearX, gearY, gearSize, ClassicActionConfigPanel.fade(gearInk, opacity));
            }
        }
        String pageLabel = (page + 1) + " / " + WheelLayout.pages(count());
        int top = centerY - layout.radius();
        if (WheelLayout.pages(count()) > 1) {
            if (whiteRounded) {
                int pw = font.width(pageLabel) + 12;
                RoundedRect.pill(graphics, centerX - pw / 2.0F, top - 29, pw, 12.0F, ClassicActionConfigPanel.fade(theme.cell(), opacity));
                graphics.drawString(font, pageLabel, centerX - font.width(pageLabel) / 2, top - 27, ClassicActionConfigPanel.fade(ExpressionWheelSkin.accent(), opacity), false);
            } else {
                graphics.drawCenteredString(font, pageLabel, centerX, top - 26, ClassicActionConfigPanel.fade(ExpressionWheelSkin.accent(), opacity));
            }
        }
        boolean hovered = selected >= 0 && page * 8 + selected < count();
        String label = hovered ? headerLabels[selected] : category.isEmpty() ? getTitle().getString() : font.plainSubstrByWidth(WheelLabel.normalize(category).replace('\n', ' '), layout.radius() * 2);
        int half = Math.min(layout.radius() + 3, font.width(label) / 2 + 8);
        if (whiteRounded) {
            WhiteRoundedUi.drawCard(graphics, centerX - half, top - 16, half * 2, 14, 7.0F, 1,
                    ClassicActionConfigPanel.fade(theme.cell(), opacity),
                    ClassicActionConfigPanel.fade(WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE), opacity));
            graphics.drawString(font, label, centerX - font.width(label) / 2, top - 13, ClassicActionConfigPanel.fade(WhiteRoundedUi.color(WhiteRoundedUi.INK), opacity), false);
        } else {
            ExpressionWheelSkin.outerPlate(graphics, centerX - half, top - 16, centerX + half, top - 2, ClassicActionConfigPanel.fade(ExpressionWheelSkin.surface(), opacity));
            graphics.drawCenteredString(font, label, centerX, top - 13, ClassicActionConfigPanel.fade(theme.ink(), opacity));
        }
        if (!quick && panel == null) {
            super.render(graphics, mouseX, mouseY, partial);
        }
        if (panel == null && hovered) {
            var entry = quick ? null : catalog.entries(category).get(page * 8 + selected);
            String detail = entry == null ? "" : entry.configOnly() || entry.group() != null && layout.inner(mouseX, mouseY) ? text("configure_action").getString() : entry.description();
            if (quick && !enabled[selected] && !slots.get(page * 8 + selected).empty()) detail = text("invalid").getString();
            if (!detail.isBlank() || sectorLabels[selected].truncated()) graphics.renderTooltip(font, font.split(Component.literal(labels[selected] + (detail.isBlank() ? "" : "\n" + detail)), Math.min(220, width / 2)), mouseX, mouseY);
        }
    }
    WheelPreset pointedPreset() {
        var mouse = minecraft.mouseHandler;
        var window = minecraft.getWindow();
        int slot = layout.sector(mouse.xpos() * window.getGuiScaledWidth() / window.getScreenWidth(),
                mouse.ypos() * window.getGuiScaledHeight() / window.getScreenHeight());
        return slot >= 0 && enabled[slot] ? slots.get(page * 8 + slot) : null;
    }
    private void turn(int direction) { int next = Math.clamp(page + direction, 0, WheelLayout.pages(count()) - 1); if (next != page) { page = next; init(); } }
    private void previous() {
        if (!back.isEmpty()) { var place = back.pop(); category = place.category; page = place.page; }
        else { onClose(); return; }
        init();
    }
    private void settings(String id, int slot) {
        panel = new ClassicActionConfigPanel(this, id, slot);
        gearFocus = slot;
        attachPanel();
    }
    void panelWidget(AbstractWidget widget) { addWidget(widget); }
    Component panelTitle(String group, int slot) {
        String title = catalog.groupName(group);
        return Component.literal(title.isBlank() || title.equals("0") ? labels[slot] : title);
    }
    void attachPanel() {
        var focused = getFocused();
        clearFocus(); clearWidgets(); setDragging(false);
        panel.attach(layout);
        if (focused != null && children().contains(focused)) setFocused(focused);
    }
    private void finishPanel() {
        gearFocus = panel.sourceSlot; panel = null; clearFocus(); setDragging(false); init();
    }
    void flushPanel() { if (panel != null) panel.flush(); }
    @Override public void tick() { super.tick(); flushPanel(); }
    private void choose(int slot, boolean inner) {
        if (quick || !enabled[slot] || !executor.current()) return;
        int index = page * 8 + slot;
        var entry = catalog.entries(category).get(index);
        if (entry.configOnly() || inner && entry.group() != null) settings(entry.group(), slot);
        else if (entry.key().equals("#return")) previous();
        else if (entry.key().startsWith("#")) {
            String next = entry.key().substring(1);
            if (!catalog.properties.getExtraAnimationClassify().containsKey(next) || back.size() >= 6) return;
            back.push(new Place(category, page)); category = next; page = 0; init();
        } else if (executor.execute(new WheelPreset("", List.of(), new WheelPreset.Action(category, entry.key())))) onClose();
    }
    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (quick) return true;
        swallowRelease = false;
        if (panel != null) {
            if (panel.closing()) {
                if (layout.sector(mouseX, mouseY) == panel.sourceSlot && (catalog.entries(category).get(page * 8 + panel.sourceSlot).configOnly() || layout.inner(mouseX, mouseY))) panel.reopen();
                swallowRelease = true;
            } else if (!panel.contains(mouseX, mouseY)) { panel.close(); swallowRelease = true; }
            else if (button == InputConstants.MOUSE_BUTTON_LEFT) super.mouseClicked(mouseX, mouseY, button);
            return true;
        }
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        int slot = layout.sector(mouseX, mouseY);
        if (slot < 0 || button != InputConstants.MOUSE_BUTTON_LEFT) return false;
        choose(slot, layout.inner(mouseX, mouseY)); swallowRelease = panel != null; return true;
    }
    @Override public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (swallowRelease) { swallowRelease = false; setDragging(false); return true; }
        if (panel == null) return super.mouseReleased(mouseX, mouseY, button);
        super.mouseReleased(mouseX, mouseY, button); flushPanel(); return true;
    }
    @Override public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (panel == null) return super.mouseDragged(mouseX, mouseY, button, dx, dy);
        if (!panel.closing() && !swallowRelease) { panel.contains(mouseX, mouseY); super.mouseDragged(mouseX, mouseY, button, dx, dy); }
        return true;
    }
    @Override public void mouseMoved(double x, double y) { if (panel == null) gearFocus = -1; super.mouseMoved(x, y); }
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (panel != null) { if (vertical != 0) panel.scroll(vertical > 0 ? -1 : 1); return true; }
        gearFocus = -1;
        if (vertical != 0) turn(vertical > 0 ? -1 : 1); return true;
    }
    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (panel != null) {
            if (!panel.closing()) {
                if (keyCode == InputConstants.KEY_PAGEDOWN || keyCode == InputConstants.KEY_PAGEUP) panel.scroll(keyCode == InputConstants.KEY_PAGEDOWN ? 5 : -5);
                else super.keyPressed(keyCode, scanCode, modifiers);
            }
            return true;
        }
        if (!quick && gearFocus >= 0 && (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) && getFocused() == null) { choose(gearFocus, true); return true; }
        if (!quick && keyCode >= InputConstants.KEY_1 && keyCode <= InputConstants.KEY_8) {
            int slot = keyCode - InputConstants.KEY_1;
            boolean gear = Screen.hasShiftDown();
            if (!gear || enabled[slot] && catalog.entries(category).get(page * 8 + slot).group() != null) choose(slot, gear);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
    @Override public void onClose() { RouletteSessionController.close(); }
    @Override public boolean isPauseScreen() { return false; }
}
