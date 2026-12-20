package com.elfmcys.yesstevemodel.gui;

import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.client.gui.ModelMetadataPresenter;
import com.elfmcys.yesstevemodel.client.gui.custom.AbstractConfig;
import com.elfmcys.yesstevemodel.client.gui.custom.ExtraAnimationButtons;
import com.elfmcys.yesstevemodel.client.gui.custom.configs.CheckboxConfig;
import com.elfmcys.yesstevemodel.client.gui.custom.configs.RadioConfig;
import com.elfmcys.yesstevemodel.client.gui.custom.configs.RangeConfig;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.renderer.CustomPlayerRenderer;
import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.client.renderer.RendererManager;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.gui.components.BooleanOptionRow;
import com.elfmcys.yesstevemodel.gui.components.RadioOptionRow;
import com.elfmcys.yesstevemodel.gui.components.SliderOptionRow;
import com.elfmcys.yesstevemodel.gui.components.groups.IdentifiedGroup;
import com.elfmcys.yesstevemodel.gui.molang.MolangOption;
import com.elfmcys.yesstevemodel.util.data.OrderedStringMap;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public class ModelSettingsScreen extends OptionScreen {
    private final ModelAssembly modelAssembly;
    private final AnimatableEntity<?> animatable;
    @Nullable
    private final String initialGroupId;
    private int previewLeft, previewTop, previewRight, previewBottom;
    private float yaw = 200.0f;
    private float pitch = 0.0f;
    private float zoom = 90.0f;
    private float offsetX = 0.0f;
    private float offsetY = 0.0f;
    private boolean draggingPreview;
    private int draggingButton = -1;

    public ModelSettingsScreen(ModelAssembly modelAssembly, AnimatableEntity<?> animatable, @Nullable Screen parent, @Nullable String initialGroupId) {
        super(Component.translatable("gui.yes_steve_model.model_settings.title"), parent);
        this.modelAssembly = modelAssembly;
        this.animatable = animatable;
        this.initialGroupId = initialGroupId;
    }

    @Override
    protected boolean shouldUseCompactTabs(int frameWidth) {
        return frameWidth < 760;
    }

    @Override
    protected int computeRowAreaRight() {
        int tabWidth = compactTabs ? 0 : 116;
        int gap = 10;
        return panelLeft + tabWidth + gap + settingsWidth();
    }

    private int settingsWidth() {
        int tabWidth = compactTabs ? 0 : 116;
        int available = panelRight - panelLeft - tabWidth - 10;
        return Math.min(900, Math.max(1, (int) (available * (compactTabs ? 0.64f : 0.62f))));
    }

    private int previewWidth() {
        int tabWidth = compactTabs ? 0 : 116;
        return Math.max(1, panelRight - panelLeft - tabWidth - 10 - settingsWidth());
    }

    @Override
    protected void init() {
        super.init();
        removeWidget(applyBtn);
        removeWidget(undoBtn);
        removeWidget(cancelBtn);
        applyBtn.setVisible(false);
        undoBtn.setVisible(false);
        cancelBtn.setVisible(false);
        applyBtn.active = false;
        undoBtn.active = false;
        saveBtn.setMessage(Component.translatable("gui.yes_steve_model.config.done"));
        saveBtn.setX(panelRight - saveBtn.getWidth());
        previewLeft = panelRight - previewWidth();
        previewTop = rowAreaTop;
        previewRight = panelRight;
        previewBottom = panelBottom - 34;
        if (initialGroupId != null) {
            for (OptionGroup g : groups) {
                if (g instanceof IdentifiedGroup ig && initialGroupId.equals(ig.id)) {
                    selectGroup(g);
                    break;
                }
            }
        }
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) this.minecraft.gui.setScreen(parentScreen);
    }

    @Override
    protected void registerGroups() {
        List<ExtraAnimationButtons> ordered = new ArrayList<>(modelAssembly.getModelData().getModelProperties().getExtraAnimationButtons().values());
        ordered.sort((a, b) -> a.getId().compareTo(b.getId()));
        for (ExtraAnimationButtons cfgGroup : ordered) {
            IdentifiedGroup g = new IdentifiedGroup(cfgGroup.getId(), groupLabel(cfgGroup));
            int formIndex = 0;
            for (AbstractConfig form : cfgGroup.getConfigForms()) {
                OptionRow<?> row = buildRow(cfgGroup.getId(), formIndex, form);
                if (row != null) g.add(row);
                formIndex++;
            }
            groups.add(g);
        }
    }

    private String groupLabel(ExtraAnimationButtons group) {
        String fallback = group.getName() == null || group.getName().isEmpty() ? group.getId() : group.getName();
        return ModelMetadataPresenter.getLocalizedModelString(modelAssembly, "properties.extra_animation_buttons.%s.name".formatted(group.getId()), fallback);
    }

    @Nullable
    private OptionRow<?> buildRow(String groupId, int formIndex, AbstractConfig form) {
        String title = ModelMetadataPresenter.getLocalizedModelString(modelAssembly, "properties.extra_animation_buttons.%s.config_forms.%d.title".formatted(groupId, formIndex), form.getTitle());
        String desc = ModelMetadataPresenter.getLocalizedModelString(modelAssembly, "properties.extra_animation_buttons.%s.config_forms.%d.description".formatted(groupId, formIndex), form.getDescription());
        if (form instanceof CheckboxConfig cfg) {
            return new BooleanOptionRow(0, 0, 0, 22, MolangOption.ofBoolean(title, desc, animatable, cfg.getValue()));
        }
        if (form instanceof RangeConfig cfg) {
            return new SliderOptionRow(0, 0, 0, 22, MolangOption.ofDouble(title, desc, animatable, cfg.getValue()), cfg.getMin(), cfg.getMax(), cfg.getStep(), "");
        }
        if (form instanceof RadioConfig cfg) {
            OrderedStringMap<String, String> labels = cfg.getLabels();
            List<String> texts = new ArrayList<>(labels.size());
            String[] writeExprs = new String[labels.size()];
            for (int i = 0; i < labels.size(); i++) {
                texts.add(ModelMetadataPresenter.getLocalizedModelString(modelAssembly, "properties.extra_animation_buttons.%s.config_forms.%d.labels.%d".formatted(groupId, formIndex, i), labels.getKeyAt(i)));
                writeExprs[i] = labels.getValueAt(i);
            }
            return new RadioOptionRow(0, 0, 0, 22, MolangOption.ofIndex(title, desc, animatable, cfg.getValue(), writeExprs), texts);
        }
        return null;
    }

    @Override
    protected void renderExtras(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        if (theme.isRounded()) {
            WhiteRoundedUi.drawCard(g, previewLeft, previewTop, previewRight - previewLeft, previewBottom - previewTop, 8.0f, 0, theme.cell(), theme.softEdge());
        } else {
            g.fill(previewLeft, previewTop, previewRight, previewBottom, theme.cell());
        }
        renderPreview(g, partialTick);
    }

    @Override
    protected void renderDescription(GuiGraphicsExtractor g, int descY) {
        if (hoveredRow == null || hoveredRow.getOption() == null) return;
        int descLeft = rowAreaLeft;
        int descRight = rowAreaRight;
        if (theme.isRounded()) {
            WhiteRoundedUi.drawCard(g, descLeft, descY, descRight - descLeft, 28, 6.0f, 0, theme.cell(), theme.softEdge());
        } else {
            g.fill(descLeft, descY, descRight, descY + 28, theme.cell());
        }
        Option<?> option = hoveredRow.getOption();
        g.text(this.font, option.getLabel(), descLeft + 6, descY + 4, theme.ink(), false);
        List<FormattedCharSequence> lines = this.font.split(option.getDescription(), descRight - descLeft - 12);
        if (!lines.isEmpty()) {
            g.text(this.font, lines.get(0), descLeft + 6, descY + 16, theme.muted(), false);
        }
    }

    private void renderPreview(GuiGraphicsExtractor g, float partialTick) {
        if (this.minecraft == null || this.minecraft.player == null) return;
        if (!(animatable instanceof CustomPlayerEntity player)) return;
        CustomPlayerRenderer renderer = RendererManager.getPlayerRenderer();
        if (renderer == null) return;
        g.enableScissor(previewLeft, previewTop, previewRight, previewBottom);
        try {
            float cx = (previewLeft + previewRight) / 2.0f + offsetX;
            float cy = previewTop + (previewBottom - previewTop) * 0.65f + offsetY;
            float scale = windowed ? zoom * Math.min(90.0f, Math.min((previewBottom - previewTop) * 0.37f, (previewRight - previewLeft) * 0.43f)) / 90.0f : zoom;
            ModelPreviewRenderer.renderPlayerPreview(g, cx, cy, scale, pitch, yaw, partialTick, player, renderer);
        } finally {
            g.disableScissor();
        }
        g.nextStratum();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (isInPreview(mouseX, mouseY)) {
            draggingPreview = true;
            draggingButton = button;
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        int button = event.button();
        if (draggingPreview && button == draggingButton) {
            draggingPreview = false;
            draggingButton = -1;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        int button = event.button();
        if (draggingPreview && button == draggingButton) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT) {
                yaw = (float) (yaw + dragX * 1.2);
                pitch = Math.clamp((float) (pitch - dragY * 0.8), -85.0f, 85.0f);
            } else if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
                offsetX = (float) (offsetX + dragX);
                offsetY = (float) (offsetY + dragY);
            }
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalDelta, double delta) {
        if (isInPreview(mouseX, mouseY)) {
            zoom = Math.clamp((float) (zoom * (1.0 + delta * 0.1)), 30.0f, 400.0f);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalDelta, delta);
    }

    private boolean isInPreview(double mouseX, double mouseY) {
        return mouseX >= previewLeft && mouseX < previewRight && mouseY >= previewTop && mouseY < previewBottom;
    }
}
