package com.elfmcys.yesstevemodel.client.wheel;

import com.elfmcys.yesstevemodel.client.ClientOnlySelection;
import com.elfmcys.yesstevemodel.client.gui.custom.configs.RangeConfig;
import com.elfmcys.yesstevemodel.gpu.Pie;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.math.BigDecimal;
import java.util.*;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static com.elfmcys.yesstevemodel.client.wheel.ExpressionWheelSkin.*;
import static com.elfmcys.yesstevemodel.client.wheel.WheelScreen.text;

final class WheelEditor extends Screen {
    private enum View { SLOT, ACTIONS, CONTROLS, VALUE }
    private record Binding(WheelCatalog.Choice choice, Component title, String search, boolean usable) {}
    private record Caption(Component label, int x, int y, int color) {}

    private final WheelScreen parent;
    private final ArrayList<WheelPreset> slots;
    private final List<Binding> actions = new ArrayList<>(), controls = new ArrayList<>();
    private final Map<WheelPreset.Step, Component> stepNames = new HashMap<>();
    private final List<AbstractWidget> listWidgets = new ArrayList<>();
    private final List<Caption> captions = new ArrayList<>();
    private final WheelSlotButton[] sectors = new WheelSlotButton[WheelLayout.SLOTS];
    private View view = View.SLOT;
    private List<Binding> matches = List.of();
    private int slot, offset, rows, listY, left, right, split, leftWidth, top, body, end, footer;
    private WheelLayout preview;
    private String query = "", number = "";
    private WheelPreset.Step rangeStep;
    private Component listMessage, valueMessage, pageLabel;
    private boolean dirty, useDefaults, confirmReset;

    WheelEditor(WheelScreen parent) {
        super(text("edit"));
        this.parent = parent;
        slots = new ArrayList<>(parent.currentSlots());
        pad();
        for (var choice : parent.catalog.choices) {
            var step = choice.step();
            String group = step == null ? choice.action().category() : parent.catalog.groupName(step.group());
            var title = step != null && step.op() != WheelPreset.Op.RADIO && step.op() != WheelPreset.Op.RANGE
                    ? text("choice", choice.label(), text(step.op().name().toLowerCase(Locale.ROOT))) : Component.literal(choice.label());
            if (step != null) stepNames.put(step, title);
            var item = new Binding(choice, title, (group + " " + title.getString()).toLowerCase(Locale.ROOT), step == null || parent.catalog.resolve(step) != null);
            (step == null ? actions : controls).add(item);
        }
    }

    private void pad() { while (slots.size() < WheelLayout.pages(slots.size()) * WheelLayout.SLOTS) slots.add(WheelPreset.EMPTY); }
    private WheelPreset preset() { return slots.get(slot); }
    private void modified() { dirty = true; useDefaults = false; confirmReset = false; }
    private void set(WheelPreset preset) { slots.set(slot, preset); modified(); }
    boolean typing() { return getFocused() instanceof EditBox; }

    private void open(View target) { view = target; offset = 0; query = ""; confirmReset = false; init(); }
    private void select(int index) { slot = index; open(View.SLOT); }
    private Button button(int x, int y, int width, Component title, Runnable command, boolean primary) {
        return addRenderableWidget(ExpressionWheelSkin.button(x, y, width, title, command, primary));
    }
    private EditBox field(int x, int y, int width, Component title, String initial, int limit) {
        var box = addRenderableWidget(WhiteRoundedUi.createSearchBox(font, x, y, width, 16, title, true));
        box.setMaxLength(limit); box.setHint(title.copy().withColor(muted())); box.setValue(initial); box.setTextColor(ink());
        return box;
    }
    private void caption(Component label, int x, int y, int color) { captions.add(new Caption(label, x, y, color)); }

