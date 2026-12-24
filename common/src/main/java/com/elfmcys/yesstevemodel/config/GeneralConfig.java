package com.elfmcys.yesstevemodel.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public class GeneralConfig {

    public static ModConfigSpec.ConfigValue<java.util.List<? extends String>> DISABLED_MODELS;

    public static ModConfigSpec.BooleanValue DISCLAIMER_SHOW;

    public static ModConfigSpec.BooleanValue PRINT_ANIMATION_ROULETTE_MSG;

    public static ModConfigSpec.BooleanValue DISABLE_SELF_MODEL;

    public static ModConfigSpec.BooleanValue DISABLE_OTHER_MODEL;

    public static ModConfigSpec.BooleanValue DISABLE_SELF_HANDS;

    public static ModConfigSpec.BooleanValue DISABLE_PROJECTILE_MODEL;

    public static ModConfigSpec.BooleanValue DISABLE_VEHICLE_MODEL;

    public static ModConfigSpec.BooleanValue DISABLE_EXTERNAL_FP_ANIM;

    public static ModConfigSpec.BooleanValue DISABLE_MODEL_SWITCH_EFFECT;

    public static ModConfigSpec.DoubleValue SOUND_VOLUME;

    public static ModConfigSpec.BooleanValue SHOW_MODEL_ID_FIRST;

    public static ModConfigSpec.BooleanValue SOPHISTICATEDBACKPACK;

    public static ModConfigSpec.BooleanValue PARCOOL;

    public static ModConfigSpec.BooleanValue ON_DEMAND_MODEL_TRANSFER;

    public static ModConfigSpec.IntValue MODEL_DECOMPRESSION_LIMIT_MIB;
    public static ModConfigSpec.IntValue RETAINED_MODEL_BUDGET_MIB;
    public static ModConfigSpec.IntValue RETAINED_MODEL_MIN_LOAD_MILLIS;

    public static ModConfigSpec.BooleanValue OFFSCREEN_ANIMATION_THROTTLE;

    public static ModConfigSpec.BooleanValue FORCE_CLIENT_MODE;

    public static ModConfigSpec.DoubleValue HANDSHAKE_TIMEOUT;

    public static ModConfigSpec.DoubleValue SEARCH_SUGGESTION_COUNT;

    public static ModConfigSpec.BooleanValue BLUR_GUI;
    public static ModConfigSpec.DoubleValue PANEL_TRANSPARENCY;
    public static final int MAX_PANEL_TRANSPARENCY = 70;

    public enum DefaultUiMode { WINDOWED, FULLSCREEN }

    public static ModConfigSpec.EnumValue<DefaultUiMode> DEFAULT_UI_MODE;

    public enum UiStyle { DEFAULT, ROUNDED }

    private static ModConfigSpec.ConfigValue<String> UI_STYLE;

    private static boolean isRoundedStyle(String name) {
        // Accept saved names from both previous rounded themes.
        return UiStyle.ROUNDED.name().equalsIgnoreCase(name) || "MODERN_TRANSLUCENT".equalsIgnoreCase(name)
                || "WHITE_ROUNDED".equalsIgnoreCase(name);
    }

    public static UiStyle uiStyle() {
        return UI_STYLE != null && isRoundedStyle(UI_STYLE.get()) ? UiStyle.ROUNDED : UiStyle.DEFAULT;
    }

    public static void setUiStyle(UiStyle style) {
        UI_STYLE.set(style.name());
        UI_STYLE.save();
    }

    public static boolean isRoundedUi() {
        return uiStyle() == UiStyle.ROUNDED;
    }

    public static ModConfigSpec.DoubleValue WHEEL_HOLD_MS;
    public static ModConfigSpec.BooleanValue DISABLE_WHEEL_CHANGE_CAMERA;

    public static boolean canDisableModel(String id) {
        return id != null && !id.isBlank() && !"default".equals(id);
    }

    /** Shared by the client and its integrated server; never contains the required default model. */
    public static java.util.List<? extends String> disabledModels() {
        return DISABLED_MODELS == null ? java.util.List.of()
                : DISABLED_MODELS.get().stream().filter(GeneralConfig::canDisableModel).toList();
    }

    public static boolean isModelDisabled(String id) {
        return canDisableModel(id) && DISABLED_MODELS != null && DISABLED_MODELS.get().contains(id);
    }

    public static ModConfigSpec buildSpec() {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        defineGeneral(builder);
        ExtraPlayerRenderConfig.define(builder);
        LoadingStateConfig.define(builder);
        return builder.build();
    }

    public static void defineGeneral(ModConfigSpec.Builder builder) {
        builder.push("general");
        builder.comment("Model IDs disabled on this client and its integrated server, including builtin, custom and server models.",
                "Disabled models use vanilla rendering and skip model loading. The required default model cannot be disabled.");
        DISABLED_MODELS = builder.defineListAllowEmpty("DisabledModels", java.util.List.of(),
                () -> "", value -> value instanceof String id && canDisableModel(id));
        builder.comment("Whether to display disclaimer GUI");
        DISCLAIMER_SHOW = builder.define("DisclaimerShow", true);
        builder.comment("Whether to print animation roulette play message");
        PRINT_ANIMATION_ROULETTE_MSG = builder.define("PrintAnimationRouletteMsg", false);
        builder.comment("Prevents rendering of self player's model");
        DISABLE_SELF_MODEL = builder.define("DisableSelfModel", false);
        builder.comment("Prevents rendering of other player's model");
        DISABLE_OTHER_MODEL = builder.define("DisableOtherModel", false);
        builder.comment("Prevents rendering of self player's hand");
        DISABLE_SELF_HANDS = builder.define("DisableSelfHands", false);
        builder.comment("Prevents rendering of projectile model");
        DISABLE_PROJECTILE_MODEL = builder.define("DisableProjectileModel", false);
        builder.comment("Prevents rendering of vehicle model");
        DISABLE_VEHICLE_MODEL = builder.define("DisableVehicleModel", false);
        builder.comment("Disable first person animation from other mods.");
        DISABLE_EXTERNAL_FP_ANIM = builder.define("DisableExternalFirstPersonAnim", false);
        builder.comment("Disable the light effect and white flash when a player's YSM model changes.");
        DISABLE_MODEL_SWITCH_EFFECT = builder.define("DisableModelSwitchEffect", false);
        builder.comment("Download missing server models only when needed instead of during synchronization. Takes effect at the next sync.");
        ON_DEMAND_MODEL_TRANSFER = builder.define("OnDemandModelTransfer", false);
        builder.comment("Maximum decoded bytes per model in MiB, also limited to one third of the JVM maximum heap.");
        MODEL_DECOMPRESSION_LIMIT_MIB = builder.defineInRange("ModelDecompressionLimitMiB", 768, 1, 2047);
        builder.comment("Maximum estimated memory retained for complete models between worlds in MiB, limited to one quarter of the JVM maximum heap.",
                "0 disables retention. Eligible equipped models take priority; other models compete by avoided rebuild time per byte.",
                "There is no model count limit.");
        RETAINED_MODEL_BUDGET_MIB = builder.defineInRange("RetainedModelBudgetMiB", 512, 0, 512);
        builder.comment("Retain complete models only when their measured cache read and CPU rebuild take at least this many milliseconds.",
                "Source validation, scheduling and waiting for the default model do not count toward this threshold.");
        RETAINED_MODEL_MIN_LOAD_MILLIS = builder.defineInRange("RetainedModelMinLoadMillis", 100, 0, 60000);
        builder.comment("Sample certified numeric rotation-only offscreen player poses at 10 Hz after two unseen frames.",
                "Your own model (body and hands) and previews are never throttled, regardless of this setting.",
                "Predicates, timeline events and audio keep their normal cadence. Expression/physics models keep the normal path.",
                "Disable to sample eligible poses every frame, including offscreen players.");
        OFFSCREEN_ANIMATION_THROTTLE = builder.define("OffscreenAnimationThrottle", true);
        builder.comment("Always use local models without server synchronization. Reconnect after changing this option.",
                "ForceClientMode was a placeholder in the client-only build; ForceLocalMode enables the explicit override.");
        FORCE_CLIENT_MODE = builder.define("ForceLocalMode", false);
        builder.comment("Seconds to wait for the server to answer the handshake.");
        HANDSHAKE_TIMEOUT = builder.defineInRange("HandshakeTimeout", 5.0d, 1.0d, 60.0d);
        builder.comment("Maximum entries shown at search list.");
        SEARCH_SUGGESTION_COUNT = builder.defineInRange("SearchSuggestionCount", 8.0d, 1.0d, 30.0d);
        BLUR_GUI = builder.define("BlurGui", true);
        builder.comment("Panel background transparency in percent. Zero makes the panels opaque.");
        PANEL_TRANSPARENCY = builder.defineInRange("PanelTransparency", 55d, 0d, MAX_PANEL_TRANSPARENCY);
        builder.comment("Show default settings, animation preview and model info in a centered panel or across the game window.");
        DEFAULT_UI_MODE = builder.defineEnum("DefaultUiMode", DefaultUiMode.WINDOWED);
        builder.comment("Visual style for all YSM user interfaces (DEFAULT classic dark style or ROUNDED style).");
        UI_STYLE = builder.define("UiStyle", UiStyle.ROUNDED.name(), value -> value instanceof String name
                && (UiStyle.DEFAULT.name().equalsIgnoreCase(name) || isRoundedStyle(name)));
        WHEEL_HOLD_MS = builder.defineInRange("WheelHoldMillis", 220d, 100d, 600d);
        builder.comment("Disable moving the camera to face your character when opening the full action wheel with its key.");
        DISABLE_WHEEL_CHANGE_CAMERA = builder.define("DisableWheelChangeCamera", false);
        builder.comment("The amount of volume when the animation is played.");
        SOUND_VOLUME = builder.defineInRange("SoundVolume", 100.0d, 0.0d, 100.0d);
        builder.comment("Whether to display model ID first in the model selection screen, instead of the model name filled in by the model author.");
        SHOW_MODEL_ID_FIRST = builder.define("ShowModelIdFirst", false);
        builder.pop();
        builder.push("Integration");
        SOPHISTICATEDBACKPACK = builder.define("SophisticatedBackpack", true);
        PARCOOL = builder.define("Parcool", false);
        builder.pop();
    }
}
