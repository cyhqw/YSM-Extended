package com.elfmcys.yesstevemodel.client.gui.layout;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.gui.DefaultUiTheme;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.resources.ResourceLocation;

import java.io.Reader;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/** Resource-pack editable geometry, palette and motion; rounded themes provide their own default palette. */
public final class GalleryStyle {
    public static final ResourceLocation RESOURCE = ResourceLocation.fromNamespaceAndPath(YesSteveModel.MOD_ID, "gui/model_gallery.json");
    private static final Pattern ARGB = Pattern.compile("[a-fA-F0-9]{8}");
    private final Map<String, Float> dimensions = new HashMap<>();
    private final Map<String, Integer> colors = new HashMap<>();
    private final Map<String, Rect> regions = new HashMap<>();
    private final JsonObject motion;
    private final boolean motionEnabled;

    public GalleryStyle(JsonObject json) {
        // Decode the resource pack once. Drawing a card only needs primitive lookups.
        json.getAsJsonObject("layout").entrySet().forEach(entry -> {
            float value = entry.getValue().getAsFloat();
            if (!Float.isFinite(value) || value < 0) throw new IllegalArgumentException("Invalid gallery dimension: " + entry.getKey());
            dimensions.put(entry.getKey(), value);
        });
        for (String key : new String[]{"width", "height", "cardWidth", "cardHeight", "treeRowHeight", "chainLinks"})
            if (number(key) < 1) throw new IllegalArgumentException("Gallery dimension must be positive: " + key);
        json.getAsJsonObject("regions").entrySet().forEach(entry -> {
            var array = entry.getValue().getAsJsonArray();
            Rect bounds = new Rect(array.get(0).getAsFloat(), array.get(1).getAsFloat(), array.get(2).getAsFloat(), array.get(3).getAsFloat());
            if (!Float.isFinite(bounds.x + bounds.y + bounds.width + bounds.height) || bounds.width <= 0 || bounds.height <= 0)
                throw new IllegalArgumentException("Invalid gallery region: " + entry.getKey());
            regions.put(entry.getKey(), bounds);
        });
        json.getAsJsonObject("colors").entrySet().forEach(entry -> {
            String hex = entry.getValue().getAsString();
            if (hex.startsWith("#")) hex = hex.substring(1);
            if (!ARGB.matcher(hex).matches()) throw new IllegalArgumentException("Expected AARRGGBB color: " + entry.getKey());
            colors.put(entry.getKey(), Integer.parseUnsignedInt(hex, 16));
        });
        motion = json.getAsJsonObject("motion");
        motionEnabled = motion.get("enabled").getAsBoolean();
        for (String key : new String[]{"view", "hover", "lock", "unlock", "chainFade"}) duration(key);
        for (String key : new String[]{"directory", "disableTree", "browser", "search", "grid", "footer", "disableAction", "previous", "next", "selectAll", "clearSelection", "retry", "returnToModels"}) rect(key);
        if (integer("columns") < 1 || integer("rows") < 1 || integer("columns") * integer("rows") > 64) throw new IllegalArgumentException("Invalid gallery grid");
        Rect grid = rect("grid");
        if (integer("columns") * number("cardWidth") + (integer("columns") - 1) * number("columnGap") > grid.width + .01
                || integer("rows") * number("cardHeight") + (integer("rows") - 1) * number("rowGap") > grid.height + .01)
            throw new IllegalArgumentException("Cards exceed the configured gallery grid");
    }

    public static GalleryStyle load() {
        DefaultUiTheme theme = DefaultUiTheme.configured();
        JsonObject defaults = bundled();
        JsonObject merged = defaults.deepCopy();
        applyPalette(merged.getAsJsonObject("colors"), theme);
        try (Reader reader = Minecraft.getInstance().getResourceManager().openAsReader(RESOURCE)) {
            merge(merged, resourceOverrides(defaults, JsonParser.parseReader(reader).getAsJsonObject()));
            return new GalleryStyle(merged);
        } catch (Exception error) {
            YesSteveModel.LOGGER.warn("[YSM] Invalid gallery resource; using bundled layout", error);
            applyPalette(defaults.getAsJsonObject("colors"), theme);
            return new GalleryStyle(defaults);
        }
    }

