package com.elfmcys.yesstevemodel.client.gui;

import net.minecraft.client.input.CharacterEvent;

import net.minecraft.client.input.KeyEvent;

import net.minecraft.client.input.MouseButtonEvent;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.capability.AuthModelsCapability;
import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.capability.StarModelsCapability;
import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.ClientOnlyMode;
import com.elfmcys.yesstevemodel.client.entity.PlayerPreviewEntity;
import com.elfmcys.yesstevemodel.client.gui.button.*;
import com.elfmcys.yesstevemodel.client.gui.ModelListQuery.Category;
import com.elfmcys.yesstevemodel.client.gui.layout.GalleryStyle;
import com.elfmcys.yesstevemodel.client.gui.layout.UiMotion;
import com.elfmcys.yesstevemodel.client.input.PlayerModelToggleKey;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.config.ServerConfig;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.util.StringPool;
import com.elfmcys.yesstevemodel.mixin.client.ScreenAccessor;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.resource.models.Metadata;
import com.elfmcys.yesstevemodel.resource.models.ModelPackData;
import com.elfmcys.yesstevemodel.util.FileTypeUtil;
import com.google.common.collect.Lists;
import com.google.common.collect.Sets;
import com.mojang.blaze3d.platform.InputConstants;
import dev.architectury.platform.Platform;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.TextColor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import org.apache.commons.lang3.StringUtils;

import java.util.*;

public class PlayerModelScreen extends ModelMenuScreen implements IGuiWidget {

    private GalleryStyle galleryStyle;
    private GalleryStyle.Frame frame;
    private UiMotion modeMotion = new UiMotion(0);
    private boolean disableMode;
    private ModelDisableView disableView;
    private ModelDisableModeButton modeButton;
    private final List<AbstractWidget> sharedWidgets = new ArrayList<>();
    private Map<String, SelectionCard> selectionCards = new LinkedHashMap<>();
    private final Deque<PlayerPreviewEntity> availablePreviews = new ArrayDeque<>();
    private Map<String, ModelPackData> publishedPacks = Map.of();
    private boolean catalogDirty;
    private boolean metadataDirty;
    private boolean previewsDirty;
    private String selectionLocale;

