package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.gui.UiIcon;
import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.ClientModelBlacklist;
import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.entity.PlayerPreviewEntity;
import com.elfmcys.yesstevemodel.client.gui.GallerySelection.Branch;
import com.elfmcys.yesstevemodel.client.gui.GallerySelection.TreeRow;
import com.elfmcys.yesstevemodel.client.gui.button.ModelButton;
import com.elfmcys.yesstevemodel.client.gui.layout.GalleryStyle;
import com.elfmcys.yesstevemodel.client.gui.layout.UiMotion;
import com.elfmcys.yesstevemodel.client.gui.metadata.ModelDisplayAssets;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.client.renderer.RendererManager;
import com.elfmcys.yesstevemodel.client.upload.IResourceLocatable;
import com.elfmcys.yesstevemodel.client.upload.UploadManager;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.sdl.SDLScancode;

import java.util.*;

/** A mode of PlayerModelScreen, sharing its lifetime and navigation, never a separate Screen. */
final class ModelDisableView implements AutoCloseable {
    private static final UiIcon[] ACTION_ICONS = {UiIcon.SELECT_ALL, UiIcon.CLEAR, UiIcon.REFRESH, UiIcon.BACK};
    private static final Component WATERMARK_BRAND = Component.literal("YSME");
    private static final int WATERMARK_ROW_STEP = 16;
    private static final long WATERMARK_PERIOD_MS = 24_000;
    private static final float WATERMARK_TEXT_SCALE = .88f;
    private final PlayerModelScreen owner;
    final GallerySelection selection = new GallerySelection();
    private final ModelDisableCatalog catalog = new ModelDisableCatalog();
    private List<GallerySelection.Model> publishedModels;
    private String publishedLocale;
    private final GalleryThumbnails thumbnails = new GalleryThumbnails();
    private final List<AbstractWidget> widgets = new ArrayList<>();
    private final List<AbstractWidget> treeWidgets = new ArrayList<>();
    private final List<ModelCard> cards = new ArrayList<>();
    private final Map<String, UiMotion> locks = new HashMap<>();
    private final Map<String, CardTextures> cardTextures = new HashMap<>();
    private long frameVersion;
    private GalleryStyle style;
    private GalleryStyle.Layout layout;
    private GalleryStyle.Frame frame;
    private Font font;
    private EditBox search;
    private TreeMenu treeMenu;
    private Branch revealBranch;
    private Component status;
    private boolean failed, refreshing;
    private int pageSize;

