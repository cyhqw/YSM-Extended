package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.ClientModelBlacklist;
import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.gui.Option;
import com.elfmcys.yesstevemodel.gui.OptionGroup;
import com.elfmcys.yesstevemodel.gui.OptionScreen;
import com.elfmcys.yesstevemodel.gui.components.BooleanOptionRow;
import com.elfmcys.yesstevemodel.model.cache.BuiltinModelSource;
import dev.architectury.platform.Platform;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Disables model IDs from every catalog source on this client. */
public class ModelBlacklistScreen extends OptionScreen {
    private final List<ModelRow> models = new ArrayList<>();
    private Component status;
    private boolean failed;

    public ModelBlacklistScreen(Screen parent) {
        super(text("title"), parent);
    }

    protected BuiltinModelSource openSource() throws IOException {
        return BuiltinModelSource.open(Platform.getConfigFolder().resolve(YesSteveModel.MOD_ID), false);
    }

    protected Map<String, Boolean> availableModels() throws IOException {
        Map<String, Boolean> entries = new TreeMap<>();
        BuiltinModelSource source = openSource();
        for (Path folder : source.tree().modelFolders()) {
            String id = source.root().relativize(folder).toString().replace('\\', '/');
            entries.put(id, !source.allows(folder));
        }
        // An active custom/server model may share an ID with a legacy-disabled builtin.
        ClientModelManager.getCatalogEntries().keySet().forEach(id -> entries.put(id, false));
        ClientModelBlacklist.disabledModels().forEach(id -> entries.putIfAbsent(id, false));
        return entries;
    }

    @Override
    protected void registerGroups() {
        OptionGroup group = new OptionGroup("model_blacklist");
        groups.add(group);
        try {
            for (var entry : availableModels().entrySet()) {
                if (!com.elfmcys.yesstevemodel.config.GeneralConfig.canDisableModel(entry.getKey())) continue;
                ModelRow row = new ModelRow(entry.getKey(), entry.getValue());
                models.add(row);
                group.add(row);
            }
            if (models.isEmpty()) status = text("empty");
        } catch (IOException | RuntimeException error) {
            failed = true;
            status = text("load_failed");
            YesSteveModel.LOGGER.error("[YSM] Failed to list models for the blacklist", error);
        }
    }

    @Override
    protected boolean showTabs() {
        return false;
    }

    @Override
    protected void init() {
        super.init();
        undoBtn.setMessage(text("select_all"));
        applyBtn.setMessage(text("clear"));
        saveBtn.setMessage(text("disable"));
        cancelBtn.setMessage(Component.translatable("gui.back"));
        int buttonWidth = (panelRight - panelLeft - 12) / 4;
        var buttons = List.of(undoBtn, applyBtn, saveBtn, cancelBtn);
        for (int i = 0; i < buttons.size(); i++) {
            buttons.get(i).setX(panelLeft + i * (buttonWidth + 4));
            buttons.get(i).setWidth(buttonWidth);
        }
        updateFooterButtons();
    }

    @Override
    protected void updateFooterButtons() {
        undoBtn.active = models.stream().anyMatch(row -> row.active && !row.getOption().get());
        applyBtn.active = anyDirty();
        saveBtn.active = anyDirty();
    }

    @Override
    protected void onUndo() {
        for (ModelRow row : models) if (row.active) row.getOption().setPending(true);
        selectionChanged();
    }

    @Override
    protected void onApply() {
        super.onUndo();
        selectionChanged();
    }

    @Override
    protected void onSave() {
        List<ModelRow> selected = models.stream().filter(row -> row.active && row.getOption().get()).toList();
        if (selected.isEmpty()) return;
        try {
            int count = ClientModelBlacklist.disableModels(selected.stream().map(row -> row.id).toList());
            ClientModelManager.onModelsDisabled(selected.stream().map(row -> row.id).toList());
            for (ModelRow row : selected) {
                row.getOption().undo();
                row.active = false;
            }
            failed = false;
            status = text("saved", count);
        } catch (RuntimeException error) {
            failed = true;
            status = text("save_failed");
            YesSteveModel.LOGGER.error("[YSM] Failed to save the model blacklist", error);
        }
        updateFooterButtons();
    }

    private void selectionChanged() {
        status = null;
        failed = false;
        updateFooterButtons();
    }

    @Override
    protected void renderDescription(GuiGraphicsExtractor graphics, int descY) {
        Component message = status != null ? status : text("selection",
                models.stream().filter(row -> row.active && row.getOption().get()).count());
        graphics.fill(panelLeft, descY, panelRight, panelBottom, 0x80000000);
        var lines = font.split(message, panelRight - panelLeft - 12);
        for (int i = 0; i < Math.min(3, lines.size()); i++) {
            graphics.text(font, lines.get(i), panelLeft + 6, descY + 2 + i * 10,
                    failed ? 0xFFFF8888 : 0xFFCCCCCC, false);
        }
    }

    private static Component text(String key, Object... arguments) {
        return Component.translatable("gui.yes_steve_model.config.model_blacklist." + key, arguments);
    }

    private final class ModelRow extends BooleanOptionRow {
        private final String id;

        private ModelRow(String id, boolean legacyDisabled) {
            super(0, 0, 0, 22, new Option<>("model_blacklist", () -> false, value -> {}));
            this.id = id;
            active = !legacyDisabled && !ClientModelBlacklist.isDisabled(id);
            setMessage(Component.literal(id));
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
            graphics.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(),
                    active && isHovered() ? 0x90171717 : 0x90000000);
            int labelWidth = getWidth() - (active ? 34 : font.width(state()) + 22);
            graphics.text(font, font.plainSubstrByWidth(getMessage().getString(), Math.max(0, labelWidth)),
                    getX() + 8, getY() + (getHeight() - 8) / 2, active ? -1 : 0xFF888888, false);
            if (active) super.renderControl(graphics, mouseX, mouseY, partialTick);
            else graphics.text(font, state(), getX() + getWidth() - font.width(state()) - 8,
                    getY() + (getHeight() - 8) / 2, 0xFF888888, false);
        }

        private Component state() {
            return text("disabled");
        }

        @Override
        public void onClick(MouseButtonEvent event, boolean doubleClick) {
            if (!active) return;
            option.setPending(!option.get());
            selectionChanged();
        }
    }
}
