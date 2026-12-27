package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.gui.UiIcon;
import com.elfmcys.yesstevemodel.capability.AuthModelsCapability;
import com.elfmcys.yesstevemodel.capability.StarModelsCapability;
import com.elfmcys.yesstevemodel.client.ClientModelBlacklist;
import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.ClientOnlyMode;
import com.elfmcys.yesstevemodel.client.gui.ModelListQuery.Category;
import com.elfmcys.yesstevemodel.client.gui.button.FlatColorButton;
import com.elfmcys.yesstevemodel.client.gui.button.IconButton;
import com.elfmcys.yesstevemodel.client.gui.layout.GalleryStyle;
import com.elfmcys.yesstevemodel.client.input.PlayerModelToggleKey;
import com.elfmcys.yesstevemodel.config.ServerConfig;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.sounds.SoundEvents;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Browsing, search, and pagination for the selection side of the model menu. */
final class ModelSelectionView {
    private static final Map<String, Integer> rememberedPages = new HashMap<>();
    private static String currentPath = "";

    private final PlayerModelScreen owner;
    private final ModelSelectionCards cards;
    private final List<AbstractWidget> controls = new ArrayList<>();
    private final Set<String> hiddenModels;
    private final ModelSyncProgressBar syncProgressBar = new ModelSyncProgressBar();
    private Category category = Category.ALL;
    private GalleryStyle style;
    private GalleryStyle.Layout layout;
    private Font font;
    private String locale;
    private EditBox search;
    private SearchSuggestions suggestions;
    private IconButton parentButton;
    private IconButton authorizationButton;
    private IconButton allModelsButton;
    private IconButton starModelsButton;
    private FlatColorButton previousButton;
    private FlatColorButton nextButton;
    private ModelListQuery.Catalog catalog;
    private boolean metadataStale;
    private List<ModelListQuery.Entry> matches = List.of();
    private ModelListQuery.Page page;

    ModelSelectionView(PlayerModelScreen owner) {
        this.owner = owner;
        this.cards = new ModelSelectionCards(owner, this::openPack);
        hiddenModels = NetworkHandler.isClientConnected() ? Set.copyOf(ServerConfig.CLIENT_NOT_DISPLAY_MODELS.get()) : Set.of();
    }

    void init(GalleryStyle style, GalleryStyle.Layout layout, Font font) {
        this.style = style;
        this.layout = layout;
        this.font = font;
        Minecraft minecraft = Minecraft.getInstance();
        String selectedLocale = minecraft.getLanguageManager().getSelected();
        if (!Objects.equals(locale, selectedLocale)) {
            cards.release();
            suggestions = null;
            locale = selectedLocale;
        }
        String value = search == null ? "" : search.getValue();
        boolean focused = search != null && search.isFocused();
        search = WhiteRoundedUi.createSearchBox(font, uiX("search"), uiY("search"), uiWidth("search"), uiHeight("search"), Component.literal("YSM Search Box"), true);
        search.setValue(value);
        if (!WhiteRoundedUi.active()) search.setTextColor(0xFFF3EFE0);
        search.setFocused(focused);
        search.moveCursorToEnd(false);
        owner.addGalleryInput(search);
        if (focused) owner.setFocused(search);

        controls.clear();
        parentButton = icon("up", UiIcon.BACK, this::navigateUp);
        parentButton.setTooltipText("gui.back");
        allModelsButton = icon("allModels", UiIcon.GRID, () -> changeCategory(Category.ALL));
        allModelsButton.setTooltipText("gui.yes_steve_model.all_models");
        authorizationButton = icon("auth", UiIcon.SHIELD_CHECK, () -> changeCategory(Category.AUTH));
        starModelsButton = icon("star", UiIcon.STAR, () -> changeCategory(Category.STAR));
        starModelsButton.setTooltipText("gui.yes_steve_model.star_models");
        updateCategorySelection();
        icon("settings", UiIcon.SETTINGS, () -> minecraft.gui.setScreen(new ExtraPlayerConfigScreen(owner))).setTooltipText("gui.yes_steve_model.config");
        icon("folder", UiIcon.FOLDER_OPEN, () -> minecraft.gui.setScreen(new OpenModelFolderScreen(owner))).setTooltipText("gui.yes_steve_model.open_model_folder.open");
        previousButton = pageButton("previous", "gui.yes_steve_model.pre_page", -1);
        nextButton = pageButton("next", "gui.yes_steve_model.next_page", 1);

        readCatalog();
        queryCatalog();
        suggestions = new SearchSuggestions(font, search, catalog.packs(), suggestions);
        suggestions.refresh();
        showPage(currentPage(), true);
    }

