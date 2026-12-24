package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.config.ExtraPlayerRenderConfig;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.config.LoadingStateConfig;
import com.elfmcys.yesstevemodel.gui.Option;
import com.elfmcys.yesstevemodel.gui.OptionGroup;
import com.elfmcys.yesstevemodel.gui.OptionScreen;
import com.elfmcys.yesstevemodel.gui.components.BooleanOptionRow;
import com.elfmcys.yesstevemodel.gui.components.EnumOptionRow;
import com.elfmcys.yesstevemodel.gui.components.SliderOptionRow;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

public class ExtraPlayerConfigScreen extends OptionScreen {
    public ExtraPlayerConfigScreen(@Nullable PlayerModelScreen modelScreen) {
        super(Component.literal("YSM-Extended"), modelScreen);
    }

    @Override
    public void onClose() {
        onSave();
    }

    @Override
    public void removed() {
        // Disconnects and other screen replacements bypass onClose.
        onApply();
        super.removed();
    }

    @Override
    protected void init() {
        super.init();
        if (theme.isRounded()) {
            tabButtons.forEach(tab -> tab.setFlat(true));
        }
    }

    @Override
    protected void registerGroups() {
        OptionGroup general = new OptionGroup("general")
                .add(new EnumOptionRow<>(0, 0, 0, 22, new Option<>("ui_style", GeneralConfig::uiStyle, GeneralConfig::setUiStyle),
                        GeneralConfig.UiStyle.values(),
                        style -> Component.translatable(switch (style) {
                            case DEFAULT -> "gui.yes_steve_model.config.ui_style.default";
                            case ROUNDED -> "gui.yes_steve_model.config.ui_style.rounded";
                        })))
                .add(new EnumOptionRow<>(0, 0, 0, 22, Option.ofEnum("default_ui_mode", GeneralConfig.DEFAULT_UI_MODE),
                        GeneralConfig.DefaultUiMode.values(), mode -> Component.translatable(switch (mode) {
                            case WINDOWED -> "gui.yes_steve_model.config.default_ui_mode.windowed";
                            case FULLSCREEN -> "gui.yes_steve_model.config.default_ui_mode.fullscreen";
                        })))
                .add(new BooleanOptionRow(0, 0, 0, 22, Option.ofBoolean("blur_gui", GeneralConfig.BLUR_GUI)))
                .add(new SliderOptionRow(0, 0, 0, 22, Option.ofDouble("sound_volume", GeneralConfig.SOUND_VOLUME), 0.0d, 100.0d, 1.0d, "%"))
                .add(new BooleanOptionRow(0, 0, 0, 22, Option.ofBoolean("disable_self_model", GeneralConfig.DISABLE_SELF_MODEL)))
                .add(new BooleanOptionRow(0, 0, 0, 22, Option.ofBoolean("disable_other_model", GeneralConfig.DISABLE_OTHER_MODEL)))
                .add(new BooleanOptionRow(0, 0, 0, 22, Option.ofBoolean("disable_self_hands", GeneralConfig.DISABLE_SELF_HANDS)))
                .add(new BooleanOptionRow(0, 0, 0, 22, Option.ofBoolean("force_client_mode", GeneralConfig.FORCE_CLIENT_MODE)))
                .add(new SliderOptionRow(0, 0, 0, 22, Option.ofDouble("handshake_timeout", GeneralConfig.HANDSHAKE_TIMEOUT), 1.0d, 60.0d, 1.0d, "s"))
                .add(new SliderOptionRow(0, 0, 0, 22, Option.ofDouble("search_suggestion_count", GeneralConfig.SEARCH_SUGGESTION_COUNT), 1.0d, 30.0d, 1.0d, ""));

        OptionGroup rendering = new OptionGroup("rendering")
                .add(new BooleanOptionRow(0, 0, 0, 22, Option.ofBoolean("disable_player_render", ExtraPlayerRenderConfig.DISABLE_PLAYER_RENDER)))
                .add(new BooleanOptionRow(0, 0, 0, 22, Option.ofBoolean("disable_player_render_third_person", ExtraPlayerRenderConfig.DISABLE_PLAYER_RENDER_THIRD_PERSON)))
                .add(new BooleanOptionRow(0, 0, 0, 22, Option.ofBoolean("disable_projectile_model", GeneralConfig.DISABLE_PROJECTILE_MODEL)))
                .add(new BooleanOptionRow(0, 0, 0, 22, Option.ofBoolean("disable_vehicle_model", GeneralConfig.DISABLE_VEHICLE_MODEL)))
                .add(new BooleanOptionRow(0, 0, 0, 22, Option.ofBoolean("disable_model_switch_effect", GeneralConfig.DISABLE_MODEL_SWITCH_EFFECT)))
                .add(new BooleanOptionRow(0, 0, 0, 22, Option.ofBoolean("disable_external_first_person_anim", GeneralConfig.DISABLE_EXTERNAL_FP_ANIM)));

        OptionGroup misc = new OptionGroup("misc")
                .add(new BooleanOptionRow(0, 0, 0, 22, Option.ofBoolean("disable_wheel_change_camera", GeneralConfig.DISABLE_WHEEL_CHANGE_CAMERA)))
                .add(new SliderOptionRow(0, 0, 0, 22, Option.ofDouble("wheel_hold_ms", GeneralConfig.WHEEL_HOLD_MS), 100, 600, 10, " ms"))
                .add(new BooleanOptionRow(0, 0, 0, 22, Option.ofBoolean("print_animation_roulette_msg", GeneralConfig.PRINT_ANIMATION_ROULETTE_MSG)))
                .add(new BooleanOptionRow(0, 0, 0, 22, Option.ofBoolean("disable_loading_state_screen", LoadingStateConfig.DISABLE_LOADING_STATE_SCREEN)))
                .add(new EnumOptionRow<>(0, 0, 0, 22, Option.ofEnum("loading_state_position", LoadingStateConfig.LOADING_STATE_POSITION), LoadingStateConfig.Position.values()));

        groups.add(general);
        groups.add(rendering);
        groups.add(misc);
    }
}