    private record SelectionCard(ModelListQuery.Entry entry, ModelAssembly runtime, AbstractWidget widget) {}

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
            if (!selectionCards.isEmpty()) {
                clearSelectionCards();
                ClientModelManager.setPreviewRequests(this, Set.of());
            }
        } else if (disableView != null) {
            disableView.close();
            disableView = null;
        }
    }

    void addGalleryWidget(AbstractWidget widget) {
        addRenderableWidget(widget);
    }

    void removeGalleryWidget(AbstractWidget widget) {
        removeWidget(widget);
    }

    private int uiX(String region) { return frame.x(galleryStyle.rect(region).x()); }
    private int uiY(String region) { return frame.y(galleryStyle.rect(region).y()); }
    private int uiWidth(String region) { return frame.size(galleryStyle.rect(region).width()); }
    private int uiHeight(String region) { return frame.size(galleryStyle.rect(region).height()); }

    private void fillRegion(GuiGraphicsExtractor graphics, String region, String color) {
        graphics.fill(uiX(region), uiY(region), uiX(region) + uiWidth(region), uiY(region) + uiHeight(region), galleryStyle.color(color));
    }

    @Override
    public void onClose() {
        if (disableMode) leaveModelDisableMode();
        else if (!isSwitchingMode()) super.onClose();
    }

    private final HashSet<String> hiddenModels;

    private Map<String, ModelPackData> modelPackMap;

    public int guiLeft;

    public int guiTop;

    private int maxPage;

    private EditBox searchBox;

    private SearchSuggestions suggestions;

    private Category category;

    private static final Object2IntMap<String> pageIndexMap = new Object2IntOpenHashMap();

    private static String currentPath = StringPool.EMPTY;

    public PlayerModelScreen() {
        super(Component.literal("YSM Player Model GUI"));
        this.hiddenModels = Sets.newHashSet();
        this.category = Category.ALL;
        if (NetworkHandler.isClientConnected()) {
            this.hiddenModels.addAll(ServerConfig.CLIENT_NOT_DISPLAY_MODELS.get());
        }
        ClientModelManager.registerGuiWidget(this);
        this.modelPackMap = Map.of();
    }

    public ModelButton createModelButton(int x, int y, boolean isAuthLocked, PlayerPreviewEntity previewEntity, ModelAssembly modelAssembly) {
        return createModelButton(x, y, isAuthLocked, previewEntity, modelAssembly, previewEntity.getModelId());
    }

    public ModelButton createModelButton(int x, int y, boolean isAuthLocked, PlayerPreviewEntity previewEntity, ModelAssembly modelAssembly, String targetModelId) {
        return new ModelButton(x, y, isAuthLocked, previewEntity, modelAssembly, targetModelId, galleryStyle.motionEnabled());
    }

    public Screen createTextureScreen(PlayerModelScreen other, String str, ModelAssembly modelAssembly) {
        return new com.elfmcys.yesstevemodel.gui.ModernPlayerTextureScreen(other, str, modelAssembly);
    }

    public Screen createModelInfoScreen(PlayerModelScreen other, ModelAssembly modelAssembly) {
        return new com.elfmcys.yesstevemodel.gui.ModernModelInfoScreen(other, modelAssembly);
    }

    private ModelListQuery.Page refreshModelList(int pageSize) {
        ModelListQuery.PlayerAccess access = ModelListQuery.PlayerAccess.unavailable();
        Map<String, ModelAssembly> models = Map.of();
        String locale = ModelMetadataPresenter.DEFAULT_LOCALE;
        if (this.minecraft != null && this.minecraft.player != null) {
            LocalPlayer player = this.minecraft.player;
            Set<String> authorized = AuthModelsCapability.get(player)
                    .map(AuthModelsCapability::getAuthModels).orElse(Set.of());
            Set<String> starred = this.category == Category.STAR
                    ? StarModelsCapability.get(player).map(StarModelsCapability::getStarModels).orElse(Set.of())
                    : Set.of();
            access = new ModelListQuery.PlayerAccess(true, ClientOnlyMode.isActive(), authorized, starred);
            models = ClientModelManager.getCatalogListModels();
            locale = this.minecraft.getLanguageManager().getSelected();
        }
        var filters = new ModelListQuery.Filters(currentPath, this.category,
                this.searchBox == null ? StringPool.EMPTY : this.searchBox.getValue(), locale, this.hiddenModels);
        Map<String, ModelPackData> packs = ClientModelManager.getModelPackMap();
        if (publishedPacks != packs) {
            publishedPacks = packs;
            modelPackMap = packs;
        }
        var result = ModelListQuery.query(models, this.modelPackMap, filters, access,
                Set.copyOf(com.elfmcys.yesstevemodel.client.ClientModelBlacklist.disabledModels()));
        this.modelPackMap = result.packCatalog();
        var page = result.page(getCurrentPage(), pageSize);
        this.maxPage = page.maxPage();
        setCurrentPage(page.index());
        return page;
    }

    public String getParentPath(String path) {
        return ModelListQuery.parentPath(path);
    }

    public void init() {
        clearWidgets();
        if (galleryStyle == null) galleryStyle = GalleryStyle.load();
        frame = galleryStyle.fit(width, height);
        guiLeft = frame.x();
        guiTop = frame.y();
        GalleryStyle.Grid grid = galleryStyle.grid(frame);
        initSharedWidgets();
        if (disableMode) disableView.init(frame, grid);
        else {
            initSelection(grid);
            previewsDirty = false;
            metadataDirty = false;
            catalogDirty = false;
        }
    }

    private void initSelection(GalleryStyle.Grid grid) {
        String locale = this.minecraft.getLanguageManager().getSelected();
        if (!Objects.equals(locale, selectionLocale)) {
            clearSelectionCards();
            this.suggestions = null;
            selectionLocale = locale;
        }
        var entries = refreshModelList(grid.pageSize()).entries();
        String value = StringPool.EMPTY;
        boolean zIsFocused = false;
        if (this.searchBox != null) {
            value = this.searchBox.getValue();
            zIsFocused = this.searchBox.isFocused();
        }
        this.searchBox = new EditBox(Minecraft.getInstance().font, uiX("search"), uiY("search"), uiWidth("search"), uiHeight("search"), Component.literal("YSM Search Box"));
        this.searchBox.setValue(value);
        this.searchBox.setTextColor(15986656);
        this.searchBox.setFocused(zIsFocused);
        this.searchBox.moveCursorToEnd(false);
        this.suggestions = new SearchSuggestions(this.font, this.searchBox, this.modelPackMap, this.suggestions);
        this.suggestions.refresh();
        addWidget(this.searchBox);
        if (zIsFocused) setFocused(this.searchBox);
        if (category == Category.ALL && StringUtils.isNotBlank(currentPath)) {
            addRenderableWidget(new IconButton(uiX("up"), uiY("up"), uiWidth("up"), uiHeight("up"), 0, 32, button3 -> {
                navigateUp();
            }).setTooltipText("gui.back"));
        }
        addRenderableWidget(new IconButton(uiX("allModels"), uiY("allModels"), uiWidth("allModels"), uiHeight("allModels"), 32, 0, button4 -> {
            if (this.category != Category.ALL) {
                this.category = Category.ALL;
                resetCurrentPage();
                init();
            }
        }).setTooltipText("gui.yes_steve_model.all_models"));
        addRenderableWidget(new IconButton(uiX("auth"), uiY("auth"), uiWidth("auth"), uiHeight("auth"), 48, 0, button5 -> {
            if (this.category != Category.AUTH) {
                this.category = Category.AUTH;
                resetCurrentPage();
                init();
            }
        }).setTooltipLines(List.of(Component.translatable("gui.yes_steve_model.auth_models"),
                Component.translatable(ClientOnlyMode.isActive() ? "gui.yes_steve_model.auth_models.local_tip" : "gui.yes_steve_model.auth_models.tip"))));
        addRenderableWidget(new IconButton(uiX("star"), uiY("star"), uiWidth("star"), uiHeight("star"), 0, 0, button6 -> {
            if (this.category != Category.STAR) {
                this.category = Category.STAR;
                resetCurrentPage();
                init();
            }
        }).setTooltipText("gui.yes_steve_model.star_models"));
        addRenderableWidget(new IconButton(uiX("settings"), uiY("settings"), uiWidth("settings"), uiHeight("settings"), 16, 16, button7 -> {
            Minecraft.getInstance().gui.setScreen(new ExtraPlayerConfigScreen(this));
        }).setTooltipText("gui.yes_steve_model.config"));
        addRenderableWidget(new IconButton(uiX("folder"), uiY("folder"), uiWidth("folder"), uiHeight("folder"), 80, 0, button9 -> {
            Minecraft.getInstance().gui.setScreen(new OpenModelFolderScreen(this));
        }).setTooltipText("gui.yes_steve_model.open_model_folder.open"));
        addRenderableWidget(new FlatColorButton(uiX("previous"), uiY("previous"), uiWidth("previous"), uiHeight("previous"), Component.translatable("gui.yes_steve_model.pre_page"), button10 -> {
            int currentPage = getCurrentPage();
            if (currentPage > 0) {
                setCurrentPage(currentPage - 1);
                init();
            }
        }));
        addRenderableWidget(new FlatColorButton(uiX("next"), uiY("next"), uiWidth("next"), uiHeight("next"), Component.translatable("gui.yes_steve_model.next_page"), button11 -> {
            int currentPage = getCurrentPage();
            if (currentPage < this.maxPage) {
                setCurrentPage(currentPage + 1);
                init();
            }
        }));
        refreshSelectionCards(grid, entries, true);
    }

    private void refreshSelectionCards(GalleryStyle.Grid grid, List<ModelListQuery.Entry> entries, boolean registerAll) {
        Set<String> visibleModels = new HashSet<>();
        Set<String> visibleIds = new HashSet<>();
        for (var entry : entries) visibleIds.add(entry.id());
        for (var previous : selectionCards.entrySet()) {
            if (visibleIds.contains(previous.getKey())) continue;
            AbstractWidget widget = previous.getValue().widget();
            if (getFocused() == widget) setFocused(null);
            removeWidget(widget);
            recyclePreview(widget);
        }
        Map<String, ModelAssembly> runtime = ClientModelManager.getModelAssemblyMap();
        Map<String, SelectionCard> next = new LinkedHashMap<>();
        for (int i = 0; i < entries.size(); i++) {
            ModelListQuery.Entry entry = entries.get(i);
            if (entry instanceof ModelListQuery.ModelEntry) visibleModels.add(entry.id());
            ModelAssembly assembly = entry instanceof ModelListQuery.ModelEntry ? runtime.get(entry.id()) : null;
            SelectionCard previous = selectionCards.get(entry.id());
            SelectionCard card = reuseSelectionCard(previous, entry, assembly);
            if (card == null) {
                card = replaceSelectionCard(previous, entry, assembly, grid, i);
            } else if (registerAll) {
                addRenderableWidget(card.widget());
            }
            AbstractWidget widget = card.widget();
            widget.setX(grid.cardX(i));
            widget.setY(grid.cardY(i));
            widget.setWidth(grid.cardWidth());
            widget.setHeight(grid.cardHeight());
            widget.setTabOrderGroup(i + 1);
            next.put(entry.id(), card);
        }
        selectionCards = next;
        ClientModelManager.setPreviewRequests(this, visibleModels);
    }

    private static SelectionCard reuseSelectionCard(SelectionCard previous, ModelListQuery.Entry entry, ModelAssembly assembly) {
        if (previous == null || previous.runtime() != assembly) return null;
        if (previous.entry().equals(entry)) return previous;
        if (assembly != null && previous.entry() instanceof ModelListQuery.ModelEntry oldModel
                && entry instanceof ModelListQuery.ModelEntry model && oldModel.authLocked() == model.authLocked()) {
            return new SelectionCard(entry, assembly, previous.widget());
        }
        return null;
    }

    private void refreshVisiblePreviews(GalleryStyle.Grid grid, boolean refreshMetadata) {
        Map<String, ModelAssembly> runtime = ClientModelManager.getModelAssemblyMap();
        int slot = 0;
        for (var card : selectionCards.entrySet()) {
            SelectionCard previous = card.getValue();
            if (previous.entry() instanceof ModelListQuery.ModelEntry model) {
                ModelAssembly assembly = runtime.get(model.id());
                ModelAssembly metadata = refreshMetadata ? ClientModelManager.getCatalogListModel(model.id()) : model.model();
                var entry = metadata == null || metadata == model.model() ? model
                        : new ModelListQuery.ModelEntry(model.id(), metadata, model.authLocked());
                SelectionCard next = reuseSelectionCard(previous, entry, assembly);
                if (next == null) next = replaceSelectionCard(previous, entry, assembly, grid, slot);
                card.setValue(next);
            }
            slot++;
        }
    }

    private SelectionCard replaceSelectionCard(SelectionCard previous, ModelListQuery.Entry entry, ModelAssembly assembly,
                                               GalleryStyle.Grid grid, int slot) {
        SelectionCard card = createSelectionCard(entry, assembly, previous, grid, slot);
        boolean focused = previous != null && getFocused() == previous.widget();
        if (previous != null) removeWidget(previous.widget());
        card.widget().setWidth(grid.cardWidth());
        card.widget().setHeight(grid.cardHeight());
        card.widget().setTabOrderGroup(slot + 1);
        addRenderableWidget(card.widget());
        if (focused) setFocused(card.widget());
        return card;
    }

    private SelectionCard createSelectionCard(ModelListQuery.Entry entry, ModelAssembly assembly,
                                              SelectionCard previous, GalleryStyle.Grid grid, int slot) {
        int x = grid.cardX(slot), y = grid.cardY(slot);
        if (entry instanceof ModelListQuery.PackEntry pack) {
            return new SelectionCard(entry, null, new PackIconButton(x, y, grid.cardWidth(), grid.cardHeight(), pack.pack(), button -> {
                currentPath = pack.id();
                clearSearch();
                resetCurrentPage();
                init();
            }));
        }
        var model = (ModelListQuery.ModelEntry) entry;
        PlayerPreviewEntity preview;
        if (previous != null && previous.widget() instanceof ModelButton button) {
            preview = button.modelIdHolder;
            if (previous.runtime() != assembly) preview.resetModel();
        } else {
            preview = availablePreviews.pollFirst();
            if (preview == null) preview = new PlayerPreviewEntity();
        }
        if (assembly != null && !model.id().equals(preview.getModelId())) {
            preview.initModelWithTexture(model.id(), assembly.getAnimationBundle().getDefaultTextureName());
            preview.getAnimationStateMachine().setCurrentAnimation(assembly.getModelData().getModelProperties().getPreviewAnimation());
        }
        return new SelectionCard(entry, assembly, createModelButton(x, y, model.authLocked(), preview,
                assembly == null ? model.model() : assembly, model.id()));
    }

    private void recyclePreview(AbstractWidget widget) {
        if (widget instanceof ModelButton button) {
            button.modelIdHolder.resetModel();
            availablePreviews.addLast(button.modelIdHolder);
        }
    }

    private void clearSelectionCards() {
        for (SelectionCard card : selectionCards.values()) {
            if (getFocused() == card.widget()) setFocused(null);
            recyclePreview(card.widget());
        }
        selectionCards.clear();
    }

    private void addSharedWidget(AbstractWidget widget) {
        sharedWidgets.add(widget);
        addRenderableWidget(widget);
    }

    private void initSharedWidgets() {
        sharedWidgets.clear();
        addSharedWidget(new IconButton(uiX("info"), uiY("info"), uiWidth("info"), uiHeight("info"), 80, 16, button -> {
            if (Minecraft.getInstance().player != null) {
                PlayerCapability.get(Minecraft.getInstance().player).ifPresent(cap -> {
                    ModelAssembly modelAssembly = cap.getModelAssembly();
                    if (modelAssembly.getModelData().getExtraInfo() != null) {
                        Minecraft.getInstance().gui.setScreen(createModelInfoScreen(this, modelAssembly));
                    }
                });
            }
        }).setTooltipText("gui.yes_steve_model.model.info"));
        addSharedWidget(new IconButton(uiX("texture"), uiY("texture"), uiWidth("texture"), uiHeight("texture"), 32, 16, button2 -> {
            if (Minecraft.getInstance().player != null) {
                PlayerCapability.get(Minecraft.getInstance().player).ifPresent(cap -> {
                    Minecraft.getInstance().gui.setScreen(createTextureScreen(this, cap.getModelId(), cap.getModelAssembly()));
                });
            }
        }).setTooltipText("gui.yes_steve_model.model.texture"));
        ModIconButton modIcon = new ModIconButton(uiX("mod"), uiY("mod"), this::onFavoritesChanged);
        modIcon.setWidth(uiWidth("mod"));
        modIcon.setHeight(uiHeight("mod"));
        addSharedWidget(modIcon);
        addSharedWidget(Checkbox.builder(Component.translatable("gui.yes_steve_model.show_model_id_first"), this.font)
            .pos(uiX("showId"), uiY("showId"))
            .selected(GeneralConfig.SHOW_MODEL_ID_FIRST.get())
            .onValueChange((checkbox, selected) -> {
                GeneralConfig.SHOW_MODEL_ID_FIRST.set(selected);
                GeneralConfig.SHOW_MODEL_ID_FIRST.save();
            }).build());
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
        clearSelectionCards();
        availablePreviews.clear();
        ClientModelManager.setPreviewRequests(this, Set.of());
        super.removed();
    }

    public void extractRenderState(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        double progress = modeMotion.value(Util.getMillis());
        boolean switching = progress != (disableMode ? 1 : 0);
        if (!switching) releaseInactiveMode();
        fillRegion(guiGraphics, "directory", "directory");
        fillRegion(guiGraphics, "browser", "browser");
        boolean occluded = disableMode ? disableView.hasTreeMenu() : this.suggestions != null && this.suggestions.isOccluding(mouseX, mouseY);
        int hoverX = switching || occluded ? -1000 : mouseX;
        int hoverY = switching || occluded ? -1000 : mouseY;
        if (progress < 1) {
            renderModelPreview(guiGraphics, mouseX, mouseY, this.minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true));
        }
        if (progress > 0 && disableView != null) {
            guiGraphics.nextStratum();
            disableView.renderTree(guiGraphics, hoverX, hoverY, partialTick, progress);
        }
        renderModeGrid(guiGraphics, hoverX, hoverY, partialTick, progress);

        guiGraphics.nextStratum();
        String version = Platform.getMod(YesSteveModel.MOD_ID).getVersion();
        guiGraphics.text(this.font, version + " (Java)", uiX("version"), uiY("version"), galleryStyle.color("muted"));
        for (AbstractWidget widget : sharedWidgets) {
            boolean toggle = widget == modeButton && !occluded;
            widget.extractRenderState(guiGraphics, toggle ? mouseX : hoverX, toggle ? mouseY : hoverY, partialTick);
            if (widget instanceof FlatColorButton button) button.renderTooltip(guiGraphics, this, hoverX, hoverY);
        }
        if (disableMode) {
            disableView.renderControls(guiGraphics, hoverX, hoverY, partialTick);
            disableView.renderTreeMenu(guiGraphics, mouseX, mouseY, partialTick);
        } else renderSelectionControls(guiGraphics, hoverX, hoverY, partialTick, switching);
    }

    private void renderModeGrid(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, double progress) {
        int left = uiX("grid"), top = uiY("grid");
        int right = left + uiWidth("grid"), bottom = top + uiHeight("grid");
        int edge = top + (int) Math.round((bottom - top) * progress);
        if (edge < bottom && !selectionCards.isEmpty()) {
            graphics.enableScissor(left, edge, right, bottom);
            try {
                for (SelectionCard selectionCard : selectionCards.values()) {
                    AbstractWidget card = selectionCard.widget();
                    if (card.getBottom() > edge) card.extractRenderState(graphics, mouseX, mouseY, partialTick);
                }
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

    private void renderSelectionControls(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick, boolean switching) {
        fillRegion(guiGraphics, "separator", "text");
        this.searchBox.extractRenderState(guiGraphics, mouseX, mouseY, partialTick);
        if (this.searchBox.getValue().isEmpty() && !this.searchBox.isFocused()) {
            guiGraphics.text(this.font, Component.translatable("gui.yes_steve_model.search").withStyle(ChatFormatting.ITALIC), uiX("search") + 4, uiY("search") + 4, galleryStyle.color("muted"));
        }
        String str = String.format("%d/%d", getCurrentPage() + 1, Integer.valueOf(this.maxPage + 1));
        Font font = this.font;
        int iWidth = uiX("pageNumber") + ((uiWidth("pageNumber") - this.font.width(str)) / 2);
        int pageY = uiY("pageNumber") + 4;
        Objects.requireNonNull(this.font);
        guiGraphics.text(font, str, iWidth, pageY - (9 / 2), 0xFFF3EFE0);
        renderBreadcrumb(guiGraphics, mouseX, mouseY);
        renderSyncStatus(guiGraphics);
        for (var widget : ((ScreenAccessor) this).ysm$getRenderables()) {
            if (sharedWidgets.contains(widget)) continue;
            if (widget instanceof ModelButton card) {
                if (!switching) card.renderTooltip(guiGraphics, this, mouseX, mouseY);
            } else if (widget instanceof PackIconButton card) {
                if (!switching) card.renderDescription(guiGraphics, this, mouseX, mouseY);
            } else {
                widget.extractRenderState(guiGraphics, mouseX, mouseY, partialTick);
                if (widget instanceof IconButton icon) icon.renderTooltip(guiGraphics, this, mouseX, mouseY);
            }
        }
        if (switching) return;
        if (this.suggestions != null) {
            this.suggestions.extractRenderState(guiGraphics);
        }
        if (this.searchBox.isHovered() && (this.suggestions == null || !this.suggestions.isVisible())) {
            MutableComponent mutableComponentWithStyle = Component.translatable("gui.yes_steve_model.search.tip").withStyle(ChatFormatting.GRAY);
            guiGraphics.nextStratum();
            guiGraphics.setTooltipForNextFrame(this.font, this.font.split(mutableComponentWithStyle, 320), mouseX, mouseY);
        }
    }

    private List<BreadcrumbSegment> buildBreadcrumb() {
        List<BreadcrumbSegment> segments = Lists.newArrayList();
        if (category != Category.ALL || StringUtils.isBlank(currentPath)) {
            return segments;
        }
        int x = uiX("breadcrumb");
        int y = uiY("breadcrumb");
        segments.add(new BreadcrumbSegment("📂", StringPool.EMPTY, x, y, this.font.width("📂")));
        x += this.font.width("📂 ");
        StringBuilder path = new StringBuilder();
        for (String part : currentPath.split("/")) {
            if (part.isEmpty()) {
                continue;
            }
            path.append(part).append("/");
            int width = this.font.width(part);
            segments.add(new BreadcrumbSegment(part, path.toString(), x, y, width));
            x += width;
            x += this.font.width(" / ");
        }
        return segments;
    }

    private void renderBreadcrumb(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY) {
        List<BreadcrumbSegment> segments = buildBreadcrumb();
        for (int i = 0; i < segments.size(); i++) {
            BreadcrumbSegment segment = segments.get(i);
            boolean hovered = segment.isClickable() && segment.contains(mouseX, mouseY);
            guiGraphics.text(this.font, segment.label, segment.x, segment.y, hovered ? 16777120 : 15986656);
            if (hovered) {
                guiGraphics.fill(segment.x, segment.y + 9, segment.x + segment.width, segment.y + 10, 0xFFFFFF60);
            }
            if (i > 0 && i < segments.size() - 1) {
                guiGraphics.text(this.font, "/", segment.x + segment.width + this.font.width(" "), segment.y, 0xFF777777);
            }
        }
    }

    private void clearSearch() {
        if (this.searchBox != null) {
            this.searchBox.setValue(StringPool.EMPTY);
            this.searchBox.setFocused(false);
        }
        if (this.suggestions != null) {
            this.suggestions.suppress();
        }
    }

    private void navigateToSuggestedPack() {
        if (this.suggestions == null) {
            return;
        }
        String packPath = this.suggestions.consumePendingPackPath();
        if (packPath != null) {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
            category = Category.ALL;
            currentPath = packPath;
            clearSearch();
        }
    }

    private boolean breadcrumbClicked(double mouseX, double mouseY) {
        for (BreadcrumbSegment segment : buildBreadcrumb()) {
            if (segment.isClickable() && segment.contains(mouseX, mouseY) && !segment.targetPath.equals(currentPath)) {
                Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
                currentPath = segment.targetPath;
                resetCurrentPage();
                init();
                return true;
            }
        }
        return false;
    }

    private static final class BreadcrumbSegment {
        private final String label;
        private final String targetPath;
        private final int x;
        private final int y;
        private final int width;

        private BreadcrumbSegment(String label, String targetPath, int x, int y, int width) {
            this.label = label;
            this.targetPath = targetPath;
            this.x = x;
            this.y = y;
            this.width = width;
        }

        private boolean isClickable() {
            return !this.targetPath.isEmpty() && !this.targetPath.equals(currentPath);
        }

        private boolean contains(double mouseX, double mouseY) {
            return mouseX >= this.x && mouseX <= this.x + this.width && mouseY >= this.y && mouseY <= this.y + 9;
        }
    }

    private void renderSyncStatus(GuiGraphicsExtractor guiGraphics) {
        var transfer = ClientModelManager.currentTransfer();
        if (transfer != null) {
            int right = uiX("syncStatus") + uiWidth("syncStatus");
            int left = Math.max(uiX("syncStatus"), uiX("next") + uiWidth("next") + 3);
            int top = uiY("syncStatus");
            if (right > left) {
                String label = this.font.plainSubstrByWidth(ModelTransferIndicator.compactLabel(transfer), right - left);
                guiGraphics.text(this.font, label, right - this.font.width(label), top, galleryStyle.color("text"));
                ModelTransferIndicator.drawRail(guiGraphics, left, top + this.font.lineHeight + 1, right - left,
                        transfer, galleryStyle.motionEnabled());
            }
            return;
        }
        MutableComponent mutableComponentLiteral;
        ClientModelManager.SyncStatus currentState = ClientModelManager.getSyncStatus();
        switch (currentState.getCurrentState()) {
            case WAITING:
                mutableComponentLiteral = Component.translatable("gui.yes_steve_model.sync_hint.waiting");
                break;
            case LOADING:
                mutableComponentLiteral = Component.translatable("gui.yes_steve_model.sync_hint.loading");
                break;
            case PREPARING:
                mutableComponentLiteral = Component.translatable("gui.yes_steve_model.sync_hint.preparing");
                break;
            case SYNCING:
                if (currentState.getSyncedModels() == 0) {
                    mutableComponentLiteral = Component.translatable("gui.yes_steve_model.sync_hint.syncing");
                    break;
                } else {
                    mutableComponentLiteral = Component.literal(String.format("%s/%s", currentState.getSyncedModels(), currentState.getTotalModels()));
                    break;
                }
            default:
                return;
        }
        int iWidth = uiX("syncStatus") + uiWidth("syncStatus") - this.font.width(mutableComponentLiteral);
        int i = uiY("syncStatus");
        Objects.requireNonNull(this.font);
        guiGraphics.text(this.font, mutableComponentLiteral, iWidth, i + Math.round((14 - 9) / 2.0f), 0xFF000000 | TextColor.DARK_GRAY.getValue());
    }

    public void renderModelPreview(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        LocalPlayer localPlayer = Minecraft.getInstance().player;
        if (localPlayer != null) {
            guiGraphics.nextStratum();
            InventoryScreen.extractEntityInInventoryFollowsMouse(guiGraphics,
                    uiX("playerPreview"), uiY("playerPreview"), uiX("playerPreview") + uiWidth("playerPreview"), uiY("playerPreview") + uiHeight("playerPreview"),
                    70, 0.0625f, mouseX, mouseY, localPlayer);
            guiGraphics.nextStratum();
            PlayerCapability.get(localPlayer).ifPresent(cap -> {
                List<FormattedCharSequence> listSplit = this.font.split(FormattedText.of(ClientModelManager.getModelContext(cap.getModelId()).map(it -> {
                    Metadata metadata2 = it.getModelData().getExtraInfo();
                    if (metadata2 != null) {
                        return ModelMetadataPresenter.getLocalizedModelString(it, "metadata.name", metadata2.getName());
                    }
                    return StringPool.EMPTY;
                }).filter(charSequence -> {
                    return StringUtils.isNoneBlank(charSequence);
                }).orElse(FileTypeUtil.getNameWithoutArchiveExtension(cap.getModelId()))), uiWidth("playerName"));
                int lineY = uiY("playerName");
                for (FormattedCharSequence formattedCharSequence : listSplit) {
                    guiGraphics.text(this.font, formattedCharSequence, uiX("playerName") + ((uiWidth("playerName") - this.font.width(formattedCharSequence)) / 2), lineY, galleryStyle.color("text"));
                    lineY += 10;
                }
            });
        }
    }

    public void resize(int width, int height) {
        if (disableView != null) { super.resize(width, height); return; }
        String value = this.searchBox.getValue();
        super.resize(width, height);
        this.searchBox.setValue(value);
    }

    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (disableView != null && (disableMode || isSwitchingMode())) {
            if (isSwitchingMode()) return true;
            boolean handled = disableView.treeMenuClicked(event, doubleClick) || super.mouseClicked(event, doubleClick);
            if (disableView != null) disableView.reconcileFocus();
            return handled;
        }
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (button == InputConstants.MOUSE_BUTTON_LEFT && this.suggestions != null && this.suggestions.mouseClicked(mouseX, mouseY)) {
            navigateToSuggestedPack();
            resetCurrentPage();
            init();
            return true;
        }
        if (button == InputConstants.MOUSE_BUTTON_LEFT && breadcrumbClicked(mouseX, mouseY)) {
            return true;
        }
        if (this.searchBox.mouseClicked(event, doubleClick)) {
            setFocused(this.searchBox);
            return true;
        }
        if (this.searchBox.isFocused()) {
            this.searchBox.setFocused(false);
            if (this.suggestions != null) {
                this.suggestions.suppress();
            }
        }
        boolean zMouseClicked = super.mouseClicked(event, doubleClick);
        if (!zMouseClicked && category == Category.ALL && button == InputConstants.MOUSE_BUTTON_RIGHT && StringUtils.isNotBlank(currentPath)) {
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
            navigateUp();
            zMouseClicked = true;
        }
        return zMouseClicked;
    }

    public boolean charTyped(CharacterEvent event) {
        if (isSwitchingMode()) return true;
        if (disableView != null) return super.charTyped(event);
        if (this.searchBox == null) {
            return false;
        }
        String value = this.searchBox.getValue();
        if (this.searchBox.charTyped(event)) {
            if (!Objects.equals(value, this.searchBox.getValue())) {
                resetCurrentPage();
                init();
                return true;
            }
            return true;
        }
        return false;
    }

    public boolean keyPressed(KeyEvent event) {
        if (disableView != null) {
            boolean handled = disableView.key(event) || (isSwitchingMode() ? true : super.keyPressed(event));
            if (disableView != null) disableView.reconcileFocus();
            return handled;
        }
        if (handleToggleKey(event)) {
            return true;
        }
        if (event.shortcutKey() == InputConstants.KEYCODE_F && event.hasControlDownWithQuirk()) {
            toggleSearchFocus();
            return true;
        }
        if (this.searchBox.isFocused() && this.suggestions != null && this.suggestions.keyPressed(event)) {
            navigateToSuggestedPack();
            resetCurrentPage();
            init();
            return true;
        }
        boolean zIsPresent = InputConstants.getKey(event).getNumericKeyValue().isPresent();
        String value = this.searchBox.getValue();
        if (zIsPresent) {
            return true;
        }
        if (!this.searchBox.keyPressed(event)) {
            return (this.searchBox.isFocused() && this.searchBox.isVisible() && !event.isEscape()) || super.keyPressed(event);
        }
        if (!Objects.equals(value, this.searchBox.getValue())) {
            resetCurrentPage();
            init();
            return true;
        }
        return true;
    }

    private void toggleSearchFocus() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
        if (this.searchBox.isFocused()) {
            clearSearch();
            resetCurrentPage();
            init();
            return;
        }
        setFocused(this.searchBox);
        this.searchBox.setFocused(true);
        this.searchBox.moveCursorToEnd(false);
    }

    private boolean handleToggleKey(KeyEvent event) {
        if (PlayerModelToggleKey.KEY_MAPPING.matches(event) && !this.searchBox.isFocused()) {
            onClose();
            return true;
        }
        return false;
    }

    public void insertText(String text, boolean overwrite) {
        if (disableView != null) { disableView.insertText(text, overwrite); return; }
        if (overwrite) {
            this.searchBox.setValue(text);
        } else {
            this.searchBox.insertText(text);
        }
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalDelta, double delta) {
        if (isSwitchingMode()) return true;
        if (disableView != null) return disableView.scroll(mouseX, mouseY, delta) || super.mouseScrolled(mouseX, mouseY, horizontalDelta, delta);
        if (this.minecraft == null) {
            return false;
        }
        if (this.suggestions != null && this.suggestions.mouseScrolled(mouseX, mouseY, horizontalDelta, delta)) {
            return true;
        }
        if (delta != 0.0d && isInModelArea(mouseX, mouseY)) {
            return handleScrollPage(delta);
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalDelta, delta);
    }

    private boolean isInModelArea(double mouseX, double mouseY) {
        return galleryStyle.rect("browser").contains(mouseX - guiLeft, mouseY - guiTop);
    }

    private void navigateUp() {
        String str2 = getParentPath(currentPath);
        if (!currentPath.equals(str2)) {
            String str = currentPath;
            currentPath = str2;
            pageIndexMap.removeInt(str);
            init();
        }
    }

    private boolean handleScrollPage(double delta) {
        int currentPage = getCurrentPage();
        if (delta > 0.0d && currentPage > 0) {
            setCurrentPage(currentPage - 1);
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
            init();
        }
        if (delta < 0.0d && currentPage < this.maxPage) {
            setCurrentPage(currentPage + 1);
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
            init();
            return true;
        }
        return true;
    }

    public int getCurrentPage() {
        return pageIndexMap.getOrDefault(currentPath, 0);
    }

    public void setCurrentPage(int i) {
        pageIndexMap.put(currentPath, i);
    }

    public void resetCurrentPage() {
        pageIndexMap.put(currentPath, 0);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    public void onFavoritesChanged() {
        if (!disableMode && category == Category.STAR) init();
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
        GalleryStyle.Grid grid = galleryStyle.grid(frame);
        if (refreshCatalog || (refreshMetadata && StringUtils.isNotBlank(searchBox.getValue()))) {
            var entries = refreshModelList(grid.pageSize()).entries();
            refreshSelectionCards(grid, entries, false);
        } else {
            refreshVisiblePreviews(grid, refreshMetadata);
        }
        if (refreshCatalog || refreshMetadata) {
            suggestions.updateCatalog(modelPackMap);
        }
    }

}