    @Override protected void init() {
        clearFocus(); clearWidgets(); setDragging(false); listWidgets.clear(); captions.clear(); listMessage = null;
        left = Math.max(10, (width - 544) / 2 + 8); right = width - left;
        top = Math.max(3, (height - 279) / 2);
        body = top + 39; footer = Math.min(height - 24, top + 255); end = footer - 8;
        leftWidth = Math.min(186, (right - left) * 36 / 100); split = left + leftWidth + 14;
        caption(getTitle(), left, top + 7, ink());
        caption(text("edit_hint"), left, top + 21, muted());
        buildPreview();
        switch (view) {
            case SLOT -> buildSlot();
            case ACTIONS, CONTROLS -> buildLibrary();
            case VALUE -> buildRange();
        }
        buildFooter();
    }

    private void buildPreview() {
        int page = slot / WheelLayout.SLOTS, pages = WheelLayout.pages(slots.size());
        pageLabel = Component.literal((page + 1) + "/" + pages);
        caption(text("pick_slot"), left, body + 3, ink());
        int areaTop = body + 17, areaEnd = end - 40;
        preview = new WheelLayout(left + leftWidth / 2, (areaTop + areaEnd) / 2,
                Math.max(12, Math.min((leftWidth - 2) / 2, (areaEnd - areaTop) / 2)), false);
        for (int index = 0; index < WheelLayout.SLOTS; index++) {
            int target = page * WheelLayout.SLOTS + index;
            sectors[index] = addRenderableWidget(new WheelSlotButton(preview, index, font, slot == target, () -> select(target)));
            describeSlot(target);
        }
        int nav = end - 35;
        button(left, nav, 19, Component.literal("‹"), () -> select(slot - WheelLayout.SLOTS), false).active = page > 0;
        button(left + 22, nav, 19, Component.literal("›"), () -> select(slot + WheelLayout.SLOTS), false).active = page + 1 < pages;
        button(left + 44, nav, leftWidth - 44, text("page_add"), () -> {
            int target = slots.size(); slots.addAll(Collections.nCopies(WheelLayout.SLOTS, WheelPreset.EMPTY)); modified(); select(target);
        }, false);
        int half = (leftWidth - 3) / 2;
        button(left, end - 16, half, text("move_up"), () -> move(-1), false).active = slot > 0;
        button(left + half + 3, end - 16, leftWidth - half - 3, text("move_down"), () -> move(1), false).active = slot + 1 < slots.size();
    }
    private void describeSlot(int target) {
        var preset = slots.get(target);
        String label = preset.empty() && preset.name().isBlank() ? text("empty_slot").getString() : parent.catalog.label(preset);
        sectors[target % WheelLayout.SLOTS].describe(label, preset.empty());
    }
    private void move(int delta) { Collections.swap(slots, slot, slot + delta); modified(); select(slot + delta); }

