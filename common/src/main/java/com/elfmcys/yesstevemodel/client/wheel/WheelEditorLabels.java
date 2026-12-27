package com.elfmcys.yesstevemodel.client.wheel;

import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.client.gui.Font;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static com.elfmcys.yesstevemodel.client.wheel.WheelScreen.text;

/** Layout and validation for the visible editor page. Presets and their step lists are immutable. */
final class WheelEditorLabels {
    record Fitted(String text, int width, int available) {}
    record Line(FormattedCharSequence text, int width) {}
    record Step(String title, boolean missing) {}
    record Action(WheelPreset.Action source, String name, boolean valid) {}

    private final Font font;
    private final Language language = Language.getInstance();
    private final WheelCatalog catalog;
    private final Map<WheelPreset.Step, Component> stepLabels;
    private final Sector[] sectors = new Sector[WheelLayout.SLOTS];
    private final Map<String, String> translations = new HashMap<>();
    private final Map<String, Fitted> fitted = new LinkedHashMap<>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Fitted> eldest) {
            return size() > 512;
        }
    };
    private Action action;
    private List<WheelPreset.Step> steps;
    private Step[] stepViews;

    WheelEditorLabels(Font font, WheelCatalog catalog, Map<WheelPreset.Step, Component> stepLabels) {
        this.font = font;
        this.catalog = catalog;
        this.stepLabels = stepLabels;
    }

    boolean current(Font font) { return this.font == font && language == Language.getInstance(); }

    String translated(String key) {
        return translations.computeIfAbsent(key, name -> text(name).getString());
    }

    Fitted fit(String source, int available) {
        Fitted cached = fitted.get(source);
        if (cached == null || cached.available != available) {
            String label = WhiteRoundedUi.fitText(font, source, available);
            cached = new Fitted(label, font.width(label), available);
            fitted.put(source, cached);
        }
        return cached;
    }

    Action action(WheelPreset.Action source) {
        if (action == null || action.source != source) {
            var preset = new WheelPreset("", List.of(), source);
            action = new Action(source, WheelLabel.normalize(catalog.label(preset)), catalog.valid(preset));
        }
        return action;
    }

    Step step(List<WheelPreset.Step> source, int index) {
        if (steps != source) {
            steps = source;
            stepViews = new Step[source.size()];
        }
        if (stepViews[index] == null) {
            var step = source.get(index);
            var control = catalog.resolve(step);
            Component title = stepLabels.get(step);
            if (control != null && step.op() == WheelPreset.Op.RANGE) {
                title = text("choice", control.label(), decimal(step.value()));
            }
            String label = control == null || title == null ? translated("missing_step") : title.getString();
            stepViews[index] = new Step(label, catalog.expression(step, false) == null);
        }
        return stepViews[index];
    }

    static String decimal(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    Sector sector(int index, WheelPreset preset) {
        Sector sector = sectors[index];
        if (sector == null || sector.preset != preset) {
            sector = new Sector(index, preset);
            sectors[index] = sector;
        }
        return sector;
    }

    final class Sector {
        private final WheelPreset preset;
        private final int slot;
        final String number;
        final int numberWidth;
        final Component slotLabel;
        final int slotWidth;
        final boolean invalid;
        private final String label;
        private List<FormattedCharSequence> tooltip;
        private int maxWidth;
        private int maxLines;
        private List<Line> lines;

        private Sector(int index, WheelPreset preset) {
            this.preset = preset;
            slot = index + 1;
            number = Integer.toString(slot);
            numberWidth = font.width(number);
            slotLabel = text("slot", slot);
            slotWidth = font.width(slotLabel);
            invalid = !preset.empty() && !catalog.valid(preset);
            label = preset.empty() && preset.name().isBlank() ? translated("empty_slot") : catalog.label(preset);
        }

        List<FormattedCharSequence> tooltip() {
            if (tooltip == null) {
                Component tip = text("slot_label", slot, label);
                if (invalid) tip = tip.copy().append("\n").append(text("invalid"));
                tooltip = font.split(tip, 180);
            }
            return tooltip;
        }

        List<Line> lines(int width, int limit) {
            // The hover animation changes the radius, sometimes crossing a wrap boundary.
            if (lines == null || maxWidth != width || maxLines != limit) {
                maxWidth = width;
                maxLines = limit;
                var wrapped = WheelLabel.fit(font, label, width, limit);
                lines = new ArrayList<>(wrapped.lines().size());
                for (var line : wrapped.lines()) lines.add(new Line(line, font.width(line)));
            }
            return lines;
        }
    }
}