    private int uiX(String region) { return layout.region(region).left(); }
    private int uiY(String region) { return layout.region(region).top(); }
    private int uiWidth(String region) { return layout.region(region).width(); }
    private int uiHeight(String region) { return layout.region(region).height(); }

    private IconButton icon(String region, UiIcon icon, Runnable action) {
        var button = new IconButton(uiX(region), uiY(region), uiWidth(region), uiHeight(region), icon, ignored -> action.run());
        addControl(button);
        return button;
    }

    private FlatColorButton pageButton(String region, String label, int delta) {
        Component title = Component.translatable(label);
        var button = new FlatColorButton(uiX(region), uiY(region), uiWidth(region), uiHeight(region),
                title, ignored -> turnPage(delta, false));
        if (font.width(title) > button.getWidth() - 8) button.setTooltip(Tooltip.create(title));
        addControl(button);
        return button;
    }

    private void addControl(AbstractWidget widget) {
        controls.add(widget);
        owner.addGalleryWidget(widget);
    }

    private void readCatalog() {
        catalog = new ModelListQuery.Catalog(ClientModelManager.getCatalogListModels(),
                ClientModelManager.getModelPackMap(), Set.copyOf(ClientModelBlacklist.disabledModels()));
        metadataStale = false;
    }

    private void queryCatalog() {
        var player = Minecraft.getInstance().player;
        if (player == null) {
            matches = List.of();
            return;
        }
        boolean localOnly = ClientOnlyMode.isActive();
        authorizationButton.setTooltipLines(List.of(Component.translatable("gui.yes_steve_model.auth_models"),
                Component.translatable(localOnly ? "gui.yes_steve_model.auth_models.local_tip" : "gui.yes_steve_model.auth_models.tip")));
        var filters = new ModelListQuery.Filters(currentPath, category, search.getValue(), locale, hiddenModels);
        Set<String> authorized = AuthModelsCapability.get(player).map(AuthModelsCapability::getAuthModels).orElse(Set.of());
        Set<String> starred = category == Category.STAR
                ? StarModelsCapability.get(player).map(StarModelsCapability::getStarModels).orElse(Set.of()) : Set.of();
        var access = new ModelListQuery.PlayerAccess(localOnly, authorized, starred);
        matches = ModelListQuery.query(catalog, filters, access);
    }

    void refresh(boolean catalogChanged, boolean metadataChanged) {
        metadataStale |= metadataChanged;
        if (catalogChanged || (metadataChanged && !search.getValue().isBlank())) {
            readCatalog();
            queryCatalog();
            showPage(currentPage(), false);
        } else {
            cards.refreshPreviews(layout.grid(), metadataChanged);
        }
        if (catalogChanged || metadataChanged) suggestions.updateCatalog(catalog.packs());
    }

    private void refreshPage(int requestedPage) {
        if (metadataStale) {
            readCatalog();
            suggestions.updateCatalog(catalog.packs());
        }
        queryCatalog();
        suggestions.refresh();
        showPage(requestedPage, false);
    }

    private void showPage(int requestedPage, boolean registerAll) {
        var grid = layout.grid();
        page = ModelListQuery.page(matches, requestedPage, grid.pageSize());
        setRequestedPage(page.index());
        parentButton.visible = canNavigateUp();
        parentButton.active = parentButton.visible;
        boolean multiPage = page.maxPage() > 0;
        if (previousButton != null) {
            previousButton.visible = multiPage;
            previousButton.active = multiPage && page.index() > 0;
        }
        if (nextButton != null) {
            nextButton.visible = multiPage;
            nextButton.active = multiPage && page.index() < page.maxPage();
        }
        cards.show(grid, page.entries(), registerAll);
    }

    private void turnPage(int delta, boolean playSound) {
        int target = page.index() + delta;
        if (target < 0 || target > page.maxPage()) return;
        if (playSound) playClick();
        if (metadataStale) refreshPage(target);
        else showPage(target, false);
    }

    int currentPage() { return rememberedPages.getOrDefault(currentPath, 0); }

