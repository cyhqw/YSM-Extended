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
import org.jetbrains.annotations.Nullable;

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
    private IconButton infoButton;
    private IconButton textureButton;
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
        reconcileGalleryFocus();
    }

    private void addSharedWidget(AbstractWidget widget) {
        sharedWidgets.add(widget);
        addRenderableWidget(widget);
    }

    private void addStageWidget(AbstractWidget widget) {
        stageWidgets.add(widget);
        addRenderableWidget(widget);
    }

    private @Nullable PlayerCapability readyPlayerModel() {
        if (minecraft.player == null) return null;
        PlayerCapability cap = PlayerCapability.get(minecraft.player).orElse(null);
        if (cap == null || !cap.isModelReady()) return null;
        ModelAssembly model = cap.getModelAssembly();
        if (model == null || model.getModelData() == null || model.getAnimationBundle() == null) return null;
        return cap;
    }

    private void updateStageButtons() {
        PlayerCapability cap = readyPlayerModel();
        infoButton.active = cap != null && cap.getModelAssembly().getModelData().getExtraInfo() != null;
        textureButton.active = cap != null;
    }

    private void initSharedWidgets() {
        sharedWidgets.clear();
        stageWidgets.clear();
        if (!disableMode) {
            infoButton = new IconButton(uiX("info"), uiY("info"), uiWidth("info"), uiHeight("info"), UiIcon.INFO, button -> {
                PlayerCapability cap = readyPlayerModel();
                if (cap != null && cap.getModelAssembly().getModelData().getExtraInfo() != null) {
                    minecraft.gui.setScreen(createModelInfoScreen(this, cap.getModelAssembly()));
                }
            });
            infoButton.setIconOnly();
            infoButton.setTooltipText("gui.yes_steve_model.model.info");
            addStageWidget(infoButton);
            textureButton = new IconButton(uiX("texture"), uiY("texture"), uiWidth("texture"), uiHeight("texture"), UiIcon.PALETTE,
                    Component.translatable("gui.yes_steve_model.model.texture"), button -> {
                PlayerCapability cap = readyPlayerModel();
                if (cap != null) {
                    minecraft.gui.setScreen(createTextureScreen(this, cap.getModelId(), cap.getModelAssembly()));
                }
            });
            textureButton.setBorderless();
            textureButton.setTooltipText("gui.yes_steve_model.model.texture");
            addStageWidget(textureButton);
            updateStageButtons();
            ModIconButton modIcon = new ModIconButton(uiX("mod"), uiY("mod"), this::onFavoritesChanged);
            modIcon.setWidth(uiWidth("mod"));
            modIcon.setHeight(uiHeight("mod"));
            addStageWidget(modIcon);
            var showId = layout.region("showId");
            var previous = layout.region("previous");
            int labelWidth = showId.width();
            if (showId.left() < previous.left() && showId.intersection(previous) != null) {
                labelWidth = previous.left() - showId.left();
            }
            addSharedWidget(WhiteRoundedUi.createCheckbox(this.font, showId.left(), showId.top(), labelWidth,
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
            WhiteRoundedUi.drawStage(guiGraphics, uiX("directory"), uiY("directory"), uiWidth("directory"), uiHeight("directory"),
                    galleryStyle.color("directory"), progress);
            WhiteRoundedUi.drawPanel(guiGraphics, uiX("browser"), uiY("browser"), uiWidth("browser"), uiHeight("browser"),
                    galleryStyle.color("browser"), 1.0F);
        } else {
            fillRegion(guiGraphics, "directory", "directory");
            fillRegion(guiGraphics, "browser", "browser");
        }
        boolean occluded = disableMode ? disableView.hasTreeMenu() : selection.isOccluding(mouseX, mouseY);
        boolean suppressHover = switching || occluded;
        int hoverX = suppressHover ? -1000 : mouseX;
        int hoverY = suppressHover ? -1000 : mouseY;
        var tree = layout.region("disableTree");
        int treeEdge = tree.top() + (int) Math.round(tree.height() * progress);
        if (progress < 1) {
            if (switching) guiGraphics.enableScissor(0, treeEdge, width, height);
            try {
                renderStage(guiGraphics, mouseX, mouseY, suppressHover);
            } finally {
                if (switching) guiGraphics.disableScissor();
            }
        }
        if (progress > 0 && disableView != null) {
            guiGraphics.nextStratum();
            ModelDisableView activeView = disableView;
            if (suppressHover) guiGraphics.extractWithoutMouse(() -> activeView.renderTree(guiGraphics, hoverX, hoverY, partialTick, treeEdge));
            else activeView.renderTree(guiGraphics, hoverX, hoverY, partialTick, treeEdge);
        }
        if (suppressHover) guiGraphics.extractWithoutMouse(() -> renderModeGrid(guiGraphics, hoverX, hoverY, partialTick, progress));
        else renderModeGrid(guiGraphics, hoverX, hoverY, partialTick, progress);

        guiGraphics.nextStratum();
        for (AbstractWidget widget : sharedWidgets) {
            if (suppressHover) guiGraphics.extractWithoutMouse(() -> widget.extractRenderState(guiGraphics));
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

    private void renderStage(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean suppressHover) {
        renderModelPreview(graphics, minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true));
        if (disableMode) return;
        graphics.nextStratum();
        String version = Platform.getMod(YesSteveModel.MOD_ID).getVersion() + " (Java)";
        int versionX = uiX("version") + (uiWidth("version") - font.width(version)) / 2;
        graphics.text(font, version, versionX, uiY("version"), galleryStyle.color("muted"), !WhiteRoundedUi.active());
        for (AbstractWidget widget : stageWidgets) {
            if (suppressHover) graphics.extractWithoutMouse(() -> widget.extractRenderState(graphics));
            else {
                widget.extractRenderState(graphics);
                if (widget instanceof FlatColorButton btn) btn.renderTooltip(graphics, this, mouseX, mouseY);
            }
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

    // A click can replace its own widget before Minecraft assigns focus. Catalog updates
    // and wheel paging can also detach the focused card without dispatching a click.
    private void reconcileGalleryFocus() {
        if (!(getFocused() instanceof AbstractWidget widget)) return;
        if (!children().contains(widget)) {
            if (widget instanceof ModelDisableModeButton) setFocused(modeButton);
            else if (disableMode) disableView.reconcileFocus();
            else setFocused(null);
        }
        if (getFocused() instanceof AbstractWidget current && !current.isActive()) setFocused(null);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (isSwitchingMode()) return true;
        boolean handled = disableMode
                ? disableView.treeMenuClicked(event, doubleClick) || super.mouseClicked(event, doubleClick)
                : selection.clickControls(event, doubleClick) || super.mouseClicked(event, doubleClick) || selection.clickBackground(event);
        reconcileGalleryFocus();
        return handled;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (isSwitchingMode()) return true;
        return disableMode ? super.charTyped(event) : selection.charTyped(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (isSwitchingMode()) return true;
        boolean handled = disableMode ? disableView.key(event) : selection.keyPressed(event);
        if (!handled) handled = super.keyPressed(event);
        reconcileGalleryFocus();
        return handled;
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
        if (!handled) handled = super.mouseScrolled(mouseX, mouseY, horizontalDelta, delta);
        reconcileGalleryFocus();
        return handled;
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
    public void onSyncComplete() {
        if (!disableMode) onModelCatalogUpdated();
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
        if (!disableMode) updateStageButtons();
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
