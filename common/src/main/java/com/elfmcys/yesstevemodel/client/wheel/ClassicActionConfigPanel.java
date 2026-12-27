package com.elfmcys.yesstevemodel.client.wheel;

import com.elfmcys.yesstevemodel.gui.UiIcon;
import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.ClientModelSettings;
import com.elfmcys.yesstevemodel.client.gui.ModelMetadataPresenter;
import com.elfmcys.yesstevemodel.client.gui.button.AnimationSlider;
import com.elfmcys.yesstevemodel.client.gui.button.ConfigCheckBox;
import com.elfmcys.yesstevemodel.client.gui.custom.configs.CheckboxConfig;
import com.elfmcys.yesstevemodel.client.gui.custom.configs.RadioConfig;
import com.elfmcys.yesstevemodel.client.gui.custom.configs.RangeConfig;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.geckolib3.resource.GeckoLibCache;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import com.elfmcys.yesstevemodel.molang.parser.ParseException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.DoubleConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

final class ClassicActionConfigPanel {
    private record Form(Component heading, List<? extends AbstractWidget> controls) {}
    private record Row(FormattedCharSequence heading, List<? extends AbstractWidget> controls, int columns) {}
    private record Binding(IValue read, DoubleConsumer display) {}

    private final WheelScreen owner;
    private final String group;
    final int sourceSlot;
    private final Component title;
    private final List<Form> forms = new ArrayList<>();
    private final List<Row> rows = new ArrayList<>();
    private final List<Binding> bindings = new ArrayList<>();
    private final Map<String, Double> pendingValues = new LinkedHashMap<>();
    private final Button back, up, down;
    private final ConfigPopupLayout.Motion motion = new ConfigPopupLayout.Motion(System.nanoTime());
    private ConfigPopupLayout layout;
    private WheelLabel titleLabel;
    private int contentWidth;
    private int scroll, readGeneration, left, top, anchorX, anchorY;
    private boolean needsRead = true;
    private float positionedAt = -1;

    ClassicActionConfigPanel(WheelScreen owner, String group, int slot) {
        this.owner = owner; this.group = group; sourceSlot = slot;
        title = owner.panelTitle(group, slot);
        back = button(WheelScreen.text("back"), this::close);
        up = ExpressionWheelSkin.button(0, 0, 18, WheelScreen.text("scroll_up"), () -> scroll(-1), false, UiIcon.UP);
        down = ExpressionWheelSkin.button(0, 0, 18, WheelScreen.text("scroll_down"), () -> scroll(1), false, UiIcon.DOWN);
        up.setTooltip(Tooltip.create(WheelScreen.text("scroll_up"))); down.setTooltip(Tooltip.create(WheelScreen.text("scroll_down")));
        var forms = owner.catalog.properties.getExtraAnimationButtons().get(group).getConfigForms();
        for (int index = 0; index < forms.length; index++) {
            var form = forms[index];
            String prefix = "properties.extra_animation_buttons.%s.config_forms.%d.".formatted(group, index);
            Component label = localized(prefix + "title", form.getTitle());
            Component description = localized(prefix + "description", form.getDescription());
            Tooltip tip = Tooltip.create(description.getString().isBlank() ? label : label.copy().append("\n").append(description));
            String expr = form.getValue();
            if (form instanceof CheckboxConfig) {
                var box = ExpressionWheelSkin.choice(label, selected -> write(expr + (selected ? "=1" : "=0")), false);
                row(box, tip);
                bind(expr, value -> { box.setStateTriggered(value > 0); box.active = true; });
            } else if (form instanceof RangeConfig range && Double.isFinite(range.getMin()) && Double.isFinite(range.getMax()) && range.getMax() > range.getMin()) {
                String name = label.getString().replace('\n', ' ').stripTrailing();
                Component sliderLabel = Component.literal(name + (name.endsWith(":") || name.endsWith("：") ? " " : ": "));
                DoubleConsumer changed = value -> { if (current() && Double.isFinite(value)) { readGeneration++; pendingValues.put(expr, value); } };
                var slider = ExpressionWheelSkin.slider(sliderLabel, range.getStep(), range.getMin(), range.getMax(), changed);
                row(slider, tip);
                bind(expr, value -> { slider.displayValue(value); slider.active = true; });
            } else if (form instanceof RadioConfig radio) {
                var labels = radio.getLabels();
                var options = new ArrayList<ConfigCheckBox>(labels.size());
                int[] selected = {-1};
                for (int option = 0; option < labels.size(); option++) {
                    int choice = option;
                    var box = ExpressionWheelSkin.choice(localized(prefix + "labels." + option, labels.getKeyAt(option)), ignored -> {
                        if (write(labels.getValueAt(choice))) {
                            selected[0] = choice;
                            readValues();
                        }
                        for (int idx = 0; idx < options.size(); idx++) options.get(idx).setStateTriggered(idx == selected[0]);
                    }, true);
                    options.add(box); box.active = false;
                    box.setTooltip(Tooltip.create(description.getString().isBlank() ? box.getMessage() : box.getMessage().copy().append("\n").append(description)));
                }
                this.forms.add(new Form(label, options));
                bind(expr, value -> {
                    selected[0] = (int)Math.round(value);
                    for (int idx = 0; idx < options.size(); idx++) { var box = options.get(idx); box.setStateTriggered(idx == selected[0]); box.active = true; }
                });
            }
        }
    }