    void setRequestedPage(int requestedPage) {
        rememberedPages.put(currentPath, requestedPage);
    }

    private void changeCategory(Category next) {
        if (category == next) return;
        category = next;
        updateCategorySelection();
        refreshPage(0);
    }

    private void updateCategorySelection() {
        boolean rounded = WhiteRoundedUi.active();
        if (allModelsButton != null) allModelsButton.setSelected(rounded && category == Category.ALL);
        if (authorizationButton != null) authorizationButton.setSelected(rounded && category == Category.AUTH);
        if (starModelsButton != null) starModelsButton.setSelected(rounded && category == Category.STAR);
    }

    void onFavoritesChanged() {
        if (category == Category.STAR) refreshPage(currentPage());
    }

    private boolean canNavigateUp() { return category == Category.ALL && !currentPath.isBlank(); }

    private void navigateUp() {
        if (!canNavigateUp()) return;
        rememberedPages.remove(currentPath);
        currentPath = ModelListQuery.parentPath(currentPath);
        refreshPage(currentPage());
    }

    private void openPack(String path) {
        category = Category.ALL;
        updateCategorySelection();
        currentPath = path;
        clearSearch();
        refreshPage(0);
    }

    private void clearSearch() {
        search.setValue("");
        if (owner.getFocused() == search) owner.setFocused(null);
        search.setFocused(false);
        suggestions.suppress();
    }

    private void applySuggestion() {
        String path = suggestions.consumePendingPackPath();
        if (path != null) {
            playClick();
            openPack(path);
        } else {
            refreshPage(0);
        }
    }

