package com.elfmcys.yesstevemodel.client.gui;

import net.minecraft.client.gui.screens.Screen;
import com.elfmcys.yesstevemodel.gui.UiIcon;
import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.ClientModelBlacklist;
import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.entity.PlayerPreviewEntity;
import com.elfmcys.yesstevemodel.client.gui.GallerySelection.Branch;
import com.elfmcys.yesstevemodel.client.gui.GallerySelection.TreeRow;
import com.elfmcys.yesstevemodel.client.gui.button.IconButton;
import com.elfmcys.yesstevemodel.client.gui.button.ModelButton;
import com.elfmcys.yesstevemodel.client.gui.layout.GalleryStyle;
import com.elfmcys.yesstevemodel.client.gui.layout.UiMotion;
import com.elfmcys.yesstevemodel.client.gui.metadata.ModelDisplayAssets;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.client.upload.IResourceLocatable;
import com.elfmcys.yesstevemodel.client.upload.UploadManager;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.network.chat.Component;
import net.minecraft.Util;
import net.minecraft.util.FormattedCharSequence;
import com.mojang.blaze3d.platform.InputConstants;
import org.lwjgl.glfw.GLFW;

import java.util.*;

/** A mode of PlayerModelScreen, sharing its lifetime and navigation, never a separate Screen. */
final class ModelDisableView implements AutoCloseable {
    private static final Component WATERMARK_BRAND = Component.literal("YSME");
    private static final int WATERMARK_ROW_STEP = 16;
    private static final long WATERMARK_PERIOD_MS = 24_000;
    private static final float WATERMARK_TEXT_SCALE = .88f;
    private final PlayerModelScreen owner;
    final GallerySelection selection = new GallerySelection();
    private final ModelDisableCatalog catalog = new ModelDisableCatalog();
    private String publishedLocale;
    private final GalleryThumbnails thumbnails = new GalleryThumbnails();
    private final List<AbstractWidget> widgets = new ArrayList<>();
    private final List<AbstractWidget> treeWidgets = new ArrayList<>();
    private final List<ModelCard> cards = new ArrayList<>();
    private IconButton selectAllButton, clearButton;
    private ActionButton disableButton, previousButton, nextButton;
    private FormattedCharSequence disabledText, brandText;
    private int disabledWidth, brandWidth;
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
            return selection.replace(models);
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
        widgets.clear(); treeWidgets.clear();
        font = Minecraft.getInstance().font;
        disabledText = text("disabled").getVisualOrderText();
        brandText = WATERMARK_BRAND.getVisualOrderText();
        disabledWidth = Math.round(font.width(disabledText) * WATERMARK_TEXT_SCALE);
        brandWidth = Math.round(font.width(brandText) * WATERMARK_TEXT_SCALE);
        this.frame = frame;
        var bounds = style.rect("search");
        boolean focused = search != null && search.isFocused();
        int cursor = search == null ? selection.search.length() : search.getCursorPosition();
        search = WhiteRoundedUi.createSearchBox(font, frame.x(bounds.x()), frame.y(bounds.y()), frame.size(bounds.width()), frame.size(bounds.height()), text("search"), true);
        search.setMaxLength(256); search.setValue(selection.search); search.setFocused(focused);
        search.moveCursorTo(Math.min(cursor, selection.search.length()), false);
        search.setResponder(value -> { selection.search = value; selection.page = 0; refreshPage(); });
        add(search);
        if (focused) owner.setFocused(search);
        var directory = style.rect("disableTree");
        int row = style.integer("treeRowHeight"), padding = style.integer("padding");
        int treeLeft = frame.x(directory.x() + padding), treeWidth = frame.size(directory.width() - padding * 2);
        var all = new ActionButton(treeLeft, frame.y(directory.y() + style.number("treeAllY")), treeWidth, frame.size(row),
                text("all", selection.size()), () -> navigate(Branch.ALL)) {
            @Override public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
                drawTreeRowBackground(graphics, this);
                int middle = getY() + getHeight() / 2;
                GalleryTreeArt.library(graphics, getX() + 3, middle - 4, style.color("treeSource"));
                graphics.drawString(font, treeLabel(getMessage(), getWidth() - 19), getX() + 16, middle - 4, style.color("text"), false);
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
        selectAllButton = iconButton("selectAll", UiIcon.SELECT_ALL, text("select_all"), this::selectVisible);
        clearButton = iconButton("clearSelection", UiIcon.CLEAR, text("clear"), () -> {
            selection.selected.clear();
            refreshPage();
        });
        iconButton("retry", UiIcon.REFRESH, text("retry"), () -> {
            status = null;
            failed = false;
            reload();
            rebuild();
        });
        iconButton("returnToModels", UiIcon.BACK, text("back"), owner::leaveModelDisableMode);
        AbstractWidget disabledOnly = WhiteRoundedUi.createCheckbox(font, cardGrid.x(), Math.max(2, layout.region("browser").top() - 18), cardGrid.width(),
                text("show_disabled_only"), selection.showDisabledOnly, false, checked -> {
                    selection.showDisabledOnly = checked;
                    selection.page = 0;
                    refreshPage();
                });
        disabledOnly.setX(cardGrid.right() - disabledOnly.getWidth());
        add(disabledOnly);
        pageSize = cardGrid.pageSize();
        disableButton = button("disableAction", text("disable_count", selection.selected.size()), this::disable);
        disableButton.danger = true;
        previousButton = button("previous", Component.translatable("gui.yes_steve_model.pre_page"), () -> changePage(-1));
        nextButton = button("next", Component.translatable("gui.yes_steve_model.next_page"), () -> changePage(1));
        refreshPage();
    }