    private Component slotTitle() { return text("slot", slot % WheelLayout.SLOTS + 1); }
    private void buildSlot() {
        var title = slotTitle();
        caption(title, split, body + 4, ink());
        int nameX = split + font.width(title) + 8, span = right - split, half = (span - 4) / 2;
        var name = field(nameX, body, right - nameX, text("name"), preset().name(), 64);
        name.setResponder(input -> { set(new WheelPreset(input, preset().steps(), preset().action())); describeSlot(slot); });
        var chooseAction = button(split, body + 23, half, text(preset().action() == null ? "pick_action" : "replace_action"), () -> open(View.ACTIONS), false);
        chooseAction.active = !actions.isEmpty();
        var addControl = button(split + half + 4, body + 23, span - half - 4, text("add_control"), () -> open(View.CONTROLS), false);
        addControl.active = !controls.isEmpty();
        if (!chooseAction.active) chooseAction.setTooltip(Tooltip.create(text("no_actions")));
        if (!addControl.active) addControl.setTooltip(Tooltip.create(text("no_config")));
        caption(text("on_release"), split, body + 52, muted());
        button(right - 54, body + 47, 54, text("clear"), () -> { set(WheelPreset.EMPTY); open(View.SLOT); }, false).active = !preset().equals(WheelPreset.EMPTY);
        listY = body + 68;
        int count = entryCount();
        sizeList(count);
        if (count == 0) listMessage = text(actions.isEmpty() && controls.isEmpty() ? "no_bindings" : "empty_recipe");
        for (int index = offset; index < Math.min(count, offset + rows); index++) {
            int target = index, rowY = listY + (index - offset) * 19;
            boolean play = index == preset().steps().size();
            Component titleLine = play ? text("play", parent.catalog.label(new WheelPreset("", List.of(), preset().action())))
                    : stepTitle(preset().steps().get(index));
            var label = Component.literal((index + 1) + ".  ").append(titleLine);
            caption(shorten(label, span - 40), split + 3, rowY + 4, ink());
            var remove = button(right - 35, rowY, 35, text("remove"), () -> {
                var current = preset(); var steps = new ArrayList<>(current.steps());
                if (!play) steps.remove(target);
                set(new WheelPreset(current.name(), steps, play ? null : current.action())); init();
            }, false);
            remove.setTooltip(Tooltip.create(text("remove_named", titleLine)));
        }
        pager(count);
    }
    private int entryCount() { return preset().steps().size() + (preset().action() == null ? 0 : 1); }
    private Component stepTitle(WheelPreset.Step step) {
        var control = parent.catalog.resolve(step);
        if (control == null) return text("missing_step");
        if (step.op() == WheelPreset.Op.RANGE) return text("choice", control.label(), decimal(step.value()));
        return stepNames.getOrDefault(step, text("missing_step"));
    }
    private Component shorten(Component label, int width) {
        String line = WheelLabel.normalize(label.getString()).replace('\n', ' ');
        return Component.literal(font.width(line) <= width ? line : font.plainSubstrByWidth(line, Math.max(0, width - font.width("…"))) + "…");
    }