    ModelDisableView(PlayerModelScreen owner, GalleryStyle style) {
        this(owner, style, null);
    }
    ModelDisableView(PlayerModelScreen owner, GalleryStyle style, Collection<GallerySelection.Model> initialModels) {
        this.owner = owner; this.style = style;
        if (initialModels == null) reload(); else selection.replace(initialModels);
    }
    void setStyle(GalleryStyle style) { this.style = style; }
    boolean reload() {
        if (refreshing) return false;
        try {
            List<GallerySelection.Model> models = catalog.read();
            publishedLocale = Minecraft.getInstance().getLanguageManager().getSelected();
            if (models.equals(publishedModels)) return false;
            selection.replace(models);
            publishedModels = models;
        } catch (Exception error) {
            failed = true; status = text("load_failed");
            YesSteveModel.LOGGER.error("[YSM] Failed to list the model gallery", error);
        }
        return true;
    }
    void init(GalleryStyle.Layout layout) {
        if (publishedLocale != null && !publishedLocale.equals(Minecraft.getInstance().getLanguageManager().getSelected())) reload();
        this.layout = layout;
        GalleryStyle.Frame frame = layout.frame();
        GalleryStyle.Grid cardGrid = layout.grid();
        if (treeMenu != null) {
            treeMenu = null;
            owner.setFocused(null);
        }
        Map<GallerySelection.Model, ModelCard> previousCards = new HashMap<>();
        for (ModelCard card : cards) previousCards.put(card.model, card);
        widgets.clear(); treeWidgets.clear(); cards.clear();
        font = Minecraft.getInstance().font;
        this.frame = frame;
        var bounds = style.rect("search");
        boolean focused = search != null && search.isFocused();
        int cursor = search == null ? selection.search.length() : search.getCursorPosition();
        search = WhiteRoundedUi.createSearchBox(font, frame.x(bounds.x()), frame.y(bounds.y()), frame.size(bounds.width()), frame.size(bounds.height()), text("search"), true);
        search.setMaxLength(256); search.setValue(selection.search); search.setFocused(focused);
        search.moveCursorTo(Math.min(cursor, selection.search.length()), false);
        search.setResponder(value -> { selection.search = value; selection.page = 0; rebuild(); });
        add(search);
        if (focused) owner.setFocused(search);
        var directory = style.rect("disableTree");
        int row = style.integer("treeRowHeight"), padding = style.integer("padding");
        int treeLeft = frame.x(directory.x() + padding), treeWidth = frame.size(directory.width() - padding * 2);
        var all = new ActionButton(treeLeft, frame.y(directory.y() + style.number("treeAllY")), treeWidth, frame.size(row),
                text("all", selection.size()), () -> navigate(Branch.ALL)) {
            @Override public void extractContents(GuiGraphicsExtractor graphics) {
                drawTreeRowBackground(graphics, this);
                int middle = getY() + getHeight() / 2;
                GalleryTreeArt.library(graphics, getX() + 3, middle - 4, style.color("treeSource"));
                graphics.text(font, treeLabel(getMessage(), getWidth() - 19), getX() + 16, middle - 4, style.color("text"), false);
            }
        };
        all.selected = selection.current().equals(Branch.ALL);
        treeWidgets.add(all); add(all);
        float treeY = directory.y() + style.number("treeStartY");
        List<TreeRow> tree = selection.treeRows();
        int capacity = Math.max(1, (int) (directory.height() - style.number("treeStartY") - style.number("treeBottomReserve")) / row);
        if (revealBranch != null) {
            for (int index = 0; index < tree.size(); index++) {
                TreeRow target = tree.get(index);
                if (!target.branch().equals(revealBranch)) continue;
                int wanted = target.expanded() && capacity > 1 ? 2 : 1;
                selection.treeScroll = Math.clamp(selection.treeScroll, index + wanted - capacity, index);
                break;
            }
            revealBranch = null;
        }
        selection.treeScroll = Math.clamp(selection.treeScroll, 0, Math.max(0, tree.size() - capacity));
        for (int i = selection.treeScroll; i < Math.min(tree.size(), selection.treeScroll + capacity); i++) {
            float y = treeY + (i - selection.treeScroll) * row;
            TreeButton item = new TreeButton(treeLeft, frame.y(y), treeWidth, Math.max(1, frame.y(y + row) - frame.y(y)), tree.get(i));
            treeWidgets.add(item);
            add(item);
        }
        String[] actions = {"select_all", "clear", "retry", "back"};
        String[] regions = {"selectAll", "clearSelection", "retry", "returnToModels"};
        Runnable[] callbacks = {() -> { selection.selectVisible(); rebuild(); }, () -> { selection.selected.clear(); rebuild(); },
                () -> { status = null; failed = false; reload(); rebuild(); }, owner::leaveModelDisableMode};
        for (int i = 0; i < actions.length; i++) {
            final int icon = i;
            var region = style.rect(regions[i]);
            ActionButton button = new ActionButton(frame.x(region.x()), frame.y(region.y()), frame.size(region.width()), frame.size(region.height()), text(actions[i]), callbacks[i]);
            button.icon = ACTION_ICONS[icon];
            if (icon == 0) button.active = selection.filtered().stream().anyMatch(model -> !model.disabled() && !model.protectedModel());
            if (icon == 1) button.active = !selection.selected.isEmpty();
            add(button);
        }
        AbstractWidget disabledOnly = WhiteRoundedUi.createCheckbox(font, cardGrid.x(), Math.max(2, layout.region("browser").top() - 18), cardGrid.width(),
                text("show_disabled_only"), selection.showDisabledOnly, false, checked -> {
                    selection.showDisabledOnly = checked;
                    selection.page = 0;
                    rebuild();
                });
        disabledOnly.setX(cardGrid.right() - disabledOnly.getWidth());
        add(disabledOnly);
        pageSize = cardGrid.pageSize();
        var visible = selection.page(pageSize);
        Set<String> visibleIds = new HashSet<>();
        for (int i = 0; i < visible.size(); i++) {
            var model = visible.get(i); visibleIds.add(model.id());
            UiMotion lock = locks.computeIfAbsent(model.id(), id -> new UiMotion(model.disabled() ? 1 : 0));
            lock.to(model.disabled() ? 1 : 0, style.duration(model.disabled() ? "lock" : "unlock"), Util.getMillis());
            ModelCard card = previousCards.remove(model);
            if (card == null) {
                card = new ModelCard(cardGrid.cardX(i), cardGrid.cardY(i), cardGrid.cardWidth(), cardGrid.cardHeight(), model, lock);
            } else {
                card.setX(cardGrid.cardX(i));
                card.setY(cardGrid.cardY(i));
                card.setWidth(cardGrid.cardWidth());
                card.setHeight(cardGrid.cardHeight());
            }
            cards.add(card);
            add(card);
        }
        for (ModelCard card : previousCards.values()) {
            if (selection.selected.contains(card.model.id())) card.captureLastFrame();
            card.releasePreview();
        }
        // The old page is still in the framebuffer until the next GUI render.
        thumbnails.capturePendingImmediately();
        thumbnails.retain(visibleIds, selection.selected);
        cardTextures.keySet().retainAll(visibleIds);
        refreshPreviewRequests();
        var action = style.rect("disableAction");
        ActionButton disable = button(action.x(), action.y(), action.width(), action.height(), text("disable_count", selection.selected.size()), this::disable, true);
        disable.active = !selection.selected.isEmpty(); disable.danger = true;
        var previousRegion = style.rect("previous");
        ActionButton previous = button(previousRegion.x(), previousRegion.y(), previousRegion.width(), previousRegion.height(), Component.translatable("gui.yes_steve_model.pre_page"), () -> { selection.page--; rebuild(); }, false);
        previous.active = selection.page > 0;
        var nextRegion = style.rect("next");
        ActionButton next = button(nextRegion.x(), nextRegion.y(), nextRegion.width(), nextRegion.height(), Component.translatable("gui.yes_steve_model.next_page"), () -> { selection.page++; rebuild(); }, false);
        next.active = selection.page < selection.pages(pageSize) - 1;
    }