    private static void applyPalette(JsonObject colors, DefaultUiTheme theme) {
        colors.addProperty("directory", hex(theme.surface()));
        colors.addProperty("browser", hex(theme.surface()));
        colors.addProperty("card", hex(theme.cell()));
        colors.addProperty("selected", hex(theme.selected()));
        colors.addProperty("button", hex(theme.control()));
        if (!theme.isRounded()) {
            // Keep button fills at the same translucent opacity in hover/danger states.
            fadeButtonColors(colors, theme.control() >>> 24);
            return;
        }
        colors.addProperty("text", hex(WhiteRoundedUi.color(WhiteRoundedUi.INK)));
        colors.addProperty("muted", hex(WhiteRoundedUi.color(WhiteRoundedUi.INK_SECONDARY)));
        colors.addProperty("hover", hex(WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER)));
        colors.addProperty("focus", hex(WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY)));
        colors.addProperty("danger", hex(WhiteRoundedUi.color(WhiteRoundedUi.DANGER)));
        colors.addProperty("dangerFocus", hex(WhiteRoundedUi.color(WhiteRoundedUi.DANGER_HOVER)));
        colors.addProperty("error", hex(WhiteRoundedUi.color(WhiteRoundedUi.DANGER)));
        colors.addProperty("disabled", hex(WhiteRoundedUi.color(WhiteRoundedUi.INK_DISABLED)));
        colors.addProperty("treeGuide", hex(WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE)));
        colors.addProperty("treeSource", hex(WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY)));
        colors.addProperty("treeFolder", hex(WhiteRoundedUi.color(WhiteRoundedUi.ACCENT_YELLOW)));
        colors.addProperty("treeFolderShade", hex(WhiteRoundedUi.color(WhiteRoundedUi.WARNING_DARK)));
    }

    private static void fadeButtonColors(JsonObject colors, int alpha) {
        for (String key : new String[]{"hover", "danger", "dangerFocus", "focus"}) {
            int color = Integer.parseUnsignedInt(colors.get(key).getAsString(), 16);
            colors.addProperty(key, hex((alpha << 24) | (color & 0xFFFFFF)));
        }
    }

    private static String hex(int argb) {
        return String.format("%08X", argb);
    }

    /**
     * Drops values that a resource only copied from the bundled file. A resource pack may copy the
     * whole gallery file to change one setting; its untouched dark palette must not replace the
     * rounded theme defaults. Partial objects are explicit overrides and are kept as written.
     */
    static JsonObject resourceOverrides(JsonObject defaults, JsonObject resource) {
        JsonObject overrides = new JsonObject();
        for (Map.Entry<String, JsonElement> entry : resource.entrySet()) {
            String key = entry.getKey();
            JsonElement value = entry.getValue();
            JsonElement base = defaults.get(key);
            if (value.isJsonObject() && base != null && base.isJsonObject()) {
                JsonObject baseObject = base.getAsJsonObject();
                JsonObject valueObject = value.getAsJsonObject();
                JsonObject nested = valueObject.keySet().containsAll(baseObject.keySet())
                        ? resourceOverrides(baseObject, valueObject) : valueObject;
                if (nested.size() > 0) overrides.add(key, nested.deepCopy());
            } else if (base == null || !base.equals(value)) {
                overrides.add(key, value.deepCopy());
            }
        }
        return overrides;
    }

    private static JsonObject bundled() {
        try (Reader reader = new java.io.InputStreamReader(Objects.requireNonNull(
                GalleryStyle.class.getResourceAsStream("/assets/yes_steve_model/gui/model_gallery.json")), java.nio.charset.StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (Exception missing) { throw new IllegalStateException("Missing bundled gallery layout", missing); }
    }
    static void merge(JsonObject base, JsonObject overrides) {
        overrides.entrySet().forEach(entry -> {
            if (entry.getValue().isJsonObject() && base.has(entry.getKey()) && base.get(entry.getKey()).isJsonObject())
                merge(base.getAsJsonObject(entry.getKey()), entry.getValue().getAsJsonObject());
            else base.add(entry.getKey(), entry.getValue().deepCopy());
        });
    }

    public int integer(String key) { return (int) number(key); }
    public float number(String key) { return dimensions.get(key); }
    public int color(String key) { return colors.get(key); }
    public boolean motionEnabled() { return motionEnabled; }
    public long duration(String key) {
        return motionEnabled ? Math.clamp(motion.get(key).getAsLong(), 0, 2000) : 0;
    }
    public Rect rect(String key) { return Objects.requireNonNull(regions.get(key), key); }
    public Frame fit(int width, int height) {
        float scale = Math.min(1, Math.min(Math.max(1, width - 12) / number("width"), Math.max(1, height - 42) / number("height")));
        return new Frame(Math.round((width - number("width") * scale) / 2), Math.round((height - number("height") * scale) / 2), scale);
    }
    public Layout layout(int width, int height) {
        Frame frame = fit(width, height);
        Map<String, ScreenRectangle> regions = new HashMap<>();
        for (String key : this.regions.keySet()) {
            Rect bounds = rect(key);
            regions.put(key, new ScreenRectangle(frame.x(bounds.x()), frame.y(bounds.y()),
                    frame.size(bounds.width()), frame.size(bounds.height())));
        }
        return new Layout(frame, grid(frame, regions.get("grid")), Map.copyOf(regions));
    }

    public Grid grid(Frame frame) {
        Rect bounds = rect("grid");
        return grid(frame, new ScreenRectangle(frame.x(bounds.x()), frame.y(bounds.y()),
                frame.size(bounds.width()), frame.size(bounds.height())));
    }

    private Grid grid(Frame frame, ScreenRectangle bounds) {
        float cardScale = Math.max(frame.scale(), Math.min(1, number("minimumCardScale")));
        int gridWidth = bounds.width();
        int gridHeight = bounds.height();
        // Rounding each card and gap up can make an entire row or column stop fitting.
        int cardWidth = Math.clamp((int) (number("cardWidth") * cardScale), 1, gridWidth);
        int cardHeight = Math.clamp((int) (number("cardHeight") * cardScale), 1, gridHeight);
        int columnGap = (int) (number("columnGap") * frame.scale());
        int rowGap = (int) (number("rowGap") * frame.scale());
        int columns = Math.min((gridWidth + columnGap) / (cardWidth + columnGap), integer("columns"));
        int rows = Math.min((gridHeight + rowGap) / (cardHeight + rowGap), integer("rows"));
        return new Grid(bounds.left(), bounds.top(), gridWidth, gridHeight, columns, rows, cardWidth, cardHeight, columnGap, rowGap);
    }
    public record Layout(Frame frame, Grid grid, Map<String, ScreenRectangle> regions) {
        public ScreenRectangle region(String key) { return regions.get(key); }

        public boolean containsBrowser(double x, double y) {
            ScreenRectangle browser = region("browser");
            return x >= browser.left() && x < browser.right() && y >= browser.top() && y < browser.bottom();
        }
    }

    public record Grid(int x, int y, int width, int height, int columns, int rows,
                       int cardWidth, int cardHeight, int columnGap, int rowGap) {
        public int right() { return x + width; }
        public int bottom() { return y + height; }
        public int pageSize() { return columns * rows; }
        public int cardX(int index) { return x + index % columns * (cardWidth + columnGap); }
        public int cardY(int index) { return y + index / columns * (cardHeight + rowGap); }
    }
    public record Rect(float x, float y, float width, float height) {
        public boolean contains(double px, double py) { return px >= x && px < x + width && py >= y && py < y + height; }
    }
    public record Frame(int x, int y, float scale) {
        public double localX(double screenX) { return (screenX - x) / scale; }
        public double localY(double screenY) { return (screenY - y) / scale; }
        public int x(float local) { return x + Math.round(local * scale); }
        public int y(float local) { return y + Math.round(local * scale); }
        public int size(float local) { return Math.max(1, Math.round(local * scale)); }
    }
}