    private Button button(Component title, Runnable action) {
        return ExpressionWheelSkin.button(0, 0, 18, title, action, false);
    }
    private Component localized(String key, String fallback) { return Component.literal(WheelLabel.normalize(ModelMetadataPresenter.getLocalizedModelString(owner.catalog.assembly, key, Objects.requireNonNullElse(fallback, "")))); }
    private void row(AbstractWidget widget, Tooltip tip) { widget.active = false; widget.setTooltip(tip); forms.add(new Form(null, List.of(widget))); }

    private void reflow(int width) {
        if (contentWidth == width) return;
        contentWidth = width;
        rows.clear();
        var font = Minecraft.getInstance().font;
        titleLabel = WheelLabel.fit(font, title.getString(), Math.max(1, width - 16), 2);
        for (var form : forms) {
            int columns = 1;
            if (form.heading != null) {
                for (var line : font.split(Component.literal(WheelLabel.normalize(form.heading.getString())), width)) rows.add(new Row(line, List.of(), 1));
                int widest = 0;
                for (var widget : form.controls) widest = Math.max(widest, font.width(widget.getMessage()));
                columns = ConfigPopupLayout.columns(width, widest, form.controls.size());
            }
            for (int start = 0; start < form.controls.size(); start += columns) {
                rows.add(new Row(null, form.controls.subList(start, Math.min(start + columns, form.controls.size())), columns));
            }
        }
    }
    private boolean current() { return owner.panel == this && Minecraft.getInstance().gui.screen() == owner && owner.executor.current(); }
    private void bind(String expression, DoubleConsumer display) {
        try { bindings.add(new Binding(GeckoLibCache.parseSimpleExpression(expression), display)); }
        catch (ParseException error) { YesSteveModel.LOGGER.warn("Invalid control in action group {}", group, error); }
    }
    private static double number(Object value) {
        if (value instanceof Number numeric) return numeric.doubleValue();
        if (value instanceof Boolean bool) return bool ? 1 : 0;
        if (value instanceof String text) {
            if ("true".equalsIgnoreCase(text)) return 1;
            try { return Double.parseDouble(text); } catch (NumberFormatException ignored) { return 0; }
        }
        return 0;
    }
    private void readValues() {
        if (bindings.isEmpty()) return;
        int generation = ++readGeneration;
        var client = Minecraft.getInstance();
        owner.executor.player.executeExpression(evaluator -> {
            if (!owner.executor.current()) return null;
            double[] values = new double[bindings.size()];
            for (int index = 0; index < values.length; index++) {
                try { values[index] = number(bindings.get(index).read.evalUnsafe(evaluator)); }
                catch (RuntimeException error) { values[index] = Double.NaN; }
            }
            client.execute(() -> {
                if (generation != readGeneration || !current()) return;
                if (motion.closing()) { needsRead = true; return; }
                for (int index = 0; index < values.length; index++) if (Double.isFinite(values[index])) bindings.get(index).display.accept(values[index]);
            });
            return null;
        }, true, false, null);
    }
    private boolean write(String expression) {
        if (!current()) return false;
        try { ClientModelSettings.applyControl(owner.executor.player, expression); readGeneration++; return true; }
        catch (ParseException error) { YesSteveModel.LOGGER.warn("Failed to update action group {}", group, error); return false; }
    }
    void flush() {
        if (pendingValues.isEmpty()) return;
        pendingValues.forEach((expr, value) -> write(expr + "=" + BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()));
        pendingValues.clear();
    }
    void attach(WheelLayout wheel) {
        double angle = (sourceSlot + .5) * WheelLayout.ANGLE;
        anchorX = wheel.x() + (int)(wheel.radius() * .39 * Math.cos(angle));
        anchorY = wheel.y() + (int)(wheel.radius() * .39 * Math.sin(angle));
        reflow(Math.max(1, ConfigPopupLayout.panelWidth(owner.width) - 2 * ConfigPopupLayout.INSET));
        int header = 10 + Math.max(1, titleLabel.lines().size()) * Minecraft.getInstance().font.lineHeight;
        layout = ConfigPopupLayout.fit(owner.width, owner.height, wheel, anchorY, header, rows.size(), scroll);
        scroll = layout.scroll();
        boolean scrollable = rows.size() > layout.rows();
        up.visible = scrollable;
        down.visible = scrollable;
        up.active = scroll > 0; down.active = scroll + layout.rows() < rows.size();
        for (int index = scroll; index < end(); index++) {
            var row = rows.get(index);
            for (var widget : row.controls) { widget.setWidth(contentWidth / row.columns); owner.panelWidget(widget); }
        }
        if (up.visible) { owner.panelWidget(up); owner.panelWidget(down); }
        back.setWidth(contentWidth - (up.visible ? 40 : 0)); owner.panelWidget(back);
        positionedAt = -1; position(progress());
        if (needsRead) { needsRead = false; readValues(); }
    }
    private int end() { return Math.min(rows.size(), scroll + layout.rows()); }
    void scroll(int delta) {
        if (motion.closing() || owner.isDragging() && owner.getFocused() instanceof AnimationSlider) return;
        int next = Math.clamp(scroll + delta, 0, Math.max(0, rows.size() - layout.rows()));
        if (next != scroll) { scroll = next; owner.attachPanel(); }
    }
    float progress() { return (float)motion.value(System.nanoTime()); }
    boolean overlaps() { return layout.overlapsWheel(); }
    boolean closing() { return motion.closing(); }
    void close() { flush(); motion.toward(false, System.nanoTime()); owner.setDragging(false); }
    void reopen() {
        motion.toward(true, System.nanoTime());
        if (needsRead) { needsRead = false; readValues(); }
    }
    boolean contains(double mouseX, double mouseY) {
        position(progress());
        return mouseX >= left && mouseX < left + layout.width() && mouseY >= top && mouseY < top + layout.height();
    }
    private void position(float progress) {
        if (progress == positionedAt) return;
        positionedAt = progress;
        int width = layout.width(), height = layout.height();
        double dx = anchorX - (layout.left() + width * .5), dy = anchorY - (layout.top() + height * .5);
        double factor = (1 - progress) * Math.min(1, 12 / Math.max(1, Math.hypot(dx, dy)));
        left = Math.clamp(layout.left() + (int)Math.round(dx * factor), 0, owner.width - width);
        top = Math.clamp(layout.top() + (int)Math.round(dy * factor), 0, Math.max(0, owner.height - height));
        for (int index = scroll; index < end(); index++) {
            var row = rows.get(index);
            int cellX = left + ConfigPopupLayout.INSET;
            for (var widget : row.controls) {
                place(widget, cellX, top + layout.header() + (index - scroll) * ConfigPopupLayout.ROW + (ConfigPopupLayout.ROW - widget.getHeight()) / 2, progress);
                cellX += widget.getWidth();
            }
        }
        int footerY = top + height - 20;
        place(up, left + width - ConfigPopupLayout.INSET - 38, footerY, progress);
        place(down, left + width - ConfigPopupLayout.INSET - 18, footerY, progress);
        place(back, left + ConfigPopupLayout.INSET, footerY, progress);
    }
    private static void place(AbstractWidget widget, int x, int y, float alpha) { widget.setX(x); widget.setY(y); widget.setAlpha(alpha); }
    static int fade(int color, float opacity) { return color & 0xFFFFFF | Math.round((color >>> 24) * opacity) << 24; }