    void refreshPreviewRequests() {
        Set<String> ids = new HashSet<>();
        for (ModelCard card : cards) {
            String id = card.model.id();
            if (!card.model.disabled() && ClientModelManager.hasCatalogEntry(id)) ids.add(id);
        }
        ClientModelManager.setPreviewRequests(this, ids);
    }
    private void rebuild() { owner.init(); }
    private void navigate(Branch branch) {
        selection.navigate(branch);
        revealBranch = branch;
        rebuild();
    }
    private void add(AbstractWidget widget) { widgets.add(widget); owner.addGalleryWidget(widget); }
    private ActionButton button(float x, float y, float width, float height, Component label, Runnable action, boolean selected) {
        ActionButton result = new ActionButton(frame.x(x), frame.y(y), frame.size(width), frame.size(height), label, action);
        result.selected = selected; add(result); return result;
    }
    void renderControls(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        for (AbstractWidget widget : widgets) {
            if (!(widget instanceof ModelCard) && !treeWidgets.contains(widget)) widget.extractRenderState(g);
        }
        if (search.getValue().isEmpty() && !search.isFocused()) {
            WhiteRoundedUi.drawSearchHint(g, font, search, text("search"), style.color("muted"));
        }
        String pageStr = (selection.page + 1) + "/" + selection.pages(pageSize);
        var pageNumber = style.rect("pageNumber");
        int pageX = frame.x(pageNumber.x() + (pageNumber.width() - font.width(pageStr)) / 2.0F);
        int pageY = frame.y(pageNumber.y());
        if (WhiteRoundedUi.active()) {
            g.text(font, pageStr, pageX, pageY, WhiteRoundedUi.color(WhiteRoundedUi.INK_SECONDARY), false);
        } else {
            g.centeredText(font, Component.literal(pageStr), frame.x(pageNumber.x() + pageNumber.width() / 2.0F), pageY, style.color("text"));
        }
        if (status != null) {
            var lines = font.split(status, frame.size(style.number("width")));
            int y = frame.y(style.number("height") + 5);
            for (int i = 0; i < Math.min(2, lines.size()); i++) g.text(font, lines.get(i), frame.x(), y + i * 10, style.color(failed ? "error" : "muted"), false);
        }
    }
    void renderTree(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, double progress) {
        var tree = style.rect("disableTree");
        int left = frame.x(tree.x()), top = frame.y(tree.y());
        int right = frame.x(tree.x() + tree.width()), bottom = frame.y(tree.y() + tree.height());
        int offset = (int) Math.round((1 - progress) * (bottom - top));
        if (bottom - offset <= top) return;
        graphics.enableScissor(left, top, right, bottom);
        try {
            graphics.fill(left, top - offset, right, bottom - offset, style.color("directory"));
            graphics.text(font, text("directories"), frame.x(tree.x() + 7), frame.y(tree.y() + style.number("treeHeadingY")) - offset, style.color("text"), false);
            for (AbstractWidget widget : treeWidgets) {
                if (widget.getBottom() - offset > top) {
                    ScreenRenderHelper.extractScrolledWidget(widget, graphics, mouseX, mouseY, partialTick, 0, offset);
                    if (treeMenu != null && treeMenu.row == widget) outline(graphics, widget.getX(), widget.getY() - offset, widget.getWidth(), widget.getHeight(), style.color("focus"));
                }
            }
            if (offset > 0) graphics.fill(left, bottom - offset - 1, right, bottom - offset, style.color("muted"));
        } finally {
            graphics.disableScissor();
        }
    }
    void renderCards(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, int clipBottom) {
        frameVersion++;
        for (ModelCard card : cards) {
            if (card.getY() < clipBottom) card.extractRenderState(graphics);
            else card.releasePreview();
        }
        if (cards.isEmpty()) {
            var grid = style.rect("grid");
            graphics.centeredText(font, text(selection.search.isEmpty() ? "empty" : "no_results"),
                    frame.x(grid.x() + grid.width() / 2.0F), frame.y(grid.y() + 24), style.color("muted"));
        }
    }
    boolean scroll(double x, double y, double delta) {
        if (treeMenu != null) return true;
        if (delta == 0) return false;
        if (style.rect("disableTree").contains(frame.localX(x), frame.localY(y))) selection.treeScroll += delta > 0 ? -3 : 3;
        else if (layout.containsBrowser(x, y)) selection.page += delta > 0 ? -1 : 1;
        else return false;
        rebuild(); return true;
    }
    boolean key(KeyEvent event) {
        if (treeMenu != null) {
            if (event.isEscape()) closeTreeMenu();
            else if (event.isUp() || event.isDown() || event.isCycleFocus()) treeMenu.cycleFocus(event.isUp() || (event.isCycleFocus() && event.hasShiftDown()));
            else if (owner.getFocused() instanceof TreeMenuItem item) item.keyPressed(event);
            return true;
        }
        if ((event.key() == SDLScancode.SDL_SCANCODE_APPLICATION || (event.key() == InputConstants.KEY_F10 && event.hasShiftDown()))
                && owner.getFocused() instanceof AbstractWidget row && treeWidgets.contains(row)) {
            openTreeMenu(row, row.getX(), row.getBottom());
            treeMenu.cycleFocus(false);
            return true;
        }
        if (event.isEscape()) { owner.leaveModelDisableMode(); return true; }
        if (event.hasControlDownWithQuirk() && event.shortcutKey() == InputConstants.KEYCODE_F) { owner.setFocused(search); search.setFocused(true); return true; }
        if (!search.isFocused() && event.hasControlDownWithQuirk() && event.shortcutKey() == InputConstants.KEYCODE_A) { selection.selectVisible(); rebuild(); return true; }
        if (!search.isFocused() && (event.key() == InputConstants.KEY_PAGEUP || event.key() == InputConstants.KEY_PAGEDOWN)) {
            selection.page += event.key() == InputConstants.KEY_PAGEUP ? -1 : 1; rebuild(); return true;
        }
        if (owner.getFocused() instanceof TreeButton tree && tree.entry.expandable() && (event.isLeft() || event.isRight())) {
            tree.expand(event.isRight()); return true;
        }
        return false;
    }
    void insertText(String text, boolean overwrite) {
        if (overwrite) search.setValue(text); else search.insertText(text);
    }
    void reconcileFocus() {
        if (treeMenu != null) return;
        if (!(owner.getFocused() instanceof AbstractWidget old) || widgets.contains(old)) return;
        AbstractWidget replacement = widgets.stream().filter(widget -> sameControl(old, widget)).findFirst().orElse(null);
        owner.setFocused(replacement);
        if (replacement != null) replacement.setFocused(true);
    }
    private boolean sameControl(AbstractWidget before, AbstractWidget after) {
        if (before instanceof ModelCard a && after instanceof ModelCard b) return a.model.id().equals(b.model.id());
        if (before instanceof TreeButton a && after instanceof TreeButton b) return a.entry.branch().equals(b.entry.branch());
        return before.getClass() == after.getClass() && before.getMessage().equals(after.getMessage());
    }
    private void disable() {
        disable(List.copyOf(selection.selected));
    }
    private void disable(List<String> selected) {
        if (selected.isEmpty()) return;
        Set<String> disabling = Set.copyOf(selected);
        for (ModelCard card : cards) if (disabling.contains(card.model.id())) card.captureLastFrame();
        thumbnails.capturePendingImmediately();
        try {
            int count = ClientModelBlacklist.disableModels(selected);
            GalleryThumbnails.persistCaptured(selected);
            selection.setDisabled(selected, true); failed = false; status = text("saved", count);
            refreshing = true;
            try { ClientModelManager.onModelsDisabled(selected); } finally { refreshing = false; }
        } catch (RuntimeException error) { failure(error); }
        rebuild();
    }
    private void restore(List<GallerySelection.Model> models) {
        try {
            List<String> ids = new ArrayList<>();
            for (var model : models) {
                if (!model.legacyDisabled() || catalog.enableLegacy(model.id())) ids.add(model.id());
            }
            failed = ids.size() != models.size();
            status = failed ? text("legacy_rule") : models.size() == 1 ? text("restored", models.getFirst().name()) : text("restored_count", ids.size());
            if (!ids.isEmpty()) {
                ClientModelBlacklist.enableModels(ids);
                selection.setDisabled(ids, false);
                refreshing = true;
                try { ClientModelManager.onModelsEnabled(ids); } finally { refreshing = false; }
            }
        } catch (Exception error) { failure(error); }
        rebuild();
    }
    private void failure(Exception error) {
        failed = true; status = text("save_failed"); YesSteveModel.LOGGER.error("[YSM] Failed to save gallery selection", error);
    }
    static Component text(String key, Object... args) { return Component.translatable("gui.yes_steve_model.config.model_blacklist." + key, args); }
    @Override public void close() {
        ClientModelManager.setPreviewRequests(this, Set.of());
        cards.forEach(ModelCard::releasePreview);
        cardTextures.clear();
        thumbnails.close();
    }

