package com.elfmcys.yesstevemodel.client.wheel;

import com.elfmcys.yesstevemodel.client.gui.ModelMetadataPresenter;
import com.elfmcys.yesstevemodel.client.gui.custom.AbstractConfig;
import com.elfmcys.yesstevemodel.client.gui.custom.configs.*;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.resource.models.ModelProperties;
import com.elfmcys.yesstevemodel.util.data.OrderedStringMap;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BiFunction;

public final class WheelCatalog {
    public record Entry(String key, String name, String description, String group, boolean configOnly) {}
    public record Control(String group, String id, String label, AbstractConfig form) {}
    public record Choice(String label, WheelPreset.Step step, WheelPreset.Action action) {}
    final ModelAssembly assembly;
    final ModelProperties properties;
    final List<Choice> choices = new ArrayList<>();
    final List<WheelPreset> defaults = new ArrayList<>();
    private final Map<String, List<Entry>> categories = new HashMap<>();
    private final Map<String, List<Control>> controls = new HashMap<>();
    final List<String> groups;
    private final BiFunction<String, String, String> translate;

    public WheelCatalog(ModelAssembly assembly) {
        this(assembly, assembly.getModelData().getModelProperties(), (key, fallback) -> ModelMetadataPresenter.getLocalizedModelString(assembly, key, fallback));
    }
    WheelCatalog(ModelAssembly assembly, ModelProperties properties, BiFunction<String, String, String> translate) {
        this.assembly = assembly;
        this.properties = properties;
        this.translate = translate;
        groups = properties.getExtraAnimationButtons().keySet().stream().sorted().toList();
        visit("");
        var linked = new HashSet<String>();
        for (var entries : categories.values()) for (var entry : entries) linked.add(entry.group());
        for (String group : groups) if (!linked.contains(group)) {
            String name = groupName(group);
            categories.get("").add(new Entry(group, name.isBlank() ? group : name, "", group, true));
        }
        for (String group : groups) {
            var forms = properties.getExtraAnimationButtons().get(group).getConfigForms();
            for (int index = 0; index < forms.length; index++) {
                var form = forms[index];
                String id = fingerprint(form.getType(), form.getValue());
                String prefix = "properties.extra_animation_buttons.%s.config_forms.%d.".formatted(group, index);
                String label = local(prefix + "title", form.getTitle());
                var control = new Control(group, id, label, form);
                controls.computeIfAbsent(group, ignored -> new ArrayList<>()).add(control);
                if (form instanceof CheckboxConfig) {
                    for (var op : List.of(WheelPreset.Op.TOGGLE, WheelPreset.Op.ON, WheelPreset.Op.OFF)) add(control, op, null, 0, label);
                } else if (form instanceof RangeConfig range && range.getMax() >= range.getMin()) {
                    add(control, WheelPreset.Op.RANGE, null, range.getMin(), label);
                } else if (form instanceof RadioConfig radio) {
                    for (int option = 0; option < radio.getLabels().size(); option++) {
                        String raw = radio.getLabels().getKeyAt(option);
                        add(control, WheelPreset.Op.RADIO, radioId(radio, option), 0, label + ": " + local(prefix + "labels." + option, raw));
                    }
                }
            }
        }
    }

