package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.api.client.KeyMappingFactory;
import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.ClientModelSettings;
import com.elfmcys.yesstevemodel.client.event.AnimationLockEvent;
import com.elfmcys.yesstevemodel.client.gui.button.AnimationSlider;
import com.elfmcys.yesstevemodel.client.gui.button.ConfigCheckBox;
import com.elfmcys.yesstevemodel.client.gui.button.FlatColorButton;
import com.elfmcys.yesstevemodel.client.gui.button.FlatIconButton;
import com.elfmcys.yesstevemodel.client.gui.custom.AbstractConfig;
import com.elfmcys.yesstevemodel.client.gui.custom.ExtraAnimationButtons;
import com.elfmcys.yesstevemodel.client.gui.custom.configs.CheckboxConfig;
import com.elfmcys.yesstevemodel.client.gui.custom.configs.RadioConfig;
import com.elfmcys.yesstevemodel.client.gui.custom.configs.RangeConfig;
import com.elfmcys.yesstevemodel.client.input.AnimationRouletteKey;
import com.elfmcys.yesstevemodel.client.input.ExtraAnimationKey;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.resource.GeckoLibCache;
import com.elfmcys.yesstevemodel.gpu.Pie;
import com.elfmcys.yesstevemodel.gui.ModelSettingsScreen;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import com.elfmcys.yesstevemodel.mixin.client.ScreenAccessor;
import com.elfmcys.yesstevemodel.molang.parser.ParseException;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.network.message.C2SPlayAnimationPacket;
import com.elfmcys.yesstevemodel.resource.models.ModelProperties;
import com.elfmcys.yesstevemodel.util.data.OrderedStringMap;
import com.google.common.collect.Lists;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.math.NumberUtils;
import org.apache.commons.lang3.tuple.MutablePair;
import org.apache.commons.lang3.tuple.Pair;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class AnimationRouletteScreen extends Screen {
    private static final String SUBMENU_PREFIX = "#";
    private static final String RETURN_KEY = "#return";
    private static final String CONFIG_TITLE_FORMAT = "properties.extra_animation_buttons.%s.config_forms.%d.title";
    private static final String CONFIG_DESC_FORMAT = "properties.extra_animation_buttons.%s.config_forms.%d.description";
    private static final String CONFIG_LABEL_FORMAT = "properties.extra_animation_buttons.%s.config_forms.%d.labels.%d";
    private static final LinkedList<Pair<String, Integer>> navigationStack = Lists.newLinkedList();
    private static String lastModelId = "";
    private int centerX;
    private int centerY;
    private int hoveredIndex = -1;
    private int hoveredConfigIndex = -1;
    private ExtraAnimationButtons currentConfigGroup;
    private Pair<String, Integer> currentNavEntry;
    private int configScrollOffset;
    private int maxConfigScroll;
    @Nullable
    private FlatColorButton scrollUpButton;
    @Nullable
    private FlatColorButton scrollDownButton;
    private final OrderedStringMap<String, String> currentProperties;
    private final Map<String, ExtraAnimationButtons> renderGroups;
    private final Map<String, OrderedStringMap<String, String>> textProperties;
    private final ModelProperties timingConfig;
    private final AnimatableEntity<?> animatableModel;
    private final ModelAssembly renderContext;
    private Screen configParent;
    private int formGeneration;

    public AnimationRouletteScreen(String modelId, ModelAssembly assembly, AnimatableEntity<?> model, String group, Screen parent) {
        this(modelId, assembly, model);
        configParent = parent;
        currentConfigGroup = renderGroups.get(group);
    }

    public AnimationRouletteScreen(Map<String, ExtraAnimationButtons> groups, Map<String, OrderedStringMap<String, String>> properties, ModelAssembly modelAssembly, AnimatableEntity<?> animatableEntity) {
        super(Component.literal("Animation Roulette GUI"));
        renderContext = modelAssembly;
        timingConfig = modelAssembly.getModelData().getModelProperties();
        animatableModel = animatableEntity;
        textProperties = properties;
        renderGroups = groups;
        currentNavEntry = navigationStack.peekLast();
        if (currentNavEntry != null && textProperties.containsKey(currentNavEntry.getLeft())) {
            currentProperties = textProperties.get(currentNavEntry.getLeft());
        } else {
            currentProperties = timingConfig.getExtraAnimation();
            navigationStack.clear();
            navigationStack.add(MutablePair.of("", currentNavEntry == null ? 0 : currentNavEntry.getRight()));
            currentNavEntry = navigationStack.peekLast();
        }
    }

    public AnimationRouletteScreen(String modelId, ModelAssembly modelAssembly, AnimatableEntity<?> animatableEntity) {
        super(Component.literal("Animation Roulette GUI"));
        renderContext = modelAssembly;
        timingConfig = modelAssembly.getModelData().getModelProperties();
        animatableModel = animatableEntity;
        textProperties = timingConfig.getExtraAnimationClassify();
        renderGroups = timingConfig.getExtraAnimationButtons();
        if (!lastModelId.equals(modelId)) {
            navigationStack.clear();
            lastModelId = modelId;
        }
        if (navigationStack.isEmpty()) {
            navigationStack.add(MutablePair.of("", 0));
        }
        currentNavEntry = navigationStack.peekLast();
        if (textProperties.containsKey(currentNavEntry.getLeft())) {
            currentProperties = textProperties.get(currentNavEntry.getLeft());
        } else {
            currentProperties = timingConfig.getExtraAnimation();
            navigationStack.clear();
            navigationStack.add(MutablePair.of("", currentNavEntry.getRight()));
            currentNavEntry = navigationStack.peekLast();
        }
    }

    @Override
    public void init() {
        clearWidgets();
        formGeneration++;
        centerX = width / 2 - 70;
        centerY = height / 2 - 8;
        if (currentProperties.size() < currentNavEntry.getRight() * 8 + 1) {
            currentNavEntry.setValue(0);
        }
        if (currentProperties.size() <= hoveredIndex) {
            hoveredIndex = 0;
        }
        if (configParent != null) {
            centerX = width - 278;
            centerY = Math.max(104, Math.min(height / 2, height - 112));
            addRenderableWidget(new FlatColorButton(centerX + 125, centerY - 70, 145, 22, Component.translatable("gui.yes_steve_model.model.return"), button -> minecraft.gui.setScreen(configParent)));
            addConfigWidgets();
            return;
        }
        if (animatableModel.getEntity() instanceof Player) {
            addRenderableWidget(new FlatColorButton(centerX - 20, centerY - 10, 40, 20, Component.empty(), button -> AnimationLockEvent.toggleLock()) {
                @NotNull
                public Component getMessage() {
                    return AnimationLockEvent.isLocked()
                        ? Component.translatable("gui.yes_steve_model.roulette.lock_on")
                        : Component.translatable("gui.yes_steve_model.roulette.lock_off");
                }
            });
        } else {
            addRenderableWidget(new FlatColorButton(centerX - 20, centerY - 10, 40, 20, Component.translatable("gui.yes_steve_model.roulette.stop"), button -> {
                NetworkHandler.sendToServer(C2SPlayAnimationPacket.createWithIndex(animatableModel.getEntity().getId()));
                onClose();
            }));
        }
        addRenderableWidget(new FlatColorButton(centerX + 125, centerY - 102, 30, 30, Component.literal("<"), button -> previousPage()));
        addRenderableWidget(new FlatColorButton(centerX + 240, centerY - 102, 30, 30, Component.literal(">"), button -> nextPage()));
        addRenderableWidget(new FlatColorButton(centerX + 125, centerY - 70, 145, 22, Component.translatable("gui.yes_steve_model.model.return"), button -> navigateBack()));
        if (currentConfigGroup != null) {
            addConfigWidgets();
        }
    }

    private void addConfigWidgets() {
        scrollUpButton = new FlatColorButton(centerX + 242, centerY - 46, 28, 60, Component.literal("↑"), button -> {
            scrollConfigUp(50);
            if (configScrollOffset == 0 && scrollUpButton != null) {
                scrollUpButton.active = false;
            }
            if (scrollDownButton != null) {
                scrollDownButton.active = true;
            }
        });
        scrollDownButton = new FlatColorButton(centerX + 242, centerY + 50, 28, 60, Component.literal("↓"), button -> {
            scrollConfigDown(50);
            if (configScrollOffset == maxConfigScroll && scrollDownButton != null) {
                scrollDownButton.active = false;
            }
            if (scrollUpButton != null) {
                scrollUpButton.active = true;
            }
        });
        addRenderableWidget(scrollUpButton);
        addRenderableWidget(scrollDownButton);
        // Form widgets are added asynchronously, so the layout cursor is shared through single-element arrays.
        int[] yOffset = {-46};
        int[] formIndex = {0};
        for (AbstractConfig config : currentConfigGroup.getConfigForms()) {
            renderConfigFormItem(config, yOffset, formIndex);
        }
    }

    private void renderConfigFormItem(AbstractConfig config, int[] yOffset, int[] formIndex) {
        int generation = formGeneration;
        if (config instanceof CheckboxConfig checkbox) {
            executeExpression(config.getValue(), value -> minecraft.execute(() -> {
                if (generation != formGeneration || minecraft.gui.screen() != this) return;
                addRenderableWidget(createCheckbox(checkbox, value, yOffset, formIndex));
                yOffset[0] += 14;
                formIndex[0]++;
                maxConfigScroll = Math.max(0, yOffset[0] - 110);
            }));
        }
        if (config instanceof RangeConfig range) {
            executeExpression(config.getValue(), value -> minecraft.execute(() -> {
                if (generation != formGeneration || minecraft.gui.screen() != this) return;
                addRenderableWidget(createSlider(range, value, yOffset, formIndex));
                yOffset[0] += 17;
                formIndex[0]++;
                maxConfigScroll = Math.max(0, yOffset[0] - 110);
            }));
        }
        if (config instanceof RadioConfig radio) {
            executeExpression(config.getValue(), value -> minecraft.execute(() -> {
                if (generation != formGeneration || minecraft.gui.screen() != this) return;
                renderRadioGroup(radio, value, yOffset, formIndex);
            }));
        }
    }

    private void renderRadioGroup(RadioConfig radioConfig, String value, int[] yOffset, int[] formIndex) {
        int selectedIndex = Math.round(parseFloatValue(value));
        OrderedStringMap<String, String> labels = radioConfig.getLabels();
        if (selectedIndex < 0 || labels.size() < selectedIndex) {
            selectedIndex = 0;
        }
        int maxLabelWidth = 0;
        for (int i = 0; i < labels.size(); i++) {
            maxLabelWidth = Math.max(maxLabelWidth, font.width(configLabel(formIndex[0], i, labels.getKeyAt(i))) + 16);
        }
        if (maxLabelWidth == 0) {
            maxLabelWidth = 115;
        }
        int columns = Math.max(1, 115 / maxLabelWidth);
        String title = configTitle(radioConfig, formIndex[0]);
        String description = configDescription(radioConfig, formIndex[0]);
        int groupHeight = ((labels.size() - 1) / columns + 1) * 14 + 14;
        FlatIconButton iconButton = new FlatIconButton(centerX + 125, centerY + yOffset[0], groupHeight, Component.literal(title));
        iconButton.setTooltip(Tooltip.create(Component.literal(description)));
        addRenderableWidget(iconButton);
        int rowY = yOffset[0] + 14;
        int optionWidth = Math.round(110.0F / columns);
        for (int idx = 0; idx < labels.size(); idx++) {
            MutableComponent label = Component.literal(configLabel(formIndex[0], idx, labels.getKeyAt(idx)));
            String expression = labels.getValueAt(idx);
            ConfigCheckBox configCheckBox = new ConfigCheckBox(centerX + 127 + optionWidth * (idx % columns), centerY + rowY, optionWidth, label, selected -> {
                executeExpression(expression, null);
                init();
            });
            configCheckBox.setStateTriggered(selectedIndex == idx);
            addRenderableWidget(configCheckBox);
            if (idx % columns == columns - 1) {
                rowY += 14;
            }
        }
        yOffset[0] = yOffset[0] + groupHeight + 3;
        formIndex[0]++;
        maxConfigScroll = Math.max(0, yOffset[0] - 110);
    }

    @NotNull
    private AnimationSlider createSlider(RangeConfig rangeConfig, String value, int[] yOffset, int[] formIndex) {
        String title = configTitle(rangeConfig, formIndex[0]);
        String description = configDescription(rangeConfig, formIndex[0]);
        AnimationSlider slider = new AnimationSlider(centerX + 125, centerY + yOffset[0], Component.literal(title), parseFloatValue(value), animatableModel, rangeConfig.getValue(), rangeConfig.getStep(), rangeConfig.getMin(), rangeConfig.getMax());
        slider.setTooltip(Tooltip.create(Component.literal(description)));
        return slider;
    }

    @NotNull
    private ConfigCheckBox createCheckbox(CheckboxConfig checkboxConfig, String value, int[] yOffset, int[] formIndex) {
        String title = configTitle(checkboxConfig, formIndex[0]);
        String description = configDescription(checkboxConfig, formIndex[0]);
        float parsedValue = parseFloatValue(value);
        ConfigCheckBox configCheckBox = new ConfigCheckBox(centerX + 125, centerY + yOffset[0], Component.literal(title), checked -> {
            executeExpression(checkboxConfig.getValue() + "=" + (checked ? "1" : "0"), null);
        }) {
            @Override
            public void extractContents(GuiGraphicsExtractor guiGraphics) {
                if (WhiteRoundedUi.active()) {
                    WhiteRoundedUi.drawCard(guiGraphics, getX(), getY(), getWidth(), getHeight(), 5.0F, 0, -1, WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE_VARIANT));
                } else {
                    guiGraphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0xEF434242);
                }
                super.extractContents(guiGraphics);
            }
        };
        configCheckBox.setStateTriggered(parsedValue > 0.0F);
        configCheckBox.setTooltip(Tooltip.create(Component.literal(description)));
        return configCheckBox;
    }

    private String configTitle(AbstractConfig config, int formIndex) {
        return ModelMetadataPresenter.getLocalizedModelString(renderContext, CONFIG_TITLE_FORMAT.formatted(currentConfigGroup.getId(), formIndex), config.getTitle());
    }

    private String configDescription(AbstractConfig config, int formIndex) {
        return ModelMetadataPresenter.getLocalizedModelString(renderContext, CONFIG_DESC_FORMAT.formatted(currentConfigGroup.getId(), formIndex), config.getDescription());
    }

    private String configLabel(int formIndex, int optionIndex, String fallback) {
        return ModelMetadataPresenter.getLocalizedModelString(renderContext, CONFIG_LABEL_FORMAT.formatted(currentConfigGroup.getId(), formIndex, optionIndex), fallback);
    }

    private float parseFloatValue(String value) {
        if ("null".equals(value)) {
            return 0.0F;
        }
        if (NumberUtils.isParsable(value)) {
            return Float.parseFloat(value);
        }
        if (BooleanUtils.toBooleanObject(value) != null) {
            return BooleanUtils.toBoolean(value) ? 1.0F : 0.0F;
        }
        return 0.0F;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor guiGraphics) {
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor guiGraphics) {
        int mouseX = guiGraphics.mouseX();
        int mouseY = guiGraphics.mouseY();
        float partialTick = guiGraphics.partialTicks();
        boolean whiteRounded = WhiteRoundedUi.active();
        if (configParent == null) {
            Component path = Component.translatable("gui.yes_steve_model.roulette.path", StringUtils.joinWith(" > ", navigationStack.stream().map(entry -> entry.getLeft()).toArray()));
            if (whiteRounded) {
                int pathWidth = font.width(path) + 14;
                WhiteRoundedUi.drawCard(guiGraphics, centerX + 195 - pathWidth / 2, centerY - 103, pathWidth, 14, 7.0F, 1, -1, WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE));
                guiGraphics.text(font, path, centerX + 195 - font.width(path) / 2, centerY - 100, WhiteRoundedUi.color(WhiteRoundedUi.INK), false);
            } else {
                guiGraphics.centeredText(font, path, centerX + 195, centerY - 100, 0xFFFFFFFF);
            }
            renderRadialBackground(guiGraphics, mouseX, mouseY);
            renderRadialButtons(guiGraphics);
            renderPageInfo(guiGraphics);
        } else {
            String groupName = currentConfigGroup.getName();
            if (whiteRounded) {
                int titleWidth = font.width(groupName) + 16;
                WhiteRoundedUi.drawCard(guiGraphics, centerX + 197 - titleWidth / 2, centerY - 91, titleWidth, 15, 7.5F, 1, -1, WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE));
                guiGraphics.text(font, groupName, centerX + 197 - font.width(groupName) / 2, centerY - 88, WhiteRoundedUi.color(WhiteRoundedUi.INK), false);
            } else {
                guiGraphics.centeredText(font, groupName, centerX + 197, centerY - 88, 0xFFF3EFE0);
            }
        }
        for (Renderable renderable : ((ScreenAccessor) this).ysm$getRenderables()) {
            if (!(renderable instanceof ISpecialWidget)) {
                renderable.extractRenderState(guiGraphics);
            }
        }
        guiGraphics.enableScissor(0, centerY - 46, width, centerY + 110);
        for (Renderable renderable : ((ScreenAccessor) this).ysm$getRenderables()) {
            if (renderable instanceof ISpecialWidget && renderable instanceof AbstractWidget widget) {
                ScreenRenderHelper.extractScrolledWidget(widget, guiGraphics, mouseX, mouseY, partialTick, 0, configScrollOffset);
            }
        }
        guiGraphics.disableScissor();
        renderHoverTooltip(guiGraphics, mouseX, mouseY);
    }

    private void renderHoverTooltip(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY) {
        if (-1 < hoveredIndex && hoveredIndex < currentProperties.size()) {
            String description = ModelMetadataPresenter.getLocalizedModelString(renderContext, "properties.extra_animation.%s.desc".formatted(currentProperties.getKeyAt(hoveredIndex)), "");
            if (StringUtils.isNotBlank(description)) {
                guiGraphics.setTooltipForNextFrame(font, font.split(Component.literal(description), 240), mouseX, mouseY);
            }
        }
    }

    private void executeExpression(String expression, @Nullable Consumer<String> consumer) {
        try {
            if (consumer == null) {
                ClientModelSettings.applyControl(animatableModel, expression);
            } else {
                animatableModel.executeExpression(GeckoLibCache.parseSimpleExpression(expression), true, false, consumer);
            }
        } catch (ParseException e) {
            YesSteveModel.LOGGER.error(e);
        }
    }

    private void renderPageInfo(GuiGraphicsExtractor guiGraphics) {
        String label = String.format("%d/%d", currentNavEntry.getRight() + 1, (currentProperties.size() - 1) / 8 + 1);
        if (WhiteRoundedUi.active()) {
            WhiteRoundedUi.drawCard(guiGraphics, centerX + 157, centerY - 87, 81, 15, 7.5F, 1, -1, WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE));
            guiGraphics.text(font, label, centerX + 197 - font.width(label) / 2, centerY - 83, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY), false);
        } else {
            guiGraphics.fill(centerX + 157, centerY - 87, centerX + 238, centerY - 72, 0xCF000000);
            guiGraphics.centeredText(font, label, centerX + 197, centerY - 83, 0xFF000000 | TextColor.AQUA.getValue());
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalDelta, double delta) {
        if (delta < 0.0) {
            if (mouseX < centerX + 110) {
                nextPage();
                return true;
            }
            scrollConfigDown(20);
            return true;
        }
        if (delta <= 0.0) {
            return false;
        }
        if (mouseX < centerX + 110) {
            previousPage();
            return true;
        }
        scrollConfigUp(20);
        return true;
    }

    private void previousPage() {
        currentNavEntry.setValue(Math.max(0, currentNavEntry.getRight() - 1));
    }

    private void nextPage() {
        if (currentProperties.size() > (currentNavEntry.getRight() + 1) * 8) {
            currentNavEntry.setValue(currentNavEntry.getRight() + 1);
        }
    }

    private void scrollConfigUp(int amount) {
        configScrollOffset = Math.max(0, configScrollOffset - amount);
    }

    private void scrollConfigDown(int amount) {
        configScrollOffset = Math.min(maxConfigScroll, configScrollOffset + amount);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (-1 < hoveredIndex && hoveredIndex < currentProperties.size()) {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK));
            String key = currentProperties.getKeyAt(hoveredIndex);
            if (RETURN_KEY.equals(key)) {
                navigateBack();
            } else if (key.startsWith(SUBMENU_PREFIX)) {
                navigateToSubmenu(key);
            } else {
                playAnimation(key);
            }
        } else if (-1 < hoveredConfigIndex && hoveredConfigIndex < currentProperties.size()) {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK));
            String value = currentProperties.getValueAt(hoveredConfigIndex);
            if (value.startsWith(SUBMENU_PREFIX)) {
                String group = value.substring(SUBMENU_PREFIX.length());
                if (renderGroups.containsKey(group)) {
                    Minecraft.getInstance().gui.setScreen(new ModelSettingsScreen(renderContext, animatableModel, this, group));
                }
            }
        }
        for (GuiEventListener listener : children()) {
            double scrolledMouseY = mouseY;
            if (listener instanceof ISpecialWidget) {
                scrolledMouseY = mouseY + configScrollOffset;
            }
            if (listener.mouseClicked(new MouseButtonEvent(mouseX, scrolledMouseY, event.buttonInfo()), doubleClick)) {
                setFocused(listener);
                if (button == InputConstants.MOUSE_BUTTON_LEFT) {
                    setDragging(true);
                    return true;
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (KeyMappingFactory.isActiveAndMatches(AnimationRouletteKey.KEY_ROULETTE, event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    private void playAnimation(String animation) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (NetworkHandler.isClientConnected()) {
            Pair<String, Integer> navEntry = navigationStack.peekLast();
            String group = "";
            if (navEntry != null && StringUtils.isNotBlank(navEntry.getLeft())) {
                group = navEntry.getLeft();
            }
            Entity entity = animatableModel.getEntity();
            if (entity instanceof Player) {
                NetworkHandler.sendToServer(new C2SPlayAnimationPacket(hoveredIndex, group));
            } else {
                NetworkHandler.sendToServer(new C2SPlayAnimationPacket(hoveredIndex, group, entity.getId()));
            }
        } else if (player != null) {
            PlayerCapability.get(player).ifPresent(cap -> cap.requestModelSwitch(animation));
        }
        if (player != null && GeneralConfig.PRINT_ANIMATION_ROULETTE_MSG.get()) {
            player.sendSystemMessage(Component.translatable("message.yes_steve_model.model.animation_roulette.play", animation));
        }
        Minecraft.getInstance().gui.setScreen(null);
    }

    private void navigateToSubmenu(String key) {
        if (navigationStack.size() > 5) {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null) {
                player.sendSystemMessage(Component.translatable("gui.yes_steve_model.roulette.too_long"));
            }
            return;
        }
        String group = key.substring(SUBMENU_PREFIX.length());
        if (textProperties.get(group) != null) {
            navigationStack.addLast(MutablePair.of(group, 0));
            Minecraft.getInstance().gui.setScreen(new AnimationRouletteScreen(renderGroups, textProperties, renderContext, animatableModel));
        }
    }

    private void navigateBack() {
        if (navigationStack.size() > 1) {
            navigationStack.removeLast();
            Minecraft.getInstance().gui.setScreen(new AnimationRouletteScreen(renderGroups, textProperties, renderContext, animatableModel));
            return;
        }
        Minecraft.getInstance().gui.setScreen(null);
    }

    public static void setInitialSubmenu(String str) {
        navigationStack.clear();
        navigationStack.addLast(MutablePair.of("", 0));
        navigationStack.addLast(MutablePair.of(str, 0));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void renderRadialButtons(GuiGraphicsExtractor guiGraphics) {
        float angle = (float) (Math.PI / 8);
        int remaining = currentProperties.size() - currentNavEntry.getRight() * 8;
        boolean whiteRounded = WhiteRoundedUi.active();
        for (int i = 0; i < Math.min(8, remaining); i++) {
            int index = i + currentNavEntry.getRight() * 8;
            int x = (int) (centerX + 65.0F * Mth.cos(angle));
            int labelY = (int) (centerY + 65.0F * Mth.sin(angle) - 4.5F);
            String label = currentProperties.getValueAt(index);
            boolean isSubmenu = currentProperties.getKeyAt(index).startsWith(SUBMENU_PREFIX);
            if (label.startsWith(SUBMENU_PREFIX)) {
                String group = label.substring(SUBMENU_PREFIX.length());
                if (renderGroups.containsKey(group)) {
                    label = renderGroups.get(group).getName();
                    int gearX = (int) (centerX + 35.0F * Mth.cos(angle));
                    int gearY = (int) (centerY + 35.0F * Mth.sin(angle) - 4.5F);
                    if (whiteRounded) {
                        int gearColor = hoveredConfigIndex == index ? WhiteRoundedUi.ON_PRIMARY : WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY);
                        guiGraphics.text(font, "⚙", gearX - font.width("⚙") / 2, gearY, gearColor, false);
                    } else {
                        guiGraphics.centeredText(font, Component.literal("⚙").withStyle(ChatFormatting.BOLD, ChatFormatting.GOLD), gearX, gearY, 0xFFFFFFFF);
                    }
                }
            }
            if (StringUtils.isNoneBlank(label)) {
                renderWrappedLabel(guiGraphics, Component.literal(animationLabel(index, label)), x, labelY, isSubmenu);
            } else {
                String fallback = animationLabel(index, String.valueOf(index));
                if (whiteRounded) {
                    guiGraphics.text(font, fallback, x - font.width(fallback) / 2, labelY - 8, WhiteRoundedUi.color(WhiteRoundedUi.INK), false);
                } else {
                    guiGraphics.centeredText(font, Component.literal(fallback), x, labelY - 8, 0xFFF3EFE0);
                }
            }
            if (currentNavEntry.getRight() == 0 && navigationStack.size() == 1) {
                renderKeyBindings(guiGraphics, index, x, labelY);
            }
            angle += (float) (Math.PI / 4);
        }
    }

    private void renderKeyBindings(GuiGraphicsExtractor guiGraphics, int slotIndex, int x, int y) {
        boolean whiteRounded = WhiteRoundedUi.active();
        MutableComponent label = whiteRounded ? Component.literal("[ ") : Component.literal("[ ").withStyle(ChatFormatting.YELLOW);
        KeyMapping keyMapping = ExtraAnimationKey.KEY_MAPPINGS.get(slotIndex);
        if (keyMapping.isUnbound()) {
            label.append(Component.translatable("key.yes_steve_model.extra_animation.none"));
        } else {
            label.append(keyMapping.getTranslatedKeyMessage());
        }
        label.append(" ]");
        if (whiteRounded) {
            guiGraphics.text(font, label, x - font.width(label) / 2, y + 4, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY), false);
        } else {
            guiGraphics.centeredText(font, label, x, y + 4, 0xFFF3EFE0);
        }
    }

    private void renderWrappedLabel(GuiGraphicsExtractor guiGraphics, MutableComponent component, int x, int y, boolean isSubmenu) {
        boolean whiteRounded = WhiteRoundedUi.active();
        if (isSubmenu && !whiteRounded) {
            component = component.withStyle(ChatFormatting.RED);
        }
        List<FormattedCharSequence> lines = font.split(component, 50);
        int lineY = y - lines.size() * 9 + 2;
        if (currentNavEntry.getRight() != 0 || navigationStack.size() > 1) {
            lineY += 9;
        }
        int textColor = whiteRounded ? WhiteRoundedUi.color(isSubmenu ? WhiteRoundedUi.DANGER : WhiteRoundedUi.INK) : 0xFFF3EFE0;
        for (FormattedCharSequence line : lines) {
            guiGraphics.text(font, line, x - font.width(line) / 2, lineY, textColor, !whiteRounded);
            lineY += 9;
        }
    }

    private String animationLabel(int index, String fallback) {
        return ModelMetadataPresenter.getLocalizedModelString(renderContext, "properties.extra_animation.%s".formatted(currentProperties.getKeyAt(index)), fallback);
    }

    private void renderRadialBackground(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY) {
        if (currentProperties.isEmpty()) {
            return;
        }
        float pointerAngle = (float) Mth.atan2(mouseY - centerY, mouseX - centerX);
        if (pointerAngle < 0.0F) {
            pointerAngle += (float) (Math.PI * 2);
        }
        float pointerRadius = Mth.sqrt(Mth.square(mouseY - centerY) + Mth.square(mouseX - centerX));
        boolean hoveredAny = false;
        boolean hoveredConfig = false;
        boolean whiteRounded = WhiteRoundedUi.active();
        for (int i = 0; i < Math.min(8, currentProperties.size() - currentNavEntry.getRight() * 8); i++) {
            float startAngle = (float) (Math.PI / 4) * i + 0.034906585F;
            float endAngle = (float) (Math.PI / 4) * (i + 1) - 0.034906585F;
            int index = i + currentNavEntry.getRight() * 8;
            boolean isSubmenu = currentProperties.getValueAt(index).startsWith(SUBMENU_PREFIX);
            hoveredAny = checkRadialHover(startAngle, pointerAngle, endAngle, pointerRadius, hoveredAny, isSubmenu, i, guiGraphics);
            boolean isGearSliceHovered = startAngle < pointerAngle && pointerAngle < endAngle && 20.0F < pointerRadius && pointerRadius < 50.0F;
            if (isSubmenu) {
                if (isGearSliceHovered) {
                    drawRadialSegment(guiGraphics, 25.0F, 50.0F, startAngle, endAngle, whiteRounded ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : 0xF000CEFF);
                    hoveredConfig = true;
                    hoveredConfigIndex = index;
                } else {
                    drawRadialSegment(guiGraphics, 25.0F, 50.0F, startAngle, endAngle, whiteRounded ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_CONTAINER_HIGH) : 0x7000CEFF);
                }
            }
        }
        if (!hoveredAny) {
            hoveredIndex = -1;
        }
        if (!hoveredConfig) {
            hoveredConfigIndex = -1;
        }
    }

    private boolean checkRadialHover(float startAngle, float pointerAngle, float endAngle, float pointerRadius, boolean alreadyHovered, boolean isSubmenu, int index, GuiGraphicsExtractor guiGraphics) {
        boolean isHovered = startAngle < pointerAngle && pointerAngle < endAngle && 50.0F < pointerRadius && pointerRadius < 100.0F;
        if (isHovered) {
            alreadyHovered = true;
            hoveredIndex = index + currentNavEntry.getRight() * 8;
        }
        boolean whiteRounded = WhiteRoundedUi.active();
        int hoverFill = whiteRounded ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY_CONTAINER) : 0xF0FFB100;
        int idleFill = whiteRounded ? WhiteRoundedUi.color(0xF2FFFFFF) : 0x90000000;
        if (isHovered && index < currentProperties.size()) {
            if (isSubmenu) {
                drawRadialSegment(guiGraphics, 50.0F, 105.0F, startAngle, endAngle, hoverFill);
                drawRadialSegment(guiGraphics, 25.0F, 50.0F, startAngle, endAngle, idleFill);
            } else {
                drawRadialSegment(guiGraphics, 25.0F, 105.0F, startAngle, endAngle, hoverFill);
            }
            if (whiteRounded) {
                drawRadialSegment(guiGraphics, 102.5F, 105.0F, startAngle, endAngle, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY));
            }
        } else {
            drawRadialSegment(guiGraphics, 25.0F, 105.0F, startAngle, endAngle, idleFill);
            if (whiteRounded) {
                drawRadialSegment(guiGraphics, 103.5F, 105.0F, startAngle, endAngle, WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE));
            }
        }
        return alreadyHovered;
    }

    private void drawRadialSegment(GuiGraphicsExtractor guiGraphics, float innerRadius, float outerRadius, float startAngle, float endAngle, int color) {
        Pie.draw(guiGraphics, centerX, centerY, innerRadius, outerRadius, startAngle, endAngle, color);
    }
}
