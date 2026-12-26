package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.gui.UiIcon;
import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.entity.PlayerPreviewEntity;
import com.elfmcys.yesstevemodel.client.gui.button.FlatColorButton;
import com.elfmcys.yesstevemodel.client.gui.button.IconButton;
import com.elfmcys.yesstevemodel.client.gui.button.ModIconButton;
import com.elfmcys.yesstevemodel.client.gui.button.ModelButton;
import com.elfmcys.yesstevemodel.client.gui.button.ModelDisableModeButton;
import com.elfmcys.yesstevemodel.client.gui.layout.GalleryStyle;
import com.elfmcys.yesstevemodel.client.gui.layout.UiMotion;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.util.StringPool;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.DefaultUiTheme;
import com.elfmcys.yesstevemodel.gui.ModernModelInfoScreen;
import com.elfmcys.yesstevemodel.gui.ModernPlayerTextureScreen;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import com.elfmcys.yesstevemodel.resource.models.Metadata;
import com.elfmcys.yesstevemodel.util.FileTypeUtil;
import dev.architectury.platform.Platform;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.social.EntityPortraitWidget;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class PlayerModelScreen extends ModelMenuScreen implements IGuiWidget {
    private final ModelSelectionView selection = new ModelSelectionView(this);
    private final List<AbstractWidget> sharedWidgets = new ArrayList<>();
    private final List<AbstractWidget> stageWidgets = new ArrayList<>();
    private GalleryStyle galleryStyle;
    private DefaultUiTheme appliedTheme;
    private GalleryStyle.Layout layout;
    private UiMotion modeMotion = new UiMotion(0);
    private boolean disableMode;
    private ModelDisableView disableView;
    private ModelDisableModeButton modeButton;
    private boolean catalogDirty;
    private boolean metadataDirty;
    private boolean previewsDirty;

    public int guiLeft;
    public int guiTop;

    public PlayerModelScreen() {
        super(Component.literal("YSM Player Model GUI"));
        ClientModelManager.registerGuiWidget(this);
    }

    public void enterModelDisableMode() {
        setDisableMode(true);
    }

    public void leaveModelDisableMode() {
        setDisableMode(false);
    }

    private void setDisableMode(boolean enabled) {
        if (disableMode == enabled) return;
        if (galleryStyle == null) galleryStyle = GalleryStyle.load();
        if (enabled && disableView == null) disableView = new ModelDisableView(this, galleryStyle);
        boolean focusToggle = modeButton != null && getFocused() == modeButton;
        setFocused(null);
        disableMode = enabled;
        init();
        modeMotion.to(enabled ? 1 : 0, galleryStyle.duration("view"), Util.getMillis());
        if (focusToggle) setFocused(modeButton);
    }

    private boolean isSwitchingMode() {
        return modeMotion.value(Util.getMillis()) != (disableMode ? 1 : 0);
    }

    private void releaseInactiveMode() {
        if (disableMode) {
            selection.releaseCards();
        } else if (disableView != null) {
            disableView.close();
            disableView = null;
        }
    }

    void addGalleryWidget(AbstractWidget widget) {
        addRenderableWidget(widget);
    }

    void addGalleryInput(AbstractWidget widget) {
        addWidget(widget);
    }

    void removeGalleryWidget(AbstractWidget widget) {
        removeWidget(widget);
    }

    private int uiX(String region) { return layout.region(region).left(); }
    private int uiY(String region) { return layout.region(region).top(); }
    private int uiWidth(String region) { return layout.region(region).width(); }
    private int uiHeight(String region) { return layout.region(region).height(); }

    private void fillRegion(GuiGraphicsExtractor graphics, String region, String color) {
        graphics.fill(uiX(region), uiY(region), uiX(region) + uiWidth(region), uiY(region) + uiHeight(region), galleryStyle.color(color));
    }

    private void drawRegionCard(GuiGraphicsExtractor graphics, String region) {
        WhiteRoundedUi.drawCard(graphics, uiX(region), uiY(region), uiWidth(region), uiHeight(region), 10.0F, 3,
                galleryStyle.color(region), WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE));
    }

    private void drawStageCard(GuiGraphicsExtractor graphics, double disableProgress) {
        int baseFill = galleryStyle.color("directory");
        int baseAlpha = baseFill >>> 24;
        // Lighter ambient stage surface in normal mode; transitions seamlessly to full directory panel in disable mode.
        int stageAlpha = Math.round(baseAlpha * (float) (0.72 + 0.28 * disableProgress));
        int fill = (Math.clamp(stageAlpha, 0, 255) << 24) | (baseFill & 0xFFFFFF);
        int border = WhiteRoundedUi.withAlpha(WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE), (float) (0.55 + 0.45 * disableProgress));
        WhiteRoundedUi.drawCard(graphics, uiX("directory"), uiY("directory"), uiWidth("directory"), uiHeight("directory"), 10.0F, 2, fill, border);
    }

    @Override
    public void onClose() {
        if (disableMode) leaveModelDisableMode();
        else if (!isSwitchingMode()) super.onClose();
    }

    public ModelButton createModelButton(int x, int y, boolean isAuthLocked, PlayerPreviewEntity previewEntity, ModelAssembly modelAssembly) {
        return createModelButton(x, y, isAuthLocked, previewEntity, modelAssembly, previewEntity.getModelId());
    }

    public ModelButton createModelButton(int x, int y, boolean isAuthLocked, PlayerPreviewEntity previewEntity, ModelAssembly modelAssembly, String targetModelId) {
        return new ModelButton(x, y, isAuthLocked, previewEntity, modelAssembly, targetModelId, galleryStyle.motionEnabled());
    }

    public Screen createTextureScreen(PlayerModelScreen other, String str, ModelAssembly modelAssembly) {
        return new ModernPlayerTextureScreen(other, str, modelAssembly);
    }

    public Screen createModelInfoScreen(PlayerModelScreen other, ModelAssembly modelAssembly) {
        return new ModernModelInfoScreen(other, modelAssembly);
    }

    public String getParentPath(String path) {
        return ModelListQuery.parentPath(path);
    }

    @Override
    public void init() {
        clearWidgets();
        DefaultUiTheme currentTheme = DefaultUiTheme.configured();
        if (galleryStyle == null || !currentTheme.equals(appliedTheme)) {
            galleryStyle = GalleryStyle.load();
            appliedTheme = currentTheme;
            if (disableView != null) disableView.setStyle(galleryStyle);
        }
        layout = galleryStyle.layout(width, height);
        guiLeft = layout.frame().x();
        guiTop = layout.frame().y();
        initSharedWidgets();
        if (disableMode) {
            disableView.init(layout);
        } else {
            selection.init(galleryStyle, layout, font);
            previewsDirty = false;
            metadataDirty = false;
            catalogDirty = false;
        }
    }

    private void addSharedWidget(AbstractWidget widget) {
        sharedWidgets.add(widget);
        addRenderableWidget(widget);
    }

    private void addStageWidget(AbstractWidget widget) {
        stageWidgets.add(widget);
        addRenderableWidget(widget);
    }

    private void initSharedWidgets() {
        sharedWidgets.clear();
        stageWidgets.clear();
        if (!disableMode) {
            IconButton infoBtn = new IconButton(uiX("info"), uiY("info"), uiWidth("info"), uiHeight("info"), UiIcon.INFO, button -> {
                if (Minecraft.getInstance().player != null) {
                    PlayerCapability.get(Minecraft.getInstance().player).ifPresent(cap -> {
                        ModelAssembly modelAssembly = cap.getModelAssembly();
                        if (modelAssembly.getModelData().getExtraInfo() != null) {
                            Minecraft.getInstance().gui.setScreen(createModelInfoScreen(this, modelAssembly));
                        }
                    });
                }
            });
            infoBtn.setTooltipText("gui.yes_steve_model.model.info");
            addStageWidget(infoBtn);
            IconButton textureBtn = new IconButton(uiX("texture"), uiY("texture"), uiWidth("texture"), uiHeight("texture"), UiIcon.PALETTE,
                    Component.translatable("gui.yes_steve_model.model.texture"), button -> {
                if (Minecraft.getInstance().player != null) {
                    PlayerCapability.get(Minecraft.getInstance().player).ifPresent(cap -> {
                        Minecraft.getInstance().gui.setScreen(createTextureScreen(this, cap.getModelId(), cap.getModelAssembly()));
                    });
                }
            });
            textureBtn.setTooltipText("gui.yes_steve_model.model.texture");
            addStageWidget(textureBtn);
            ModIconButton modIcon = new ModIconButton(uiX("mod"), uiY("mod"), this::onFavoritesChanged);
            modIcon.setWidth(uiWidth("mod"));
            modIcon.setHeight(uiHeight("mod"));
            addStageWidget(modIcon);
            addStageWidget(WhiteRoundedUi.createCheckbox(this.font, uiX("showId"), uiY("showId"), uiWidth("showId"),
                    Component.translatable("gui.yes_steve_model.show_model_id_first"), GeneralConfig.SHOW_MODEL_ID_FIRST.get(), false, selected -> {
                        GeneralConfig.SHOW_MODEL_ID_FIRST.set(selected);
                        GeneralConfig.SHOW_MODEL_ID_FIRST.save();
                    }));
        }
        modeButton = new ModelDisableModeButton(uiX("disableMode"), uiY("disableMode"), uiWidth("disableMode"), uiHeight("disableMode"),
                button -> setDisableMode(!disableMode), disableMode, galleryStyle);
        addSharedWidget(modeButton);
    }

    @Override
    public void removed() {
        if (disableView != null) {
            disableView.close();
            disableView = null;
        }
        disableMode = false;
        modeMotion = new UiMotion(0);
        selection.close();
        super.removed();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        extractBlurredBackground(graphics);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor guiGraphics) {
        int mouseX = guiGraphics.mouseX();
        int mouseY = guiGraphics.mouseY();
        float partialTick = guiGraphics.partialTicks();
        double progress = modeMotion.value(Util.getMillis());
        boolean switching = progress != (disableMode ? 1 : 0);
        if (!switching) releaseInactiveMode();
        if (WhiteRoundedUi.active()) {
            drawStageCard(guiGraphics, progress);
            drawRegionCard(guiGraphics, "browser");
        } else {
            fillRegion(guiGraphics, "directory", "directory");
            fillRegion(guiGraphics, "browser", "browser");
        }
        boolean occluded = disableMode ? disableView.hasTreeMenu() : selection.isOccluding(mouseX, mouseY);
        boolean suppressHover = switching || occluded;
        int hoverX = suppressHover ? -1000 : mouseX;
        int hoverY = suppressHover ? -1000 : mouseY;
        if (progress < 1) {
            renderModelPreview(guiGraphics, this.minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true));
        }
        if (progress > 0 && disableView != null) {
            guiGraphics.nextStratum();
            ModelDisableView activeView = disableView;
            if (suppressHover) guiGraphics.extractWithoutMouse(() -> activeView.renderTree(guiGraphics, hoverX, hoverY, partialTick, progress));
            else activeView.renderTree(guiGraphics, hoverX, hoverY, partialTick, progress);
        }
        if (suppressHover) guiGraphics.extractWithoutMouse(() -> renderModeGrid(guiGraphics, hoverX, hoverY, partialTick, progress));
        else renderModeGrid(guiGraphics, hoverX, hoverY, partialTick, progress);

        guiGraphics.nextStratum();
        if (!disableMode) {
            String version = Platform.getMod(YesSteveModel.MOD_ID).getVersion() + " (Java)";
            int versionX = uiX("version") + (uiWidth("version") - this.font.width(version)) / 2;
            guiGraphics.text(this.font, version, versionX, uiY("version"), galleryStyle.color("muted"), !WhiteRoundedUi.active());
        }
        for (AbstractWidget widget : stageWidgets) {
            if (suppressHover) guiGraphics.extractWithoutMouse(() -> widget.extractRenderState(guiGraphics));
            else {
                widget.extractRenderState(guiGraphics);
                if (widget instanceof FlatColorButton btn) btn.renderTooltip(guiGraphics, this, mouseX, mouseY);
            }
        }
        for (AbstractWidget widget : sharedWidgets) {
            if (widget == modeButton && !occluded) {
                widget.extractRenderState(guiGraphics);
                modeButton.renderTooltip(guiGraphics, this, mouseX, mouseY);
            } else if (suppressHover) guiGraphics.extractWithoutMouse(() -> widget.extractRenderState(guiGraphics));
            else {
                widget.extractRenderState(guiGraphics);
                if (widget instanceof FlatColorButton btn) btn.renderTooltip(guiGraphics, this, mouseX, mouseY);
            }
        }
        if (disableMode) {
            ModelDisableView activeView = disableView;
            if (suppressHover) guiGraphics.extractWithoutMouse(() -> activeView.renderControls(guiGraphics, hoverX, hoverY, partialTick));
            else activeView.renderControls(guiGraphics, hoverX, hoverY, partialTick);
            disableView.renderTreeMenu(guiGraphics, mouseX, mouseY, partialTick);
        } else {
            if (suppressHover) guiGraphics.extractWithoutMouse(() -> selection.renderControls(guiGraphics, hoverX, hoverY, partialTick, switching));
            else selection.renderControls(guiGraphics, hoverX, hoverY, partialTick, switching);
        }
    }

    private void renderModeGrid(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, double progress) {
        var grid = layout.grid();
        int left = grid.x(), top = grid.y(), right = grid.right(), bottom = grid.bottom();
        int edge = top + (int) Math.round((bottom - top) * progress);
        if (edge < bottom) {
            graphics.enableScissor(left, edge, right, bottom);
            try {
                selection.renderCards(graphics, mouseX, mouseY, partialTick, edge);
            } finally {
                graphics.disableScissor();
            }
        }
        if (edge > top && disableView != null) {
            graphics.enableScissor(left, top, right, edge);
            try {
                disableView.renderCards(graphics, mouseX, mouseY, partialTick, edge);
            } finally {
                graphics.disableScissor();
            }
        }
        if (edge > top && edge < bottom) {
            graphics.nextStratum();
            graphics.fill(left, edge - 1, right, edge, galleryStyle.color("hover"));
        }
    }

    public void renderModelPreview(GuiGraphicsExtractor guiGraphics, float partialTick) {
        LocalPlayer localPlayer = Minecraft.getInstance().player;
        if (localPlayer != null) {
            int px = uiX("playerPreview");
            int py = uiY("playerPreview");
            int pw = uiWidth("playerPreview");
            int ph = uiHeight("playerPreview");
            guiGraphics.nextStratum();
            renderStageFloor(guiGraphics, px, py, pw, ph);
            EntityPortraitWidget.extractEntityInInventoryFollowsMouse(guiGraphics,
                    px, py, px + pw, py + ph,
                    72, 0.0625f, localPlayer);
            guiGraphics.nextStratum();
            PlayerCapability.get(localPlayer).ifPresent(cap -> {
                String rawName = ClientModelManager.getModelContext(cap.getModelId()).map(it -> {
                    Metadata metadata = it.getModelData().getExtraInfo();
                    if (metadata != null) {
                        return ModelMetadataPresenter.getLocalizedModelString(it, "metadata.name", metadata.getName());
                    }
                    return StringPool.EMPTY;
                }).filter(StringUtils::isNoneBlank).orElse(FileTypeUtil.getNameWithoutArchiveExtension(cap.getModelId()));
                int maxW = Math.max(1, uiWidth("playerName"));
                String fitted = this.font.width(rawName) > maxW
                        ? this.font.plainSubstrByWidth(rawName, Math.max(1, maxW - this.font.width("…"))) + "…"
                        : rawName;
                guiGraphics.text(this.font, fitted, uiX("playerName") + (maxW - this.font.width(fitted)) / 2,
                        uiY("playerName") + 3, galleryStyle.color("text"), !WhiteRoundedUi.active());
            });
        }
    }

    private void renderStageFloor(GuiGraphicsExtractor graphics, int x, int y, int w, int h) {
        float floorW = w * 0.56f;
        float floorH = 11.0f;
        float floorX = x + (w - floorW) * 0.5f;
        float floorY = y + h - 17.0f;
        if (WhiteRoundedUi.active()) {
            int shadow = 0x38020617;
            int ring = 0x2E60A5FA;
            RoundedRect.fill(graphics, floorX, floorY, floorW, floorH, floorH * 0.5f, shadow, 3.0f);
            RoundedRect.outline(graphics, floorX + 3.0f, floorY + 2.0f, floorW - 6.0f, floorH - 4.0f, (floorH - 4.0f) * 0.5f, 1.0f, ring);
        } else {
            int cx = x + w / 2;
            int cy = y + h - 12;
            int halfW = Math.round(floorW * 0.5f);
            graphics.fill(cx - halfW, cy - 3, cx + halfW, cy + 3, 0x36000000);
            graphics.fill(cx - halfW + 8, cy - 1, cx + halfW - 8, cy + 1, 0x24F3EFE0);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (isSwitchingMode()) return true;
        if (disableMode) {
            boolean handled = disableView.treeMenuClicked(event, doubleClick) || super.mouseClicked(event, doubleClick);
            if (disableView != null) disableView.reconcileFocus();
            return handled;
        }
        if (selection.clickControls(event, doubleClick)) return true;
        if (!super.mouseClicked(event, doubleClick)) return selection.clickBackground(event);
        // A folder click can replace its own widget before Minecraft assigns focus.
        if (getFocused() instanceof AbstractWidget widget && (!widget.isVisible() || !children().contains(widget))) {
            setFocused(null);
        }
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (isSwitchingMode()) return true;
        return disableMode ? super.charTyped(event) : selection.charTyped(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (isSwitchingMode()) return true;
        if (disableMode) {
            boolean handled = disableView.key(event) || super.keyPressed(event);
            if (disableView != null) disableView.reconcileFocus();
            return handled;
        }
        return selection.keyPressed(event) || super.keyPressed(event);
    }

    public void insertText(String text, boolean overwrite) {
        if (disableMode) disableView.insertText(text, overwrite);
        else selection.insertText(text, overwrite);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalDelta, double delta) {
        if (isSwitchingMode()) return true;
        boolean handled = disableMode ? disableView.scroll(mouseX, mouseY, delta)
                : selection.scroll(mouseX, mouseY, horizontalDelta, delta);
        return handled || super.mouseScrolled(mouseX, mouseY, horizontalDelta, delta);
    }

    public int getCurrentPage() {
        return selection.currentPage();
    }

    public void setCurrentPage(int page) {
        selection.setRequestedPage(page);
    }

    public void resetCurrentPage() {
        setCurrentPage(0);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    public void onFavoritesChanged() {
        if (!disableMode) selection.onFavoritesChanged();
    }

    public void onAuthorizationChanged() {
        onModelCatalogUpdated();
    }

    @Override
    public void onModelsLoaded(Map<String, ModelAssembly> map) {
        onModelCatalogUpdated();
    }

    @Override
    public void onModelsUpdated(Map<String, ModelAssembly> map) {
        previewsDirty = true;
    }

    @Override
    public void onSyncBegin() {
        onModelCatalogUpdated();
    }

    @Override
    public void onModelCatalogUpdated() {
        catalogDirty = true;
    }

    @Override
    public void onModelMetadataUpdated() {
        metadataDirty = true;
    }

    @Override
    public void tick() {
        super.tick();
        if (isSwitchingMode()) return;
        if (!catalogDirty && !metadataDirty && !previewsDirty) return;
        boolean refreshCatalog = catalogDirty;
        boolean refreshMetadata = metadataDirty;
        catalogDirty = false;
        metadataDirty = false;
        previewsDirty = false;
        if (disableMode) {
            if (refreshCatalog || refreshMetadata) {
                if (disableView.reload()) init();
                else if (refreshCatalog) disableView.refreshPreviewRequests();
            }
            return;
        }
        selection.refresh(refreshCatalog, refreshMetadata);
    }
}