    boolean clickControls(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            if (suggestions.mouseClicked(event.x(), event.y())) {
                applySuggestion();
                return true;
            }
            if (breadcrumbClicked(event.x(), event.y())) return true;
        }
        if (search.mouseClicked(event, doubleClick)) {
            owner.setFocused(search);
            return true;
        }
        if (search.isFocused()) {
            search.setFocused(false);
            suggestions.suppress();
        }
        return false;
    }

    boolean clickBackground(MouseButtonEvent event) {
        if (event.button() != InputConstants.MOUSE_BUTTON_RIGHT || !canNavigateUp()) return false;
        playClick();
        navigateUp();
        return true;
    }

    boolean charTyped(CharacterEvent event) {
        String previous = search.getValue();
        if (!search.charTyped(event)) return false;
        refreshIfSearchChanged(previous);
        return true;
    }

    boolean keyPressed(KeyEvent event) {
        if (PlayerModelToggleKey.KEY_MAPPING.matches(event) && !search.isFocused()) {
            owner.onClose();
            return true;
        }
        if (event.shortcutKey() == InputConstants.KEYCODE_F && event.hasControlDownWithQuirk()) {
            toggleSearchFocus();
            return true;
        }
        if (search.isFocused() && suggestions.keyPressed(event)) {
            applySuggestion();
            return true;
        }
        if (InputConstants.getKey(event).getNumericKeyValue().isPresent()) return true;
        String previous = search.getValue();
        if (!search.keyPressed(event)) return search.isFocused() && search.visible && !event.isEscape();
        refreshIfSearchChanged(previous);
        return true;
    }

    private void toggleSearchFocus() {
        playClick();
        if (search.isFocused()) {
            clearSearch();
            refreshPage(0);
        } else {
            owner.setFocused(search);
            search.setFocused(true);
            search.moveCursorToEnd(false);
        }
    }

    void insertText(String text, boolean overwrite) {
        if (search == null) return;
        String previous = search.getValue();
        if (overwrite) search.setValue(text);
        else search.insertText(text);
        refreshIfSearchChanged(previous);
    }

    private void refreshIfSearchChanged(String previous) {
        if (!previous.equals(search.getValue())) refreshPage(0);
    }

    boolean scroll(double x, double y, double horizontalDelta, double delta) {
        if (suggestions.mouseScrolled(x, y, horizontalDelta, delta)) return true;
        if (delta == 0 || !layout.containsBrowser(x, y)) return false;
        turnPage(delta > 0 ? -1 : 1, true);
        return true;
    }

    private static void playClick() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
    }

    boolean isOccluding(int mouseX, int mouseY) {
        return suggestions != null && suggestions.isOccluding(mouseX, mouseY);
    }

    void renderCards(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, int clipTop) {
        cards.render(graphics, mouseX, mouseY, partialTick, clipTop);
    }

    void releaseCards() { cards.release(); }

    void close() {
        cards.close();
        matches = List.of();
        catalog = null;
        page = null;
    }

    void renderControls(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick, boolean switching) {
        boolean rounded = WhiteRoundedUi.active();
        if (rounded && allModelsButton != null && authButtonReady()) {
            int trackL = Math.min(allModelsButton.getX(), Math.min(starModelsButton.getX(), authorizationButton.getX())) - 2;
            int trackT = Math.min(allModelsButton.getY(), Math.min(starModelsButton.getY(), authorizationButton.getY())) - 2;
            int trackR = Math.max(allModelsButton.getRight(), Math.max(starModelsButton.getRight(), authorizationButton.getRight())) + 2;
            int trackB = Math.max(allModelsButton.getBottom(), Math.max(starModelsButton.getBottom(), authorizationButton.getBottom())) + 2;
            com.elfmcys.yesstevemodel.gpu.RoundedRect.pill(guiGraphics, trackL, trackT, trackR - trackL, trackB - trackT,
                    WhiteRoundedUi.withAlpha(WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_CONTAINER), 0.75F));
            com.elfmcys.yesstevemodel.gpu.RoundedRect.pillOutline(guiGraphics, trackL, trackT, trackR - trackL, trackB - trackT, 1.0F,
                    WhiteRoundedUi.withAlpha(WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE), 0.6F));
        }
        int separatorX = uiX("separator"), separatorY = uiY("separator");
        guiGraphics.fill(separatorX, separatorY, separatorX + uiWidth("separator"), separatorY + uiHeight("separator"), rounded ? WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE) : style.color("text"));
        search.extractRenderState(guiGraphics, mouseX, mouseY, partialTick);
        if (search.getValue().isEmpty() && !search.isFocused()) {
            WhiteRoundedUi.drawSearchHint(guiGraphics, font, search, Component.translatable("gui.yes_steve_model.search"), style.color("muted"));
        }
        if (page != null && page.maxPage() > 0) {
            String pageNumber = String.format("%d / %d", page.index() + 1, page.maxPage() + 1);
            int pageX = uiX("pageNumber") + (uiWidth("pageNumber") - font.width(pageNumber)) / 2;
            guiGraphics.text(font, pageNumber, pageX, uiY("pageNumber"), rounded ? WhiteRoundedUi.color(WhiteRoundedUi.INK_SECONDARY) : 0xFFF3EFE0, !rounded);
        }
        renderBreadcrumb(guiGraphics, mouseX, mouseY);
        renderSyncStatus(guiGraphics);
        for (AbstractWidget widget : controls) {
            if (!widget.visible) continue;
            widget.extractRenderState(guiGraphics, mouseX, mouseY, partialTick);
            if (widget instanceof IconButton icon) icon.renderTooltip(guiGraphics, owner, mouseX, mouseY);
        }
        if (switching) return;
        cards.renderTooltips(guiGraphics, mouseX, mouseY);
        suggestions.extractRenderState(guiGraphics, mouseX, mouseY, partialTick);
        if (search.isHovered() && !suggestions.isVisible()) {
            MutableComponent tip = Component.translatable("gui.yes_steve_model.search.tip").withStyle(ChatFormatting.GRAY);
            guiGraphics.nextStratum();
            guiGraphics.setTooltipForNextFrame(this.font, this.font.split(tip, 320), mouseX, mouseY);
        }
    }

    private boolean authButtonReady() {
        return starModelsButton != null && authorizationButton != null;
    }

    private List<BreadcrumbSegment> buildBreadcrumb() {
        List<BreadcrumbSegment> segments = new ArrayList<>();
        if (category != Category.ALL || StringUtils.isBlank(currentPath)) {
            return segments;
        }
        int x = uiX("breadcrumb");
        int y = uiY("breadcrumb");
        segments.add(new BreadcrumbSegment("📂", "", x, y, this.font.width("📂")));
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
        if (segments.isEmpty()) return;
        boolean rounded = WhiteRoundedUi.active();
        if (rounded) {
            BreadcrumbSegment first = segments.getFirst();
            BreadcrumbSegment last = segments.getLast();
            int pillL = first.x - 5;
            int pillT = first.y - 3;
            int pillW = last.x + last.width - first.x + 10;
            WhiteRoundedUi.drawCard(guiGraphics, pillL, pillT, pillW, 14, 7.0F, 1, WhiteRoundedUi.frosted(WhiteRoundedUi.SURFACE_CARD), WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE));
        }
        for (int i = 0; i < segments.size(); i++) {
            BreadcrumbSegment segment = segments.get(i);
            boolean clickable = segment.isClickable(currentPath);
            boolean hovered = clickable && segment.contains(mouseX, mouseY);
            if (rounded) {
                int color = hovered ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : WhiteRoundedUi.color(clickable ? WhiteRoundedUi.INK_SECONDARY : WhiteRoundedUi.INK);
                guiGraphics.text(this.font, segment.label, segment.x, segment.y, color, false);
                if (hovered) guiGraphics.fill(segment.x, segment.y + 9, segment.x + segment.width, segment.y + 10, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY));
            } else {
                guiGraphics.text(this.font, segment.label, segment.x, segment.y, hovered ? 0x00FFFFA0 : 0x00F3EFE0);
                if (hovered) guiGraphics.fill(segment.x, segment.y + 9, segment.x + segment.width, segment.y + 10, 0xFFFFFF60);
            }
            if (i > 0 && i < segments.size() - 1) {
                guiGraphics.text(this.font, "/", segment.x + segment.width + this.font.width(" "), segment.y, rounded ? WhiteRoundedUi.color(WhiteRoundedUi.INK_DISABLED) : 0xFF777777, !rounded);
            }
        }
    }

    private boolean breadcrumbClicked(double mouseX, double mouseY) {
        for (BreadcrumbSegment segment : buildBreadcrumb()) {
            if (segment.isClickable(currentPath) && segment.contains(mouseX, mouseY)) {
                playClick();
                currentPath = segment.targetPath;
                refreshPage(0);
                return true;
            }
        }
        return false;
    }

    private void renderSyncStatus(GuiGraphicsExtractor guiGraphics) {
        boolean rounded = WhiteRoundedUi.active();
        var transfer = ClientModelManager.currentTransfer();
        var state = ClientModelManager.getSyncStatus().getCurrentState();
        var progress = ClientModelManager.remoteSyncProgress();
        if (transfer != null || (state == ClientModelManager.SyncState.SYNCING && progress.totalModels() > 0)) {
            int right = uiX("syncStatus") + uiWidth("syncStatus");
            int left = Math.max(uiX("syncStatus"), uiX("next") + uiWidth("next") + 3);
            int top = uiY("syncStatus");
            if (right > left) {
                String label = transfer != null ? ModelTransferIndicator.compactLabel(transfer)
                        : progress.syncedModels() + "/" + progress.totalModels();
                label = this.font.plainSubstrByWidth(label, right - left);
                guiGraphics.text(this.font, label, right - this.font.width(label), top, style.color("text"), !rounded);
                syncProgressBar.render(guiGraphics, left, top + 9 + 1, right - left, 3,
                        progress, transfer, state == ClientModelManager.SyncState.IDLE, style.motionEnabled());
            }
            return;
        }
        syncProgressBar.reset();
        MutableComponent syncHint;
        switch (state) {
            case WAITING:
                syncHint = Component.translatable("gui.yes_steve_model.sync_hint.waiting");
                break;
            case LOADING:
                syncHint = Component.translatable("gui.yes_steve_model.sync_hint.loading");
                break;
            case PREPARING:
                syncHint = Component.translatable("gui.yes_steve_model.sync_hint.preparing");
                break;
            case SYNCING:
                syncHint = Component.translatable("gui.yes_steve_model.sync_hint.syncing");
                break;
            default:
                return;
        }
        int hintX = uiX("syncStatus") + uiWidth("syncStatus") - this.font.width(syncHint);
        int hintY = uiY("syncStatus");
        guiGraphics.text(this.font, syncHint, hintX, hintY + Math.round(2.5F), rounded ? WhiteRoundedUi.color(WhiteRoundedUi.INK_SECONDARY) : 0xFF000000 | TextColor.DARK_GRAY.getValue(), !rounded);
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

        private boolean isClickable(String currentPath) {
            return !this.targetPath.isEmpty() && !this.targetPath.equals(currentPath);
        }

        private boolean contains(double mouseX, double mouseY) {
            return mouseX >= this.x && mouseX <= this.x + this.width && mouseY >= this.y && mouseY <= this.y + 9;
        }
    }
}