    private void changePage(int delta) {
        int target = Math.clamp(selection.page + delta, 0, selection.pages(pageSize) - 1);
        if (target == selection.page) return;
        selection.page = target;
        refreshPage();
    }

    private void selectVisible() {
        selection.selectVisible();
        refreshSelection();
    }

    private void refreshSelection() {
        clearButton.active = disableButton.active = !selection.selected.isEmpty();
        Component label = text("disable_count", selection.selected.size());
        disableButton.setMessage(label);
        disableButton.setTooltip(Tooltip.create(label));
    }

    private void refreshPage() {
        GalleryStyle.Grid cardGrid = layout.grid();
        Map<String, ModelCard> previousCards = new HashMap<>();
        for (ModelCard card : cards) {
            if (widgets.remove(card)) owner.removeGalleryWidget(card);
            previousCards.put(card.model.id(), card);
        }
        cards.clear();
        var visible = selection.page(pageSize);
        Set<String> visibleIds = new HashSet<>();
        for (int i = 0; i < visible.size(); i++) {
            var model = visible.get(i); visibleIds.add(model.id());
            ModelCard card = previousCards.remove(model.id());
            if (card == null || !card.model.equals(model)) {
                UiMotion lock = card == null ? new UiMotion(model.disabled() ? 1 : 0) : card.lock;
                lock.to(model.disabled() ? 1 : 0, style.duration(model.disabled() ? "lock" : "unlock"), Util.getMillis());
                if (card != null) card.releasePreview();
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
        thumbnails.retain(visibleIds, selection.selected);
        refreshPreviewRequests();
        refreshSelection();
        selectAllButton.active = selection.filtered().stream().anyMatch(model -> !model.disabled() && !model.protectedModel());
        previousButton.active = selection.page > 0;
        nextButton.active = selection.page < selection.pages(pageSize) - 1;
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
    private IconButton iconButton(String region, UiIcon icon, Component label, Runnable action) {
        var rect = layout.region(region);
        var button = new IconButton(rect.left(), rect.top(), rect.width(), rect.height(), icon, ignored -> action.run()).setIconOnly();
        button.setMessage(label);
        button.setTooltip(Tooltip.create(label));
        add(button);
        return button;
    }

    private ActionButton button(String region, Component label, Runnable action) {
        var rect = layout.region(region);
        ActionButton result = new ActionButton(rect.left(), rect.top(), rect.width(), rect.height(), label, action);
        add(result);
        return result;
    }
    void renderControls(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        for (AbstractWidget widget : widgets) {
            if (!(widget instanceof ModelCard) && !treeWidgets.contains(widget)) widget.render(g, mouseX, mouseY, partialTick);
        }
        if (search.getValue().isEmpty() && !search.isFocused()) {
            WhiteRoundedUi.drawSearchHint(g, font, search, text("search"), style.color("muted"));
        }
        String pageStr = (selection.page + 1) + "/" + selection.pages(pageSize);
        var pageNumber = style.rect("pageNumber");
        int pageX = frame.x(pageNumber.x() + (pageNumber.width() - font.width(pageStr)) / 2.0F);
        int pageY = frame.y(pageNumber.y());
        if (WhiteRoundedUi.active()) {
            g.drawString(font, pageStr, pageX, pageY, WhiteRoundedUi.color(WhiteRoundedUi.INK_SECONDARY), false);
        } else {
            g.drawCenteredString(font, Component.literal(pageStr), frame.x(pageNumber.x() + pageNumber.width() / 2.0F), pageY, style.color("text"));
        }
        if (status != null) {
            var lines = font.split(status, frame.size(style.number("width")));
            int y = frame.y(style.number("height") + 5);
            for (int i = 0; i < Math.min(2, lines.size()); i++) g.drawString(font, lines.get(i), frame.x(), y + i * 10, style.color(failed ? "error" : "muted"), false);
        }
    }
    void renderTree(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, int edge) {
        var bounds = layout.region("disableTree");
        if (edge <= bounds.top()) return;
        var tree = style.rect("disableTree");
        int offset = bounds.bottom() - edge;
        graphics.enableScissor(bounds.left(), bounds.top(), bounds.right(), edge);
        try {
            graphics.drawString(font, text("directories"), frame.x(tree.x() + 7), frame.y(tree.y() + style.number("treeHeadingY")) - offset, style.color("text"), false);
            for (AbstractWidget widget : treeWidgets) {
                if (widget.getBottom() - offset > bounds.top()) {
                    ScreenRenderHelper.renderScrolledWidget(widget, graphics, mouseX, mouseY, partialTick, 0, offset);
                }
            }
        } finally {
            graphics.disableScissor();
        }
    }
    void renderCards(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, int clipBottom) {
        for (ModelCard card : cards) {
            if (card.getY() < clipBottom) card.render(graphics, mouseX, mouseY, partialTick);
            else card.releasePreview();
        }
        thumbnails.finishFrame();
        if (cards.isEmpty()) {
            var grid = style.rect("grid");
            graphics.drawCenteredString(font, text(selection.search.isEmpty() ? "empty" : "no_results"),
                    frame.x(grid.x() + grid.width() / 2.0F), frame.y(grid.y() + 24), style.color("muted"));
        }
    }
    boolean scroll(double x, double y, double delta) {
        if (treeMenu != null) return true;
        if (delta == 0) return false;
        if (style.rect("disableTree").contains(frame.localX(x), frame.localY(y))) {
            selection.treeScroll += delta > 0 ? -3 : 3;
            rebuild();
        } else if (layout.containsBrowser(x, y)) changePage(delta > 0 ? -1 : 1);
        else return false;
        return true;
    }
    boolean key(int keyCode, int scanCode, int modifiers) {
        if (treeMenu != null) {
            if (keyCode == InputConstants.KEY_ESCAPE) closeTreeMenu();
            else if (keyCode == InputConstants.KEY_UP || keyCode == InputConstants.KEY_DOWN || keyCode == InputConstants.KEY_TAB) treeMenu.cycleFocus(keyCode == InputConstants.KEY_UP || (keyCode == InputConstants.KEY_TAB && Screen.hasShiftDown()));
            else if (owner.getFocused() instanceof TreeMenuItem item) item.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        if ((keyCode == GLFW.GLFW_KEY_MENU || (keyCode == InputConstants.KEY_F10 && Screen.hasShiftDown()))
                && owner.getFocused() instanceof AbstractWidget row && treeWidgets.contains(row)) {
            openTreeMenu(row, row.getX(), row.getBottom());
            treeMenu.cycleFocus(false);
            return true;
        }
        if (keyCode == InputConstants.KEY_ESCAPE) { owner.leaveModelDisableMode(); return true; }
        if (Screen.hasControlDown() && keyCode == InputConstants.KEY_F) { owner.setFocused(search); search.setFocused(true); return true; }
        if (!search.isFocused() && Screen.hasControlDown() && keyCode == InputConstants.KEY_A) { selectVisible(); return true; }
        if (!search.isFocused() && (keyCode == InputConstants.KEY_PAGEUP || keyCode == InputConstants.KEY_PAGEDOWN)) {
            changePage(keyCode == InputConstants.KEY_PAGEUP ? -1 : 1); return true;
        }
        if (owner.getFocused() instanceof TreeButton tree && tree.entry.expandable() && (keyCode == InputConstants.KEY_LEFT || keyCode == InputConstants.KEY_RIGHT)) {
            tree.expand(keyCode == InputConstants.KEY_RIGHT); return true;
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
        int count;
        try {
            count = ClientModelBlacklist.disableModels(selected);
        } catch (RuntimeException error) {
            failure(error);
            return;
        }
        failed = false;
        status = text("saved", count);
        applyChanges(disabling, true);
    }
    private void restore(List<GallerySelection.Model> models) {
        List<String> ids = List.of();
        try {
            ids = catalog.enableLegacy(models);
            if (!ids.isEmpty()) ClientModelBlacklist.enableModels(ids);
        } catch (Exception error) {
            // Exact legacy rules can already be removed when saving the main config fails.
            var restored = ids.stream().filter(id -> !ClientModelBlacklist.isDisabled(id)).toList();
            if (!restored.isEmpty()) applyChanges(restored, false);
            failure(error);
            return;
        }
        failed = ids.size() != models.size();
        status = failed ? text("legacy_rule") : models.size() == 1 ? text("restored", models.getFirst().name()) : text("restored_count", ids.size());
        if (!ids.isEmpty()) applyChanges(ids, false);
    }
    private void applyChanges(Collection<String> ids, boolean disabled) {
        selection.setDisabled(ids, disabled);
        refreshing = true;
        try {
            if (disabled) ClientModelManager.onModelsDisabled(ids);
            else ClientModelManager.onModelsEnabled(ids);
        } catch (RuntimeException error) {
            failed = true;
            status = text("apply_failed");
            YesSteveModel.LOGGER.error("[YSM] Failed to apply the saved model selection", error);
        } finally {
            refreshing = false;
        }
        if (disabled) GalleryThumbnails.persistCaptured(ids);
        rebuild();
    }
    private void failure(Exception error) {
        failed = true; status = text("save_failed"); YesSteveModel.LOGGER.error("[YSM] Failed to save gallery selection", error);
    }
    static Component text(String key, Object... args) { return Component.translatable("gui.yes_steve_model.config.model_blacklist." + key, args); }
    @Override public void close() {
        ClientModelManager.setPreviewRequests(this, Set.of());
        cards.forEach(ModelCard::releasePreview);
        thumbnails.close();
    }

    private class ActionButton extends Button {
        boolean selected, danger;
        private final UiMotion hover = new UiMotion(0);
        ActionButton(int x, int y, int width, int height, Component label, Runnable action) {
            super(x, y, width, height, label, button -> action.run(), DEFAULT_NARRATION);
            setTooltip(Tooltip.create(label));
        }
        @Override public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            long now = Util.getMillis();
            hover.to(active && isHoveredOrFocused() ? 1 : 0, style.duration("hover"), now);
            float amount = (float) hover.value(now);
            boolean rounded = WhiteRoundedUi.active();
            int ink = style.color(active ? "text" : "disabled");
            if (danger && active) {
                if (rounded) {
                    int fill = WhiteRoundedUi.lerpColor(WhiteRoundedUi.DANGER, WhiteRoundedUi.DANGER_HOVER, amount);
                    RoundedRect.pill(g, getX(), getY(), getWidth(), getHeight(), fill);
                    ink = WhiteRoundedUi.ON_PRIMARY;
                } else {
                    int fill = WhiteRoundedUi.lerpColor(style.color("danger"), style.color("dangerFocus"), 0.25F * amount);
                    g.fill(getX(), getY(), getRight(), getBottom(), fill);
                }
            } else {
                WhiteRoundedUi.drawButtonHighlight(g, this, amount);
            }
            Component title = danger && getWidth() < 44 ? text("disable_short") : getMessage();
            String label = font.plainSubstrByWidth(title.getString(), Math.max(1, getWidth() - (rounded ? 6 : 4)));
            g.drawString(font, label, getX() + (getWidth() - font.width(label)) / 2, getY() + (getHeight() - 8) / 2, ink, !rounded);
        }
    }
    boolean hasTreeMenu() { return treeMenu != null; }

    boolean treeMenuClicked(double mouseX, double mouseY, int button) {
        boolean wasOpen = treeMenu != null;
        if (wasOpen) {
            for (TreeMenuItem item : treeMenu.items) {
                if (item.getRectangle().containsPoint((int) mouseX, (int) mouseY)) {
                    if (button == InputConstants.MOUSE_BUTTON_LEFT) item.mouseClicked(mouseX, mouseY, button);
                    return true;
                }
            }
            closeTreeMenu();
        }
        if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
            for (AbstractWidget row : treeWidgets) {
                if (row.isMouseOver(mouseX, mouseY)) {
                    openTreeMenu(row, (int) mouseX, (int) mouseY);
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

    void renderTreeMenu(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (treeMenu == null) return;
        graphics.flush();
        var first = treeMenu.items.getFirst();
        var last = treeMenu.items.getLast();
        if (WhiteRoundedUi.active()) {
            WhiteRoundedUi.drawCard(graphics, first.getX() - 2, first.getY() - 2, last.getRight() - first.getX() + 4, last.getBottom() - first.getY() + 4,
                    6.0F, 2, WhiteRoundedUi.SURFACE_CARD, WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE));
        } else graphics.fill(first.getX() - 1, first.getY() - 1, last.getRight() + 1, last.getBottom() + 1, style.color("muted"));
        for (TreeMenuItem item : treeMenu.items) item.render(graphics, mouseX, mouseY, partialTick);
    }

    private final class TreeMenu {
        final AbstractWidget row;
        final List<TreeMenuItem> items;

        TreeMenu(AbstractWidget row, int x, int y, GallerySelection.TreeActions actions) {
            this.row = row;
            Component enable = text("enable_all").copy().append(" (" + actions.toEnable().size() + ")");
            Component disable = text("disable_all").copy().append(" (" + actions.toDisable().size() + ")");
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
        @Override public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            if (WhiteRoundedUi.active()) {
                if (active && isHoveredOrFocused()) RoundedRect.fill(graphics, getX(), getY(), getWidth(), getHeight(), 4.0F, WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER));
                graphics.drawString(font, getMessage(), getX() + 8, getY() + (getHeight() - font.lineHeight) / 2,
                        active ? (isHoveredOrFocused() ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : WhiteRoundedUi.color(WhiteRoundedUi.INK)) : WhiteRoundedUi.color(WhiteRoundedUi.INK_DISABLED), false);
            } else {
                graphics.fill(getX(), getY(), getRight(), getBottom(), style.color(active && isHoveredOrFocused() ? "selected" : "browser"));
                graphics.drawString(font, getMessage(), getX() + 8, getY() + (getHeight() - font.lineHeight) / 2, style.color(active ? "text" : "muted"), false);
            }
        }
    }

    private void drawTreeRowBackground(GuiGraphics graphics, ActionButton row) {
        if (row.selected) {
            if (WhiteRoundedUi.active()) {
                RoundedRect.pill(graphics, row.getX(), row.getY() + 1, row.getWidth(), Math.max(1, row.getHeight() - 2),
                        WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY_CONTAINER));
            } else {
                graphics.fill(row.getX(), row.getY(), row.getRight(), row.getBottom(), style.color("selected"));
            }
        }
        if (row.isHoveredOrFocused() || (treeMenu != null && treeMenu.row == row)) {
            WhiteRoundedUi.drawButtonHighlight(graphics, row, 1.0F);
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
        @Override public void onClick(double mouseX, double mouseY) {
            int disclosure = disclosureX(entry.followingSiblings().size());
            if (entry.expandable() && mouseX >= disclosure - 4 && mouseX < disclosure + 4) expand(!entry.expanded());
            else navigate(entry.branch());
        }
        @Override public void onPress() { navigate(entry.branch()); }
        @Override public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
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
            graphics.drawString(font, treeLabel(label, countX - nameX - 3), nameX, middle - 4, style.color("text"), false);
            graphics.drawString(font, count, countX, middle - 4, style.color("muted"), false);
        }
    }
    private final class ModelCard extends ActionButton {
        private final GallerySelection.Model model;
        private final UiMotion lock;
        private ModelAssembly textureAssembly;
        private PlayerPreviewEntity preview;
        private IResourceLocatable background, foreground;
        private final Component displayName;
        private final Component displayId;
        ModelCard(int x, int y, int w, int h, GallerySelection.Model model, UiMotion lock) {
            super(x, y, w, h, Component.literal(model.name()).append(" ").append(text(model.disabled() ? "restore" : model.protectedModel() ? "required" : "select")), () -> {});
            this.model = model; this.lock = lock;
            displayName = Component.literal(model.name());
            displayId = Component.literal(ModelDisableCatalog.basename(model.id()));
            setTooltip(Tooltip.create(Component.literal(model.id()).append("\n").append(text(model.disabled() ? "restore" : model.protectedModel() ? "required" : "select"))));
        }
        @Override public void onPress() {
            if (model.disabled()) restore(List.of(model));
            else {
                boolean selected = selection.selected.contains(model.id());
                selection.toggle(model.id());
                if (selected) thumbnails.forget(model.id());
                status = null; failed = false; refreshSelection();
            }
        }
        private void captureLastFrame() {
            if (preview != null && preview.isModelReady()) thumbnails.requestCapture(model.id());
        }
        private void releasePreview() {
            thumbnails.releaseTarget(model.id());
            if (preview != null) preview.resetModel();
            preview = null;
            textureAssembly = null;
            background = null;
            foreground = null;
        }
        @Override public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int x = getX(), y = getY(), w = getWidth(), h = getHeight();
            long now = Util.getMillis();
            float amount = (float) lock.value(now);
            ModelAssembly assembly = model.disabled() ? null : ClientModelManager.getModelContext(model.id()).orElse(null);
            if (assembly != textureAssembly) {
                releasePreview();
                if (assembly != null) {
                    ModelDisplayAssets registry = assembly.getTextureRegistry();
                    if (registry.getGuiBackground() != null) background = UploadManager.getOrCreateLocatableWithSize(registry.getGuiBackground(), false, 200);
                    if (registry.getGuiForeground() != null) foreground = UploadManager.getOrCreateLocatableWithSize(registry.getGuiForeground(), false, 200);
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
                        : isHoveredOrFocused() ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_CONTAINER) : style.color("card");
                int cardBorder = !checked && !isHoveredOrFocused() ? WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE_VARIANT) : WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY);
                WhiteRoundedUi.drawCard(g, x, y, w, h, 0.0F, !checked && !isHoveredOrFocused() ? 0 : 1, cardFill, cardBorder);
            } else g.fill(x, y, x + w, y + h, style.color("card"));
            if (background != null && background.getResourceLocation().isPresent())
                ScreenRenderHelper.blit(g, background.getResourceLocation().get(), x, y, w, h);
            var thumbnail = thumbnails.get(model.id(), model.disabled());
            int px = x + 1, py = y + 1, pw = w - 2, ph = h - style.integer("cardLabelHeight") - 2;
            int previewBottom = py + ph;
            boolean hasThumbnail = thumbnail != null && thumbnail.getResourceLocation().isPresent();
            if (assembly != null) {
                boolean rendered = ModelPreviewRenderer.renderCardPreview(g, px, py, pw, ph,
                        Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true), preview,
                        assembly.getModelData().getModelProperties().isDisablePreviewRotation(), thumbnails);
                if (!rendered) ModelButton.drawLoading(g, px + pw / 2f, py + ph / 2f, 8f, style.motionEnabled());
                else if (checked) captureLastFrame();
            } else if (hasThumbnail && pw > 0 && ph > 0) {
                ScreenRenderHelper.blit(g, thumbnail.getResourceLocation().get(), px, py, pw, ph);
            } else if (!model.disabled()) {
                if (!ClientModelManager.hasCatalogEntry(model.id()))
                    g.drawCenteredString(font, text("unavailable"), x + w / 2, (y + previewBottom - font.lineHeight) / 2, style.color("muted"));
                else ModelButton.drawPending(g, font, model.id(), x, y, w, previewBottom - y, style.motionEnabled());
            }
            if (foreground != null && foreground.getResourceLocation().isPresent()) {
                g.flush();
                ScreenRenderHelper.blit(g, foreground.getResourceLocation().get(), x, y, w, h);
            }
            if (amount > .001f && pw > 0 && ph > 0) {
                int scrim = rounded ? Math.round(140 * amount) << 24 | WhiteRoundedUi.color(0x00F1F3F4) : Math.round(97 * amount) << 24 | 0x111113;
                g.fill(x + 1, y + 1, x + w - 1, previewBottom, scrim);
                drawDisabledWatermarks(g, x + 1, y + 1, x + w - 1, previewBottom, amount, now);
            }
            Component name = GeneralConfig.SHOW_MODEL_ID_FIRST.get() ? displayId : displayName;
            Font cardFont = Minecraft.getInstance().font;
            ModelButton.drawDisplayName(g, cardFont, name, x, y, w, h,
                    style.color(model.disabled() ? "disabled" : "text"));
            if (amount > .001f && isHoveredOrFocused() && model.disabled()) {
                var hint = font.split(text("restore"), Math.max(1, w - 4));
                for (int i = 0; i < Math.min(2, hint.size()); i++) {
                    int lineY = y + h - 30 - (Math.min(2, hint.size()) - 1 - i) * 9;
                    g.drawString(font, hint.get(i), x + (w - font.width(hint.get(i))) / 2, lineY, rounded ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : style.color("text"), !rounded);
                }
            }
            if (!model.disabled() && model.protectedModel()) {
                g.drawString(font, font.plainSubstrByWidth(text("required").getString(), Math.max(1, w - 6)), x + 3, y + 4, style.color("muted"), false);
            } else if (!model.disabled()) {
                int size = frame.size(9), bx = x + w - size - 3, by = y + 3;
                if (rounded) {
                    WhiteRoundedUi.drawCheckboxMark(g, bx, by, Math.max(9, size), checked, isHoveredOrFocused(), active, 1.0F);
                } else {
                    g.fill(bx, by, bx + size, by + size, style.color(checked ? "selected" : "card"));
                    outline(g, bx, by, size, size, style.color("muted"));
                    if (checked) UiIcon.CHECK.draw(g, bx, by, size, style.color("text"));
                }
            }
            if (checked || isHoveredOrFocused()) {
                if (rounded) RoundedRect.outline(g, x, y, w, h, 0.0F, 1.5F, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY));
                else outline(g, x, y, w, h, style.color("focus"));
            }
        }
    }
    private void drawDisabledWatermarks(GuiGraphics graphics, int left, int top, int right, int bottom,
                                        float amount, long now) {
        int maxTextWidth = Math.max(disabledWidth, brandWidth);
        int columnStep = maxTextWidth + 9;
        float phase = style.motionEnabled() ? (now % WATERMARK_PERIOD_MS) * (2f * columnStep / WATERMARK_PERIOD_MS) : 0;
        float extent = (right - left + bottom - top) * (float) (Math.sqrt(2) / 4);
        int rowCount = (int) Math.ceil((extent + font.lineHeight / 2f) / WATERMARK_ROW_STEP);
        float columnLimit = extent + maxTextWidth / 2f;
        int statusAlpha = Math.round(140 * amount);
        int brandAlpha = Math.round(84 * amount);
        boolean rounded = WhiteRoundedUi.active();
        int statusColor = statusAlpha << 24 | (rounded ? WhiteRoundedUi.color(0x00D93025) : 0xF3ECE1);
        int brandColor = brandAlpha << 24 | (rounded ? WhiteRoundedUi.color(0x005F6368) : 0xE7DED0);

        graphics.enableScissor(left, top, right, bottom);
        graphics.pose().pushPose();
        try {
            graphics.pose().translate((left + right) / 2f, (top + bottom) / 2f, 0);
            graphics.pose().mulPose(com.mojang.math.Axis.ZN.rotationDegrees(45));
            graphics.pose().translate(phase, 0, 0);
            graphics.pose().scale(WATERMARK_TEXT_SCALE, WATERMARK_TEXT_SCALE, 1);
            for (int row = -rowCount; row <= rowCount; row++) {
                int stagger = (row & 1) * (columnStep / 2);
                int firstColumn = (int) Math.ceil((-columnLimit - phase - stagger) / columnStep);
                int lastColumn = (int) Math.floor((columnLimit - phase - stagger) / columnStep);
                int textY = Math.round(row * WATERMARK_ROW_STEP / WATERMARK_TEXT_SCALE - font.lineHeight / 2f);
                for (int column = firstColumn; column <= lastColumn; column++) {
                    boolean isStatus = ((row + column) & 1) == 0;
                    int alpha = isStatus ? statusAlpha : brandAlpha;
                    if (alpha < 4) continue;
                    int textWidth = isStatus ? disabledWidth : brandWidth;
                    int textCenterX = column * columnStep + stagger;
                    int textX = Math.round((textCenterX - textWidth / 2f) / WATERMARK_TEXT_SCALE);
                    graphics.drawString(font, isStatus ? disabledText : brandText, textX, textY, isStatus ? statusColor : brandColor, false);
                }
            }
        } finally {
            graphics.pose().popPose();
            graphics.disableScissor();
        }
    }
    private static void outline(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x, y, x + w, y + 1, color); g.fill(x, y + h - 1, x + w, y + h, color);
        g.fill(x, y, x + 1, y + h, color); g.fill(x + w - 1, y, x + w, y + h, color);
    }
}