    private class ActionButton extends Button {
        boolean selected, danger;
        UiIcon icon;
        private final UiMotion hover = new UiMotion(0);
        ActionButton(int x, int y, int width, int height, Component label, Runnable action) {
            super(x, y, width, height, label, button -> action.run(), DEFAULT_NARRATION);
            setTooltip(Tooltip.create(label));
        }
        @Override public void extractContents(GuiGraphicsExtractor g) {
            hover.to(isHighlighted() ? 1 : 0, style.duration("hover"), Util.getMillis());
            if (WhiteRoundedUi.active()) drawRounded(g);
            else drawDefault(g);
        }
        private void drawRounded(GuiGraphicsExtractor g) {
            float hoverAmount = (float) hover.value(Util.getMillis());
            float radius = Math.min(getWidth(), getHeight()) <= 22 ? Math.min(getWidth(), getHeight()) * 0.5F : 6.0F;
            int fill, border, ink;
            if (!active) {
                fill = WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_CONTAINER);
                border = WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_CONTAINER_HIGH);
                ink = WhiteRoundedUi.color(WhiteRoundedUi.INK_DISABLED);
            } else if (danger) {
                fill = blend(WhiteRoundedUi.color(WhiteRoundedUi.DANGER), WhiteRoundedUi.color(WhiteRoundedUi.DANGER_HOVER), hoverAmount);
                border = fill; ink = WhiteRoundedUi.ON_PRIMARY;
            } else if (selected) {
                fill = blend(WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY), WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY_HOVER), hoverAmount);
                border = fill; ink = WhiteRoundedUi.ON_PRIMARY;
            } else {
                fill = blend(WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_CONTAINER), WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER), hoverAmount);
                border = isHighlighted() ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE);
                ink = isHighlighted() ? WhiteRoundedUi.color(WhiteRoundedUi.ON_PRIMARY_CONTAINER) : WhiteRoundedUi.color(WhiteRoundedUi.INK);
            }
            RoundedRect.fill(g, getX(), getY(), getWidth(), getHeight(), radius, fill);
            RoundedRect.outline(g, getX(), getY(), getWidth(), getHeight(), radius, 1.0F, border);
            if (icon != null) {
                int tint = !active ? WhiteRoundedUi.color(WhiteRoundedUi.INK_DISABLED)
                        : !danger && !selected ? (isHighlighted() ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : WhiteRoundedUi.color(WhiteRoundedUi.INK_SECONDARY))
                        : WhiteRoundedUi.ON_PRIMARY;
                icon.draw(g, getX() + (getWidth() - 16) / 2, getY() + (getHeight() - 16) / 2, 16, tint);
            } else {
                String label = font.plainSubstrByWidth(danger && getWidth() < 44 ? text("disable_short").getString() : getMessage().getString(), Math.max(1, getWidth() - 6));
                g.text(font, label, getX() + (getWidth() - font.width(label)) / 2, getY() + (getHeight() - 8) / 2, ink, false);
            }
        }
        private void drawDefault(GuiGraphicsExtractor g) {
            int base = style.color(danger ? "danger" : selected ? "selected" : "button");
            int color = blend(base, style.color(danger ? "danger" : "hover"), (float) hover.value(Util.getMillis()));
            color = (color & 0xFFFFFF) | (base & 0xFF000000);
            g.fill(getX(), getY(), getRight(), getBottom(), color);
            if (isHighlighted()) outline(g, getX(), getY(), getWidth(), getHeight(), style.color(danger ? "dangerFocus" : "focus"));
            if (icon != null) {
                icon.draw(g, getX() + (getWidth() - 16) / 2, getY() + (getHeight() - 16) / 2, 16, style.color(active ? "text" : "disabled"));
            } else g.centeredText(font, font.plainSubstrByWidth(danger && getWidth() < 44 ? text("disable_short").getString() : getMessage().getString(), Math.max(1, getWidth() - 4)), getX() + getWidth() / 2,
                    getY() + (getHeight() - 8) / 2, style.color(active ? "text" : "disabled"));
        }
    }
    boolean hasTreeMenu() { return treeMenu != null; }

    boolean treeMenuClicked(MouseButtonEvent event, boolean doubleClick) {
        boolean wasOpen = treeMenu != null;
        if (wasOpen) {
            for (TreeMenuItem item : treeMenu.items) {
                if (item.getRectangle().containsPoint((int) event.x(), (int) event.y())) {
                    if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) item.mouseClicked(event, doubleClick);
                    return true;
                }
            }
            closeTreeMenu();
        }
        if (event.button() == InputConstants.MOUSE_BUTTON_RIGHT) {
            for (AbstractWidget row : treeWidgets) {
                if (row.isMouseOver(event.x(), event.y())) {
                    openTreeMenu(row, (int) event.x(), (int) event.y());
                    return true;
                }
            }
        }
        return wasOpen;
    }

    private void openTreeMenu(AbstractWidget row, int x, int y) {
        var actions = selection.treeActions(row instanceof TreeButton tree ? tree.entry.branch() : Branch.ALL);
        treeMenu = new TreeMenu(row, x, y, actions);
        owner.setFocused(null);
    }

    private void closeTreeMenu() {
        treeMenu.items.forEach(owner::removeGalleryWidget);
        owner.setFocused(treeMenu.row);
        treeMenu = null;
    }

    void renderTreeMenu(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (treeMenu == null) return;
        graphics.nextStratum();
        var first = treeMenu.items.getFirst();
        var last = treeMenu.items.getLast();
        if (WhiteRoundedUi.active()) {
            WhiteRoundedUi.drawCard(graphics, first.getX() - 2, first.getY() - 2, last.getRight() - first.getX() + 4, last.getBottom() - first.getY() + 4,
                    6.0F, 2, WhiteRoundedUi.SURFACE_CARD, WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE));
        } else graphics.fill(first.getX() - 1, first.getY() - 1, last.getRight() + 1, last.getBottom() + 1, style.color("muted"));
        for (TreeMenuItem item : treeMenu.items) item.extractRenderState(graphics);
    }

    private final class TreeMenu {
        final AbstractWidget row;
        final List<TreeMenuItem> items;

        TreeMenu(AbstractWidget row, int x, int y, GallerySelection.TreeActions actions) {
            this.row = row;
            Component enable = text("enable_all"), disable = text("disable_all");
            int width = Math.min(owner.width - 2, Math.max(font.width(enable), font.width(disable)) + 16);
            int height = Math.max(font.lineHeight + 6, frame.size(style.integer("treeRowHeight")));
            int left = Math.clamp(x, 1, owner.width - width - 1);
            int top = Math.clamp(y, 1, Math.max(1, owner.height - height * 2 - 1));
            TreeMenuItem enableButton = new TreeMenuItem(left, top, width, height, enable, () -> restore(actions.toEnable()));
            TreeMenuItem disableButton = new TreeMenuItem(left, top + height, width, height, disable, () -> disable(actions.toDisable()));
            enableButton.active = !actions.toEnable().isEmpty();
            disableButton.active = !actions.toDisable().isEmpty();
            items = List.of(enableButton, disableButton);
            items.forEach(owner::addGalleryWidget);
        }

        void cycleFocus(boolean backwards) {
            var order = backwards ? items.reversed() : items;
            int start = owner.getFocused() instanceof TreeMenuItem focused ? order.indexOf(focused) + 1 : 0;
            for (int step = 0; step < order.size(); step++) {
                var item = order.get((start + step) % order.size());
                if (item.active) { owner.setFocused(item); return; }
            }
        }
    }

    private final class TreeMenuItem extends Button {
        TreeMenuItem(int x, int y, int width, int height, Component label, Runnable action) {
            super(x, y, width, height, label, button -> { closeTreeMenu(); action.run(); }, DEFAULT_NARRATION);
        }
        @Override public void extractContents(GuiGraphicsExtractor graphics) {
            if (WhiteRoundedUi.active()) {
                if (active && isHighlighted()) RoundedRect.fill(graphics, getX(), getY(), getWidth(), getHeight(), 4.0F, WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER));
                if (isFocused()) RoundedRect.outline(graphics, getX(), getY(), getWidth(), getHeight(), 4.0F, 1.0F, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY));
                graphics.text(font, getMessage(), getX() + 8, getY() + (getHeight() - font.lineHeight) / 2,
                        active ? (isHighlighted() ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : WhiteRoundedUi.color(WhiteRoundedUi.INK)) : WhiteRoundedUi.color(WhiteRoundedUi.INK_DISABLED), false);
            } else {
                graphics.fill(getX(), getY(), getRight(), getBottom(), style.color(active && isHighlighted() ? "selected" : "browser"));
                if (isFocused()) outline(graphics, getX(), getY(), getWidth(), getHeight(), style.color("focus"));
                graphics.text(font, getMessage(), getX() + 8, getY() + (getHeight() - font.lineHeight) / 2, style.color(active ? "text" : "muted"), false);
            }
        }
    }

    private void drawTreeRowBackground(GuiGraphicsExtractor graphics, ActionButton row) {
        if (WhiteRoundedUi.active()) {
            int bg = row.selected ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY_CONTAINER) : row.isHovered() ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER) : 0;
            if (bg != 0) RoundedRect.pill(graphics, row.getX(), row.getY() + 1, row.getWidth(), Math.max(1, row.getHeight() - 2), bg);
            if (row.isFocused()) RoundedRect.pillOutline(graphics, row.getX(), row.getY() + 1, row.getWidth(), Math.max(1, row.getHeight() - 2), 1.0F, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY));
        } else {
            graphics.fill(row.getX(), row.getY(), row.getRight(), row.getBottom(), style.color(row.selected ? "selected" : row.isHovered() ? "hover" : "directory"));
            if (row.isFocused()) outline(graphics, row.getX(), row.getY(), row.getWidth(), row.getHeight(), style.color("focus"));
        }
    }
    private String treeLabel(Component label, int width) {
        String name = label.getString();
        if (font.width(name) <= width) return name;
        int ellipsis = font.width("…");
        return width < ellipsis ? "" : font.plainSubstrByWidth(name, width - ellipsis) + "…";
    }
    private final class TreeButton extends ActionButton {
        private final TreeRow entry;
        private final Component label;
        private final String count;
        private final int indent, maxInset;
        TreeButton(int x, int y, int width, int height, TreeRow entry) {
            this(x, y, width, height, entry, entry.branch().path().isEmpty() ? text(entry.branch().source()) : Component.literal(ModelDisableCatalog.basename(entry.branch().path())),
                    entry.disabled() + "/" + entry.total());
        }
        TreeButton(int x, int y, int width, int height, TreeRow entry, Component label, String count) {
            super(x, y, width, height, label.copy().append(" " + count), () -> {});
            this.entry = entry;
            this.label = label;
            this.count = count;
            indent = frame.size(style.integer("treeIndent"));
            maxInset = Math.max(0, width - font.width(count) - 44);
            selected = selection.current().equals(entry.branch());
            if (!entry.branch().path().isEmpty()) setTooltip(Tooltip.create(text(entry.branch().source()).copy().append(" / " + entry.branch().path()).append("\n" + count)));
        }
        private int disclosureX(int depth) { return getX() + 4 + Math.min(maxInset, depth * indent); }
        private void expand(boolean open) {
            selection.setExpanded(entry.branch(), open);
            revealBranch = entry.branch();
            rebuild();
        }
        @Override public void onClick(MouseButtonEvent event, boolean doubleClick) {
            int disclosure = disclosureX(entry.followingSiblings().size());
            if (entry.expandable() && event.x() >= disclosure - 4 && event.x() < disclosure + 4) expand(!entry.expanded());
            else navigate(entry.branch());
        }
        @Override public void onPress(InputWithModifiers input) { navigate(entry.branch()); }
        @Override public void extractContents(GuiGraphicsExtractor graphics) {
            drawTreeRowBackground(graphics, this);
            int middle = getY() + getHeight() / 2;
            var siblings = entry.followingSiblings();
            int disclosure = disclosureX(siblings.size()), guide = style.color("treeGuide");
            for (int level = 0; level < siblings.size(); level++) {
                int column = disclosureX(level);
                if (column >= disclosure) break;
                boolean elbow = level == siblings.size() - 1;
                if (elbow || siblings.get(level)) graphics.fill(column, getY(), column + 1, siblings.get(level) ? getBottom() : middle + 1, guide);
                int end = disclosure - (entry.expandable() ? 3 : 0);
                if (elbow && end > column) graphics.fill(column, middle, end, middle + 1, guide);
            }
            if (entry.expanded()) graphics.fill(disclosure, middle + 3, disclosure + 1, getBottom(), guide);
            if (entry.expandable()) GalleryTreeArt.disclosure(graphics, disclosure, middle, entry.expanded(), style.color("muted"));
            int icon = disclosure + 5;
            if (entry.branch().path().isEmpty()) GalleryTreeArt.source(graphics, icon, middle - 4, entry.branch().source(), style.color("treeSource"));
            else GalleryTreeArt.folder(graphics, icon, middle - 4, entry.expanded(), style.color("treeFolder"), style.color("treeFolderShade"));
            int nameX = icon + 12, countX = getRight() - font.width(count) - 3;
            graphics.text(font, treeLabel(label, countX - nameX - 3), nameX, middle - 4, style.color("text"), false);
            graphics.text(font, count, countX, middle - 4, style.color("muted"), false);
        }
    }
    private final class ModelCard extends ActionButton {
        private final GallerySelection.Model model;
        private final UiMotion lock;
        private ModelAssembly textureAssembly;
        private PlayerPreviewEntity preview;
        private int captureX, captureY, captureWidth, captureHeight;
        private final Component displayName;
        private final Component displayId;
        ModelCard(int x, int y, int w, int h, GallerySelection.Model model, UiMotion lock) {
            super(x, y, w, h, Component.literal(model.name()).append(" ").append(text(model.disabled() ? "restore" : model.protectedModel() ? "required" : "select")), () -> {});
            this.model = model; this.lock = lock;
            displayName = Component.literal(model.name());
            displayId = Component.literal(ModelDisableCatalog.basename(model.id()));
            setTooltip(Tooltip.create(Component.literal(model.id()).append("\n").append(text(model.disabled() ? "restore" : model.protectedModel() ? "required" : "select"))));
        }
        @Override public void onPress(InputWithModifiers input) {
            if (model.disabled()) restore(List.of(model));
            else {
                boolean selected = selection.selected.contains(model.id());
                selection.toggle(model.id());
                if (selected) thumbnails.forget(model.id());
                status = null; failed = false; rebuild();
            }
        }
        private int labelHeight() {
            return frame.scale() >= style.number("minimumCardScale")
                    ? frame.size(style.number("cardLabelHeight")) : style.integer("cardLabelHeight");
        }
        private void captureLastFrame() {
            if (preview == null || !preview.isModelReady()) return;
            thumbnails.requestCapture(model.id(), frameVersion, captureX, captureY, captureWidth, captureHeight);
        }
        private void releasePreview() {
            if (preview != null) preview.resetModel();
            preview = null;
            textureAssembly = null;
        }
        @Override public void extractContents(GuiGraphicsExtractor g) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            long now = Util.getMillis();
            float amount = (float) lock.value(now);
            ModelAssembly assembly = model.disabled() ? null : ClientModelManager.getModelContext(model.id()).orElse(null);
            if (assembly != textureAssembly) {
                releasePreview();
                if (assembly != null) {
                    cacheCardTextures(model.id(), assembly);
                    preview = PlayerPreviewEntity.forCard();
                    preview.initModelWithTexture(model.id(), assembly.getAnimationBundle().getDefaultTextureName());
                    preview.getAnimationStateMachine().setCurrentAnimation(assembly.getModelData().getModelProperties().getPreviewAnimation());
                    textureAssembly = assembly;
                }
            }
            boolean rounded = WhiteRoundedUi.active();
            boolean checked = selection.selected.contains(model.id());
            // Model cards stay square even in the rounded UI theme.
            if (rounded) {
                int cardFill = checked ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER)
                        : isHighlighted() ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_CONTAINER) : style.color("card");
                int cardBorder = !checked && !isHighlighted() ? WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE_VARIANT) : WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY);
                WhiteRoundedUi.drawCard(g, x, y, w, h, 0.0F, !checked && !isHighlighted() ? 0 : 1, cardFill, cardBorder);
            } else g.fill(x, y, x + w, y + h, style.color("card"));
            CardTextures textures = cardTextures.get(model.id());
            if (textures != null && textures.background != null && textures.background.getResourceLocation().isPresent())
                g.blit(GuiPipeline.TEXTURED, textures.background.getResourceLocation().get(), x, y, 0, 0, w, h, w, h);
            var thumbnail = thumbnails.get(model.id(), model.disabled());
            int labelHeight = labelHeight();
            int previewBottom = y + h - labelHeight - 1;
            boolean hasThumbnail = thumbnail != null && thumbnail.getResourceLocation().isPresent();
            if (assembly != null) {
                g.enableScissor(x + 1, y + 1, x + w - 1, y + h - labelHeight - 1);
                ModelPreviewRenderer.renderLivingEntityPreview(g, x + w / 2.0f, y + h / 2.0f + 20.0f, 30.0f,
                        Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true), preview,
                        RendererManager.getPlayerRenderer(), assembly.getModelData().getModelProperties().isDisablePreviewRotation(), true);
                g.disableScissor();
                captureX = x + 1;
                captureY = y + 1;
                captureWidth = w - 2;
                captureHeight = h - labelHeight - 1;
                if (checked && !thumbnails.hasCapture(model.id())) captureLastFrame();
            } else if (hasThumbnail) {
                g.blit(GuiPipeline.TEXTURED, thumbnail.getResourceLocation().get(), x + 1, y + 1, 0, 0, w - 2, h - labelHeight - 1, w - 2, h - labelHeight - 1);
            } else if (!model.disabled()) {
                if (!ClientModelManager.hasCatalogEntry(model.id()))
                    g.centeredText(font, text("unavailable"), x + w / 2, (y + previewBottom - font.lineHeight) / 2, style.color("muted"));
                else ModelButton.drawPending(g, font, model.id(), x, y, w, previewBottom - y, style.motionEnabled());
            }
            if (textures != null && textures.foreground != null && textures.foreground.getResourceLocation().isPresent()) {
                g.nextStratum();
                g.blit(GuiPipeline.TEXTURED, textures.foreground.getResourceLocation().get(), x, y, 0, 0, w, h, w, h);
            }
            if (model.disabled() && amount > .001f && w > 2 && previewBottom > y + 1) {
                int scrim = rounded ? Math.round(140 * amount) << 24 | WhiteRoundedUi.color(0x00F1F3F4) : Math.round(97 * amount) << 24 | 0x111113;
                g.fill(x + 1, y + 1, x + w - 1, previewBottom, scrim);
                drawDisabledWatermarks(g, x + 1, y + 1, x + w - 1, previewBottom, amount, now);
            }
            Component name = GeneralConfig.SHOW_MODEL_ID_FIRST.get() ? displayId : displayName;
            Font cardFont = Minecraft.getInstance().font;
            ModelButton.drawDisplayName(g, cardFont, name, x, y, w, h,
                    style.color(model.disabled() ? "disabled" : "text"));
            if (amount > .001f && isHighlighted() && model.disabled()) {
                var hint = font.split(text("restore"), Math.max(1, w - 4));
                for (int i = 0; i < Math.min(2, hint.size()); i++) {
                    int lineY = y + h - 30 - (Math.min(2, hint.size()) - 1 - i) * 9;
                    g.text(font, hint.get(i), x + (w - font.width(hint.get(i))) / 2, lineY, rounded ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : style.color("text"), !rounded);
                }
            }
            if (!model.disabled() && model.protectedModel()) {
                g.text(font, font.plainSubstrByWidth(text("required").getString(), Math.max(1, w - 6)), x + 3, y + 4, style.color("muted"), false);
            } else if (!model.disabled()) {
                int size = frame.size(9), bx = x + w - size - 3, by = y + 3;
                if (rounded) {
                    WhiteRoundedUi.drawCheckboxMark(g, bx, by, Math.max(9, size), checked, isHighlighted(), active, 1.0F);
                } else {
                    g.fill(bx, by, bx + size, by + size, style.color(checked ? "selected" : "card"));
                    outline(g, bx, by, size, size, style.color("muted"));
                    if (checked) UiIcon.CHECK.draw(g, bx, by, size, style.color("text"));
                }
            }
            if (checked || isHighlighted()) {
                if (rounded) RoundedRect.outline(g, x, y, w, h, 0.0F, 1.5F, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY));
                else outline(g, x, y, w, h, style.color("focus"));
            }
        }
    }
    private void cacheCardTextures(String modelId, ModelAssembly assembly) {
        ModelDisplayAssets registry = assembly.getTextureRegistry();
        IResourceLocatable background = registry.getGuiBackground() == null ? null
                : UploadManager.getOrCreateLocatableWithSize(registry.getGuiBackground(), false, 200);
        IResourceLocatable foreground = registry.getGuiForeground() == null ? null
                : UploadManager.getOrCreateLocatableWithSize(registry.getGuiForeground(), false, 200);
        if (background != null || foreground != null) cardTextures.put(modelId, new CardTextures(background, foreground));
        else cardTextures.remove(modelId);
    }
    private record CardTextures(IResourceLocatable background, IResourceLocatable foreground) {}
    private void drawDisabledWatermarks(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom,
                                        float amount, long now) {
        var status = text("disabled").getVisualOrderText();
        var brand = WATERMARK_BRAND.getVisualOrderText();
        int statusDrawWidth = font.width(status);
        int brandDrawWidth = font.width(brand);
        int statusWidth = Math.round(statusDrawWidth * WATERMARK_TEXT_SCALE);
        int brandWidth = Math.round(brandDrawWidth * WATERMARK_TEXT_SCALE);
        int maxTextWidth = Math.max(statusWidth, brandWidth);
        int columnStep = maxTextWidth + 9;
        float phase = style.motionEnabled() ? (now % WATERMARK_PERIOD_MS) * (2f * columnStep / WATERMARK_PERIOD_MS) : 0;
        float extent = (right - left + bottom - top) * (float) (Math.sqrt(2) / 4);
        int rowCount = (int) Math.ceil((extent + font.lineHeight / 2f) / WATERMARK_ROW_STEP);
        float columnLimit = extent + maxTextWidth / 2f;
        int statusAlpha = Math.round(140 * amount);
        int brandAlpha = Math.round(84 * amount);

        graphics.enableScissor(left, top, right, bottom);
        graphics.pose().pushMatrix();
        try {
            graphics.pose().translate((left + right) / 2f, (top + bottom) / 2f);
            graphics.pose().rotate((float) (-Math.PI / 4));
            graphics.pose().translate(phase, 0);
            for (int row = -rowCount; row <= rowCount; row++) {
                int stagger = (row & 1) * (columnStep / 2);
                int firstColumn = (int) Math.ceil((-columnLimit - phase - stagger) / columnStep);
                int lastColumn = (int) Math.floor((columnLimit - phase - stagger) / columnStep);
                int textCenterY = row * WATERMARK_ROW_STEP;
                for (int column = firstColumn; column <= lastColumn; column++) {
                    boolean isStatus = ((row + column) & 1) == 0;
                    int alpha = isStatus ? statusAlpha : brandAlpha;
                    if (alpha < 4) continue;
                    int textWidth = isStatus ? statusWidth : brandWidth;
                    int textCenterX = column * columnStep + stagger;
                    // Rounded themes remap these RGB keys to their own watermark colors.
                    int rgb = WhiteRoundedUi.active()
                            ? (isStatus ? WhiteRoundedUi.color(0x00D93025) : WhiteRoundedUi.color(0x005F6368))
                            : (isStatus ? 0xF3ECE1 : 0xE7DED0);
                    int color = alpha << 24 | rgb;
                    graphics.pose().pushMatrix();
                    try {
                        graphics.pose().translate(textCenterX - textWidth / 2f, textCenterY - font.lineHeight * WATERMARK_TEXT_SCALE / 2f);
                        graphics.pose().scale(WATERMARK_TEXT_SCALE, WATERMARK_TEXT_SCALE);
                        graphics.text(font, isStatus ? status : brand, 0, 0, color, false);
                    } finally {
                        graphics.pose().popMatrix();
                    }
                }
            }
        } finally {
            graphics.pose().popMatrix();
            graphics.disableScissor();
        }
    }
    private static void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color); g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color); g.fill(x + w - 1, y, x + w, y + h, color);
    }
    private static int blend(int from, int to, float amount) {
        int color = 0;
        for (int shift = 0; shift < 32; shift += 8) color |= Math.round((from >>> shift & 255) * (1 - amount) + (to >>> shift & 255) * amount) << shift;
        return color;
    }
}