    private void add(Control control, WheelPreset.Op op, String choice, double value, String name) {
        choices.add(new Choice(name, new WheelPreset.Step(control.group, control.id, op, choice, value), null));
    }
    private void visit(String root) {
        record Cursor(String group, Iterator<Entry> entries) {}
        var stack = new ArrayDeque<Cursor>();
        stack.push(new Cursor(root, load(root).iterator()));
        while (!stack.isEmpty()) {
            var cursor = stack.peek();
            if (!cursor.entries.hasNext()) { stack.pop(); continue; }
            var entry = cursor.entries.next();
            if (entry.key.startsWith("#")) {
                String child = entry.key.substring(1);
                if (!child.equals("return") && !categories.containsKey(child) && properties.getExtraAnimationClassify().containsKey(child))
                    stack.push(new Cursor(child, load(child).iterator()));
            } else {
                var action = new WheelPreset.Action(cursor.group, entry.key);
                choices.add(new Choice(entry.name, null, action));
                defaults.add(new WheelPreset("", List.of(), action));
            }
        }
    }
    private List<Entry> load(String category) {
        var source = source(category);
        var entries = new ArrayList<Entry>(source.size());
        for (String key : source.getKeys()) {
            String raw = source.get(key);
            String group = raw.startsWith("#") && groups.contains(raw.substring(1)) ? raw.substring(1) : null;
            String fallback = group == null ? raw : properties.getExtraAnimationButtons().get(group).getName();
            entries.add(new Entry(key, local("properties.extra_animation." + key, fallback.isBlank() ? key : fallback), local("properties.extra_animation." + key + ".desc", ""), group, false));
        }
        categories.put(category, entries);
        return entries;
    }
    String groupName(String id) { return local("properties.extra_animation_buttons." + id + ".name", properties.getExtraAnimationButtons().get(id).getName()); }
    private String local(String key, String fallback) { return translate.apply(key, Objects.requireNonNullElse(fallback,"")); }
    List<Entry> entries(String category) { return categories.getOrDefault(category, List.of()); }
    OrderedStringMap<String, String> source(String category) { return category.isEmpty() ? properties.getExtraAnimation() : properties.getExtraAnimationClassify().get(category); }
    int index(WheelPreset.Action action) {
        var source = source(action.category());
        return source == null || action.key().startsWith("#") ? -1 : source.getKeys().indexOf(action.key());
    }
    static String fingerprint(String type, String expression) {
        return UUID.nameUUIDFromBytes((type + "\0" + expression).getBytes(StandardCharsets.UTF_8)).toString();
    }
    static String radioId(RadioConfig radio, int option) { return fingerprint(radio.getLabels().getKeyAt(option), radio.getLabels().getValueAt(option)); }
    Control resolve(WheelPreset.Step step) {
        Control match = null;
        for (var control : controls.getOrDefault(step.group(), List.of())) {
            if (!control.id.equals(step.control())) continue;
            if (match != null) return null;
            match = control;
        }
        return match;
    }
    static double snap(RangeConfig range, double value) {
        double min = range.getMin(), max = range.getMax(), step = range.getStep();
        double bounded = Math.clamp(value, min, max);
        if (step <= 0) return bounded;
        return Math.clamp(BigDecimal.valueOf(step).multiply(BigDecimal.valueOf(Math.round((bounded - min) / step))).add(BigDecimal.valueOf(min)).doubleValue(), min, max);
    }
    String expression(WheelPreset.Step step, boolean toggleOn) {
        var control = resolve(step);
        if (control == null) return null;
        String prefix = control.form.getValue() + "=";
        return switch (step.op()) {
            case ON, OFF, TOGGLE -> control.form instanceof CheckboxConfig ? prefix + (step.op() == WheelPreset.Op.ON || step.op() == WheelPreset.Op.TOGGLE && toggleOn ? "1" : "0") : null;
            case RANGE -> control.form instanceof RangeConfig range && range.getMax() >= range.getMin() ? prefix + BigDecimal.valueOf(snap(range, step.value())).toPlainString() : null;
            case RADIO -> {
                String result = null;
                if (control.form instanceof RadioConfig radio) for (int index = 0; index < radio.getLabels().size(); index++) {
                    if (radioId(radio, index).equals(step.choice())) { result = radio.getLabels().getValueAt(index); break; }
                }
                yield result;
            }
        };
    }
    boolean valid(WheelPreset preset) { return !preset.empty() && (preset.action() == null || index(preset.action()) >= 0) && preset.steps().stream().allMatch(step -> expression(step, false) != null); }
    String label(WheelPreset preset) {
        if (!preset.name().isBlank()) return preset.name();
        if (preset.action() != null) {
            int index = index(preset.action());
            var entries = entries(preset.action().category());
            if (index >= 0 && index < entries.size()) return entries.get(index).name;
            return preset.action().key();
        }
        if (!preset.steps().isEmpty()) { var control = resolve(preset.steps().getFirst()); if (control != null) return control.label; }
        return "—";
    }
}
