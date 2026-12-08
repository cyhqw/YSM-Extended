package com.elfmcys.yesstevemodel.client.gui;

import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.entity.PlayerPreviewEntity;
import com.elfmcys.yesstevemodel.client.gui.button.ModelButton;
import com.elfmcys.yesstevemodel.client.gui.button.PackIconButton;
import com.elfmcys.yesstevemodel.client.gui.layout.GalleryStyle;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** Owns the widgets and preview requests for the currently visible page. */
final class ModelSelectionCards {
    private final PlayerModelScreen owner;
    private final Consumer<String> openPack;
    private final Deque<PlayerPreviewEntity> availablePreviews = new ArrayDeque<>();
    private Map<String, Card> visible = new LinkedHashMap<>();

    private record Card(ModelListQuery.Entry entry, ModelAssembly runtime, AbstractWidget widget) {}

    ModelSelectionCards(PlayerModelScreen owner, Consumer<String> openPack) {
        this.owner = owner;
        this.openPack = openPack;
    }

    void show(GalleryStyle.Grid grid, List<ModelListQuery.Entry> entries, boolean registerAll) {
        Set<String> visibleIds = new HashSet<>();
        for (var entry : entries) visibleIds.add(entry.id());
        visible.forEach((id, card) -> {
            if (!visibleIds.contains(id)) release(card);
        });
        Set<String> requestedPreviews = new HashSet<>();
        Map<String, ModelAssembly> runtime = ClientModelManager.getModelAssemblyMap();
        Map<String, Card> next = new LinkedHashMap<>();
        for (int slot = 0; slot < entries.size(); slot++) {
            var entry = entries.get(slot);
            ModelAssembly assembly = null;
            if (entry instanceof ModelListQuery.ModelEntry) {
                requestedPreviews.add(entry.id());
                assembly = runtime.get(entry.id());
            }
            next.put(entry.id(), updateCard(grid, slot, entry, assembly, visible.get(entry.id()), registerAll));
        }
        visible = next;
        ClientModelManager.setPreviewRequests(this, requestedPreviews);
    }

    void refreshPreviews(GalleryStyle.Grid grid, boolean refreshMetadata) {
        Map<String, ModelAssembly> runtime = ClientModelManager.getModelAssemblyMap();
        int slot = 0;
        for (var item : visible.entrySet()) {
            Card previous = item.getValue();
            if (previous.entry() instanceof ModelListQuery.ModelEntry model) {
                ModelAssembly metadata = refreshMetadata ? ClientModelManager.getCatalogListModel(model.id()) : model.model();
                var entry = metadata == null || metadata == model.model() ? model
                        : new ModelListQuery.ModelEntry(model.id(), metadata, model.authLocked());
                item.setValue(updateCard(grid, slot, entry, runtime.get(model.id()), previous, false));
            }
            slot++;
        }
    }

    private Card updateCard(GalleryStyle.Grid grid, int slot, ModelListQuery.Entry entry,
                            ModelAssembly runtime, Card previous, boolean registerAll) {
        boolean reuse = canReuse(previous, entry, runtime);
        AbstractWidget widget = reuse ? previous.widget() : createWidget(grid, slot, entry, runtime, previous);
        widget.setX(grid.cardX(slot));
        widget.setY(grid.cardY(slot));
        widget.setWidth(grid.cardWidth());
        widget.setHeight(grid.cardHeight());
        widget.setTabOrderGroup(slot + 1);
        if (!reuse || registerAll) {
            boolean focused = previous != null && owner.getFocused() == previous.widget();
            if (!reuse && previous != null) owner.removeGalleryWidget(previous.widget());
            owner.addGalleryWidget(widget);
            if (focused) owner.setFocused(widget);
        }
        return new Card(entry, runtime, widget);
    }

    private static boolean canReuse(Card previous, ModelListQuery.Entry entry, ModelAssembly runtime) {
        if (previous == null || previous.runtime() != runtime) return false;
        if (previous.entry().equals(entry)) return true;
        return runtime != null && previous.entry() instanceof ModelListQuery.ModelEntry oldModel
                && entry instanceof ModelListQuery.ModelEntry model && oldModel.authLocked() == model.authLocked();
    }

    private AbstractWidget createWidget(GalleryStyle.Grid grid, int slot, ModelListQuery.Entry entry,
                                        ModelAssembly runtime, Card previous) {
        int x = grid.cardX(slot), y = grid.cardY(slot);
        if (entry instanceof ModelListQuery.PackEntry pack) {
            return new PackIconButton(x, y, grid.cardWidth(), grid.cardHeight(), pack.pack(), ignored -> openPack.accept(pack.id()));
        }
        var model = (ModelListQuery.ModelEntry) entry;
        PlayerPreviewEntity preview;
        if (previous != null && previous.widget() instanceof ModelButton button) {
            preview = button.modelIdHolder;
            if (previous.runtime() != runtime) preview.resetModel();
        } else {
            preview = availablePreviews.pollFirst();
            if (preview == null) preview = PlayerPreviewEntity.forCard();
        }
        if (runtime != null && !model.id().equals(preview.getModelId())) {
            preview.initModelWithTexture(model.id(), runtime.getAnimationBundle().getDefaultTextureName());
            preview.getAnimationStateMachine().setCurrentAnimation(runtime.getModelData().getModelProperties().getPreviewAnimation());
        }
        return owner.createModelButton(x, y, model.authLocked(), preview, runtime == null ? model.model() : runtime, model.id());
    }

    void render(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick, int clipTop) {
        for (Card card : visible.values()) {
            if (card.widget().getBottom() > clipTop) card.widget().extractRenderState(graphics, mouseX, mouseY, partialTick);
        }
    }

    void renderTooltips(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        for (Card card : visible.values()) {
            if (card.widget() instanceof ModelButton model) model.renderTooltip(graphics, owner, mouseX, mouseY);
            else if (card.widget() instanceof PackIconButton pack) pack.renderDescription(graphics, owner, mouseX, mouseY);
        }
    }

    private void release(Card card) {
        AbstractWidget widget = card.widget();
        if (owner.getFocused() == widget) owner.setFocused(null);
        owner.removeGalleryWidget(widget);
        if (widget instanceof ModelButton button) {
            button.modelIdHolder.resetModel();
            availablePreviews.addLast(button.modelIdHolder);
        }
    }

    void release() {
        if (visible.isEmpty()) return;
        visible.values().forEach(this::release);
        visible.clear();
        ClientModelManager.setPreviewRequests(this, Set.of());
    }

    void close() {
        release();
        availablePreviews.clear();
    }
}