    private void heading(Component title, Runnable back) {
        caption(shorten(text("slot_view", slotTitle(), title), right - split - 48), split, body + 4, ink());
        button(right - 42, body, 42, Component.translatable("gui.back"), back, false);
    }
    private void buildLibrary() {
        boolean pickingAction = view == View.ACTIONS;
        heading(text(pickingAction ? "pick_action" : "add_control"), () -> open(View.SLOT));
        var search = field(split, body + 23, right - split, text(pickingAction ? "search_actions" : "search_controls"), query, 100);
        listY = body + 46;
        filter();
        search.setResponder(input -> { query = input; offset = 0; filter(); });
    }
    private void filter() {
        String needle = query.strip().toLowerCase(Locale.ROOT);
        var source = view == View.ACTIONS ? actions : controls;
        matches = needle.isEmpty() ? source : source.stream().filter(item -> item.search.contains(needle)).toList();
        showMatches();
    }
    private void showMatches() {
        for (var widget : listWidgets) removeWidget(widget);
        listWidgets.clear();
        sizeList(matches.size());
        listMessage = matches.isEmpty() ? text("no_matches") : null;
        for (int index = offset; index < Math.min(offset + rows, matches.size()); index++) {
            var item = matches.get(index);
            var choice = item.choice;
            var group = choice.step() == null ? choice.action().category() : parent.catalog.groupName(choice.step().group());
            Component rowLabel = shorten(item.title, right - split - 12);
            int rowY = listY + (index - offset) * 19;
            var row = addRenderableWidget(new Button(split, rowY, right - split, 16, item.title, ignored -> bind(choice), Supplier::get) {
                @Override protected void extractContents(GuiGraphicsExtractor graphics) {
                    boolean focus = active && isHighlighted();
                    boolean rounded = isWhiteRounded();
                    if (rounded) {
                        WhiteRoundedUi.drawCard(graphics, getX(), getY(), getWidth(), getHeight(), 5.0F, 0,
                                focus ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER) : WhiteRoundedUi.SURFACE_CARD,
                                WhiteRoundedUi.color(focus ? WhiteRoundedUi.PRIMARY : WhiteRoundedUi.OUTLINE_VARIANT));
                    } else {
                        graphics.fill(getX(), getY(), getRight(), getBottom(), focus ? selected() : cell());
                        if (focus) graphics.outline(getX(), getY(), getWidth(), getHeight(), accent());
                    }
                    int color = rounded
                            ? (active ? (focus ? WhiteRoundedUi.color(WhiteRoundedUi.ON_PRIMARY_CONTAINER) : WhiteRoundedUi.color(WhiteRoundedUi.INK)) : WhiteRoundedUi.color(WhiteRoundedUi.INK_DISABLED))
                            : (active ? ink() : muted());
                    graphics.text(font, rowLabel, getX() + (rounded ? 6 : 5), getY() + 4, color, false);
                }
            });
            row.active = item.usable;
            row.setTooltip(Tooltip.create(!item.usable ? text("missing_step") : group.isBlank() ? item.title : Component.literal(group + "\n").append(item.title)));
            listWidgets.add(row);
        }
        pager(matches.size());
    }
    private void sizeList(int count) {
        rows = Math.max(1, (end - listY + 3) / 19);
        if (count > rows) rows = Math.max(1, (end - listY - 17) / 19);
        offset = Math.clamp(offset, 0, Math.max(0, count - rows));
    }
    private void pager(int count) {
        if (count <= rows) return;
        int navY = end - 16;
        var prev = button(right - 41, navY, 19, Component.literal("‹"), () -> scroll(-rows), false);
        var next = button(right - 19, navY, 19, Component.literal("›"), () -> scroll(rows), false);
        prev.active = offset > 0; next.active = offset + rows < count;
        prev.setTooltip(Tooltip.create(text("scroll_up"))); next.setTooltip(Tooltip.create(text("scroll_down")));
        listWidgets.add(prev); listWidgets.add(next);
    }
    private void scroll(int delta) {
        int count = view == View.SLOT ? entryCount() : matches.size();
        int next = Math.clamp(offset + delta, 0, Math.max(0, count - rows));
        if (next == offset) return;
        offset = next;
        if (view == View.SLOT) init(); else showMatches();
    }
    private void bind(WheelCatalog.Choice choice) {
        if (choice.action() != null) { set(new WheelPreset(preset().name(), preset().steps(), choice.action())); open(View.SLOT); }
        else if (choice.step().op() == WheelPreset.Op.RANGE) {
            rangeStep = choice.step(); number = decimal(rangeStep.value()); view = View.VALUE; init();
        } else append(choice.step());
    }
    private void append(WheelPreset.Step step) {
        var steps = new ArrayList<>(preset().steps()); steps.add(step);
        set(new WheelPreset(preset().name(), steps, preset().action()));
        view = View.SLOT; offset = steps.size() - 1; init();
    }
    private static String decimal(double value) { return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString(); }
    private static Double readValue(String input, RangeConfig bounds) {
        try { double parsed = Double.parseDouble(input); return Double.isFinite(parsed) ? WheelCatalog.snap(bounds, parsed) : null; }
        catch (NumberFormatException error) { return null; }
    }
    private void buildRange() {
        var control = parent.catalog.resolve(rangeStep);
        var bounds = (RangeConfig)control.form();
        heading(text("range"), () -> { view = View.CONTROLS; init(); });
        caption(shorten(Component.literal(control.label()), right - split), split, body + 25, ink());
        caption(shorten(text("bounds", decimal(bounds.getMin()), decimal(bounds.getMax()), decimal(bounds.getStep())), right - split), split, body + 39, muted());
        var input = field(split, body + 55, right - split, text("range"), number, 24);
        var apply = button(split, end - 16, right - split, text("add_control"), () -> {
            Double parsed = readValue(number, bounds);
            if (parsed != null) append(new WheelPreset.Step(rangeStep.group(), rangeStep.control(), rangeStep.op(), rangeStep.choice(), parsed));
        }, false);
        Consumer<String> validate = raw -> {
            number = raw; Double parsed = readValue(raw, bounds); apply.active = parsed != null;
            valueMessage = parsed == null ? text("invalid_number") : text("use_value", decimal(parsed));
        };
        input.setResponder(validate); validate.accept(number);
    }

    private void buildFooter() {
        if (view != View.SLOT) {
            caption(text(view == View.ACTIONS ? "pick_action_hint" : view == View.CONTROLS ? "pick_control_hint" : "range_hint"), left, footer + 4, muted());
            return;
        }
        if (confirmReset) {
            for (var child : children()) if (child instanceof AbstractWidget widget) widget.active = false;
            caption(text("reset_question"), left, footer + 4, ink());
            button(right - 108, footer, 51, Component.translatable("gui.cancel"), () -> { confirmReset = false; init(); }, false);
            button(right - 54, footer, 54, text("reset_confirm"), () -> {
                slots.clear(); slots.addAll(parent.catalog.defaults); pad(); dirty = true; useDefaults = true; select(0);
            }, true);
            return;
        }
        button(left, footer, Math.min(leftWidth, 91), text("defaults"), () -> { confirmReset = true; init(); }, false);
        button(right - 119, footer, 56, Component.translatable("gui.cancel"), this::onClose, false);
        button(right - 60, footer, 60, Component.translatable("gui.yes_steve_model.config.save"), () -> {
            if (dirty && parent.executor.current()) ClientOnlySelection.saveWheel(parent.executor.context, parent.executor.modelId, useDefaults ? null : slots);
            onClose();
        }, true);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics) {
        boolean rounded = isWhiteRounded();
        if (rounded) WhiteRoundedUi.drawDialogSurface(graphics, left - 8, top, right + 8 - (left - 8), footer + 22 - top, 10.0F);
        else outerPlate(graphics, left - 8, top, right + 8, footer + 22, surface());
        int divider = rounded ? WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE_VARIANT) : cell();
        graphics.fill(left, body - 4, right, body - 3, divider);
        graphics.fill(split - 8, body, split - 7, end, divider);
        graphics.fill(left, footer - 5, right, footer - 4, divider);
        for (var caption : captions) graphics.text(font, caption.label, caption.x, caption.y, caption.color, false);
        Pie.draw(graphics, preview.x(), preview.y(), 0, preview.hubRadius(), 0, Pie.tau, rounded ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_CONTAINER) : cell());
        if (rounded) Pie.draw(graphics, preview.x(), preview.y(), preview.hubRadius() - 1.2F, preview.hubRadius(), 0, Pie.tau, WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE));
        graphics.text(font, pageLabel, preview.x() - font.width(pageLabel) / 2, preview.y() - font.lineHeight / 2, ink(), !rounded);
        if (view == View.VALUE) graphics.text(font, valueMessage, split, body + 77, ink(), false);
        else {
            if (listMessage != null) {
                int lineY = listY + 3;
                for (var line : font.split(listMessage, right - split)) { graphics.text(font, line, split, lineY, muted(), false); lineY += font.lineHeight + 2; }
            }
            int count = view == View.SLOT ? entryCount() : matches.size();
            if (count > rows) graphics.text(font, (offset + 1) + "–" + (offset + rows) + " / " + count, split, end - 12, muted(), false);
        }
        super.extractRenderState(graphics);
    }
    @Override public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (!confirmReset && view != View.VALUE && vertical != 0 && mouseX >= split && mouseX < right && mouseY >= listY && mouseY < end) {
            scroll(vertical > 0 ? -1 : 1); return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }
    @Override public void extractBackground(GuiGraphicsExtractor graphics) {}
    @Override public void onClose() { minecraft.gui.setScreen(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