    void draw(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial, float progress) {
        if (progress <= 0) return;
        position(progress);
        int right = left + layout.width(), bottom = top + layout.height(), bodyTop = top + layout.header();
        var font = Minecraft.getInstance().font;
        graphics.nextStratum();
        boolean whiteRounded = ExpressionWheelSkin.isWhiteRounded();
        if (whiteRounded) {
            WhiteRoundedUi.drawPanel(graphics, left, top, layout.width(), layout.height(), ExpressionWheelSkin.surface(), progress);
            graphics.fill(left + 1, bodyTop - 1, right - 1, bodyTop, fade(WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE_VARIANT), progress));
        } else {
            graphics.fill(left, top, right, bottom, fade(ExpressionWheelSkin.surface(), progress));
            graphics.outline(left, top, right - left, bottom - top, fade(ExpressionWheelSkin.edge(), progress));
            graphics.fill(left + 3, top + 1, right - 3, top + 2, fade(ExpressionWheelSkin.cell(), progress));
            graphics.fill(left + 1, top + 2, right - 1, bodyTop - 1, fade(ExpressionWheelSkin.cell(), progress));
        }
        ExpressionWheelSkin.faders(graphics, left + ConfigPopupLayout.INSET + 5, top + layout.header() / 2, fade(ExpressionWheelSkin.accent(), progress));
        int titleY = top + 5;
        for (var line : titleLabel.lines()) {
            graphics.text(font, line, left + ConfigPopupLayout.INSET + 16, titleY, fade(ExpressionWheelSkin.ink(), progress), false);
            titleY += font.lineHeight;
        }
        if (titleLabel.truncated() && mouseX >= left && mouseX < right && mouseY >= top && mouseY < bodyTop)
            graphics.setTooltipForNextFrame(font, font.split(title, contentWidth), mouseX, mouseY);
        graphics.enableScissor(left + 6, bodyTop, right - 6, bottom - ConfigPopupLayout.FOOTER);
        for (int index = scroll; index < end(); index++) {
            Row row = rows.get(index);
            int rowTop = bodyTop + (index - scroll) * ConfigPopupLayout.ROW;
            if (row.heading != null) graphics.text(font, row.heading, left + ConfigPopupLayout.INSET, rowTop + 5, fade(ExpressionWheelSkin.accent(), progress), false);
            for (var widget : row.controls) {
                if (widget instanceof AnimationSlider && (widget.isFocused() || widget.isMouseOver(mouseX, mouseY))) {
                    if (whiteRounded) {
                        RoundedRect.fill(graphics, widget.getX(), rowTop + 1, widget.getWidth(), 15.0F, 5.0F, fade(WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER), progress));
                    } else {
                        graphics.fill(widget.getX(), rowTop + 1, widget.getRight(), rowTop + ConfigPopupLayout.ROW - 1, fade(ExpressionWheelSkin.cell(), progress));
                    }
                }
                widget.extractRenderState(graphics, mouseX, mouseY, partial);
            }
        }
        if (rows.isEmpty()) graphics.text(font, WheelScreen.text("no_controls"), left + 10, bodyTop + 6, fade(ExpressionWheelSkin.muted(), progress), false);
        graphics.disableScissor();
        if (up.visible) {
            int track = layout.rows() * ConfigPopupLayout.ROW, thumb = Math.max(6, track * layout.rows() / rows.size());
            int thumbY = bodyTop + scroll * (track - thumb) / (rows.size() - layout.rows());
            if (whiteRounded) {
                RoundedRect.pill(graphics, right - 5, bodyTop, 2.0F, track, fade(WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE_VARIANT), progress));
                RoundedRect.pill(graphics, right - 5, thumbY, 2.0F, thumb, fade(WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY), progress));
            } else {
                graphics.fill(right - 5, bodyTop, right - 3, bodyTop + track, fade(ExpressionWheelSkin.cell(), progress));
                graphics.fill(right - 5, thumbY, right - 3, thumbY + thumb, fade(ExpressionWheelSkin.accent(), progress));
            }
            up.extractRenderState(graphics, mouseX, mouseY, partial); down.extractRenderState(graphics, mouseX, mouseY, partial);
        }
        back.extractRenderState(graphics, mouseX, mouseY, partial);
    }
}
