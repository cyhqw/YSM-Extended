package com.elfmcys.yesstevemodel.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import com.elfmcys.yesstevemodel.resource.models.ModelPackData;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.apache.commons.lang3.StringUtils;

import java.util.*;

public class SearchSuggestions {
    private final Font font;
    private final EditBox searchBox;
    private ModelSearchIndex index;

    private final List<Entry> entries = new ArrayList<>();
    private final Set<String> entryTexts = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    private String lastInput;
    private boolean dirty;
    private int selected;
    private int scrollOffset;
    private int cachedWidth;
    private boolean suppressed;
    private String pendingPackPath;

    private float openDisplay;
    private float selectionDisplay;
    private float scrollDisplay;
    private long lastFrameNanos;

    public SearchSuggestions(Font font, EditBox searchBox, Map<String, ModelPackData> packs, SearchSuggestions previous) {
        this(font, searchBox, new ModelSearchIndex(Minecraft.getInstance().getLanguageManager().getSelected(), Map.of(), packs), previous);
    }

    SearchSuggestions(Font font, EditBox searchBox, ModelSearchIndex index, SearchSuggestions previous) {
        this.font = font;
        this.searchBox = searchBox;
        this.index = index;
        if (previous != null) {
            this.entries.addAll(previous.entries);
            this.lastInput = previous.lastInput;
            this.dirty = previous.dirty || index != previous.index;
            this.selected = previous.selected;
            this.scrollOffset = previous.scrollOffset;
            this.suppressed = previous.suppressed;
            this.openDisplay = previous.openDisplay;
            this.selectionDisplay = previous.selectionDisplay;
            this.scrollDisplay = previous.scrollDisplay;
        }
    }

    public void refresh() {
        String input = searchBox.getValue();
        if (input.equals(lastInput)) {
            return;
        }
        lastInput = input;
        suppressed = false;
        dirty = true;
        resetPosition();
    }

    void updateCatalog(ModelSearchIndex index) {
        this.index = index;
        dirty = true;
    }

    void detachCatalog() {
        index = null;
    }

    public void suppress() {
        suppressed = true;
    }

    private void resetPosition() {
        selected = 0;
        scrollOffset = 0;
        scrollDisplay = 0.0f;
        selectionDisplay = 0.0f;
    }

    private void rebuild(String input) {
        String previous = entries.isEmpty() ? null : entries.get(selected).insertion;
        entries.clear();
        entryTexts.clear();
        cachedWidth = 0;

        String query = input.toLowerCase(Locale.ENGLISH);
        if (query.startsWith("@")) {
            collectAuthors(query.substring(1));
        } else if (query.startsWith("#")) {
            collectPacks(query.substring(1));
        } else {
            collectModels(query);
        }

        entries.sort(Comparator.<Entry>comparingInt(entry -> entry.matchIndex).thenComparing(entry -> entry.text, String.CASE_INSENSITIVE_ORDER));
        // Resizing and returning from a child screen replace the catalog, even for identical results.
        if (selected >= entries.size() || !entries.get(selected).insertion.equals(previous)) {
            resetPosition();
        } else {
            int maxScroll = Math.max(0, entries.size() - maxVisible());
            scrollOffset = Math.min(scrollOffset, maxScroll);
            scrollDisplay = Math.min(scrollDisplay, maxScroll);
        }
    }

    private void collectModels(String query) {
        for (var model : index.displayModels()) {
            String display = model.display().value();
            int match = model.display().indexOfLowerCase(query);
            if (match >= 0) {
                add(new Entry(display, display, "", match, query.length()));
            } else if (model.fileName().indexOfLowerCase(query) >= 0) {
                add(new Entry(display, display, "", 0, 0));
            }
        }
    }

    private void collectAuthors(String query) {
        for (var author : index.authors()) {
            int match = author.name().indexOfLowerCase(query);
            if (match >= 0) {
                String name = author.name().value();
                add(new Entry("@" + name, name, author.count() + " model(s)", match, query.length()));
            }
        }
    }

    private void collectPacks(String query) {
        for (var pack : index.folders().values()) {
            int match = pack.display().indexOfLowerCase(query);
            if (match >= 0) {
                String name = pack.display().value();
                add(new Entry("#" + name, name, "", match, query.length(), pack.path()));
            }
        }
    }

    private void add(Entry entry) {
        if (entryTexts.add(entry.text)) entries.add(entry);
    }

    private static int maxVisible() {
        if (GeneralConfig.SEARCH_SUGGESTION_COUNT == null) {
            return 8;
        }
        return (int) Math.round(GeneralConfig.SEARCH_SUGGESTION_COUNT.get());
    }

    public boolean isVisible() {
        if (index == null || suppressed || !searchBox.isFocused()) return false;
        if (dirty) {
            dirty = false;
            rebuild(searchBox.getValue());
        }
        return !entries.isEmpty();
    }

    public boolean isOccluding(double mouseX, double mouseY) {
        if (!isVisible()) {
            return false;
        }
        int left = getLeft();
        int top = getTop();
        int height = Math.min(entries.size(), maxVisible()) * 12;
        return mouseX >= left && mouseX <= left + getWidth() && mouseY >= top && mouseY <= top + height;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!isVisible()) {
            return false;
        }
        if (keyCode == InputConstants.KEY_DOWN) {
            move(1);
            return true;
        }
        if (keyCode == InputConstants.KEY_UP) {
            move(-1);
            return true;
        }
        if (keyCode == InputConstants.KEY_TAB || (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER)) {
            pendingPackPath = applySelected();
            return true;
        }
        if (keyCode == InputConstants.KEY_ESCAPE) {
            suppress();
            return true;
        }
        return false;
    }

    private void move(int delta) {
        selected = Math.floorMod(selected + delta, entries.size());
        if (selected < scrollOffset) {
            scrollOffset = selected;
        } else if (selected >= scrollOffset + maxVisible()) {
            scrollOffset = selected - maxVisible() + 1;
        }
    }

    public boolean mouseClicked(double mouseX, double mouseY) {
        if (!isVisible()) {
            return false;
        }
        int index = indexAt(mouseX, mouseY);
        if (index < 0) {
            return false;
        }
        selected = index;
        pendingPackPath = applySelected();
        return true;
    }

    public String consumePendingPackPath() {
        String path = pendingPackPath;
        pendingPackPath = null;
        return path;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalDelta, double delta) {
        if (!isVisible() || indexAt(mouseX, mouseY) < 0) {
            return false;
        }
        int max = Math.max(0, entries.size() - maxVisible());
        scrollOffset = Mth.clamp(scrollOffset - (int) Math.signum(delta), 0, max);
        return true;
    }

    private int indexAt(double mouseX, double mouseY) {
        int visibleCount = Math.min(entries.size(), maxVisible());
        int left = getLeft();
        int top = getTop();
        if (mouseX < left || mouseX > left + getWidth() || mouseY < top || mouseY > top + visibleCount * 12) {
            return -1;
        }
        int row = (int) ((mouseY - top) / 12);
        int index = scrollOffset + row;
        return index >= 0 && index < entries.size() ? index : -1;
    }

    private String applySelected() {
        if (entries.isEmpty()) {
            return null;
        }
        Entry entry = entries.get(selected);
        if (entry.packPath != null) {
            searchBox.setValue("");
            searchBox.setFocused(false);
        } else {
            searchBox.setValue(entry.insertion);
            searchBox.moveCursorToEnd(false);
        }
        suppress();
        lastInput = searchBox.getValue();
        return entry.packPath;
    }

    private int getLeft() {
        return searchBox.getX() - 1;
    }

    private int getTop() {
        return searchBox.getY() + searchBox.getHeight() + 1;
    }

    private int getWidth() {
        if (cachedWidth == 0) {
            cachedWidth = searchBox.getWidth() + 2;
            for (Entry entry : entries) {
                int hintWidth = entry.hint.isEmpty() ? 0 : font.width(entry.hint) + 8;
                cachedWidth = Math.max(cachedWidth, font.width(entry.text) + hintWidth + 14);
                if (cachedWidth >= 220) break;
            }
            cachedWidth = Math.min(cachedWidth, 220);
        }
        return cachedWidth;
    }

    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        float dt = tickDelta();
        float target = isVisible() ? 1.0f : 0.0f;
        openDisplay += (target - openDisplay) * (1.0f - (float) Math.exp(-dt * 22.0f));
        if (openDisplay < 0.01f) {
            if (target == 0.0f) {
                return;
            }
            openDisplay = 0.01f;
        }
        if (entries.isEmpty()) {
            return;
        }

        selectionDisplay += (selected - selectionDisplay) * (1.0f - (float) Math.exp(-dt * 25.0f));
        scrollDisplay += (scrollOffset - scrollDisplay) * (1.0f - (float) Math.exp(-dt * 20.0f));

        int visibleCount = Math.min(entries.size(), maxVisible());
        int left = getLeft();
        int top = getTop();
        int width = getWidth();
        int fullHeight = visibleCount * 12;
        int height = Math.max(1, Math.round(fullHeight * openDisplay));
        boolean rounded = WhiteRoundedUi.active();

        guiGraphics.flush();
        if (rounded) {
            WhiteRoundedUi.drawCard(guiGraphics, left, top, width, height, 6.0f, 2, -1, WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE));
        } else {
            guiGraphics.fill(left, top, left + width, top + height, 0xE6100010);
        }

        guiGraphics.enableScissor(left, top, left + width, top + height);
        float selectionY = top + (selectionDisplay - scrollDisplay) * 12;
        if (selectionY + 12 > top && selectionY < top + height) {
            if (rounded) {
                RoundedRect.fill(guiGraphics, left + 2, Math.round(selectionY) + 1, width - 4, 10.0f, 4.0f, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY_CONTAINER));
            } else {
                guiGraphics.fill(left, Math.round(selectionY), left + width, Math.round(selectionY) + 12, 0xFF3C3C50);
            }
        }

        int textX = left + (rounded ? 6 : 4);
        int firstRow = Math.max(0, (int) Math.floor(scrollDisplay));
        int endRow = Math.min(entries.size(), (int) Math.ceil(scrollDisplay + height / 12.0));
        for (int i = firstRow; i < endRow; i++) {
            float rowY = top + (i - scrollDisplay) * 12;
            Entry entry = entries.get(i);
            int textY = Math.round(rowY) + 2;
            boolean isSelected = i == selected;
            int hintWidth = StringUtils.isNotBlank(entry.hint) ? font.width(entry.hint) + 8 : 0;
            renderHighlighted(guiGraphics, entry, textX, textY, isSelected, width - (rounded ? 10 : 8) - hintWidth);
            if (hintWidth > 0) {
                guiGraphics.drawString(font, Component.literal(entry.hint).withStyle(ChatFormatting.ITALIC), left + width - hintWidth + 4, textY,
                        rounded ? WhiteRoundedUi.color(WhiteRoundedUi.INK_SECONDARY) : 0xFF5F5F6F, false);
            }
        }
        guiGraphics.disableScissor();

        if (entries.size() > maxVisible()) {
            int barHeight = Math.max(8, height * visibleCount / entries.size());
            int maxScroll = Math.max(1, entries.size() - visibleCount);
            int barY = top + Math.round((height - barHeight) * (scrollDisplay / maxScroll));
            if (rounded) {
                RoundedRect.pill(guiGraphics, left + width - 3, barY, 2.0f, barHeight, WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE_STRONG));
            } else {
                guiGraphics.fill(left + width - 2, barY, left + width - 1, barY + barHeight, 0xFF7F7F9F);
            }
        }
    }

    private void renderHighlighted(GuiGraphics guiGraphics, Entry entry, int x, int y, boolean isSelected, int maxWidth) {
        boolean rounded = WhiteRoundedUi.active();
        int baseColor = rounded ? (isSelected ? WhiteRoundedUi.color(WhiteRoundedUi.ON_PRIMARY_CONTAINER) : WhiteRoundedUi.color(WhiteRoundedUi.INK)) : (isSelected ? 0xFFFFFF55 : -1);
        int matchColor = rounded ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : 0xFF55FF55;
        String text = entry.text;
        if (font.width(text) > maxWidth) {
            text = font.plainSubstrByWidth(text, maxWidth - font.width("...")) + "...";
        }
        if (entry.matchLength <= 0 || entry.matchIndex < 0 || entry.matchIndex + entry.matchLength > text.length()) {
            guiGraphics.drawString(font, text, x, y, baseColor, false);
            return;
        }
        String before = text.substring(0, entry.matchIndex);
        String match = text.substring(entry.matchIndex, entry.matchIndex + entry.matchLength);
        String after = text.substring(entry.matchIndex + entry.matchLength);
        int cursor = x;
        guiGraphics.drawString(font, before, cursor, y, baseColor, false);
        cursor += font.width(before);
        guiGraphics.drawString(font, match, cursor, y, matchColor, false);
        cursor += font.width(match);
        guiGraphics.drawString(font, after, cursor, y, baseColor, false);
    }

    private float tickDelta() {
        long now = System.nanoTime();
        if (lastFrameNanos == 0L) {
            lastFrameNanos = now;
            return 0.0f;
        }
        float dt = (now - lastFrameNanos) / 1.0E9f;
        lastFrameNanos = now;
        return Math.min(dt, 0.1f);
    }

    private static final class Entry {
        private final String insertion;
        private final String text;
        private final String hint;
        private final int matchIndex;
        private final int matchLength;
        private final String packPath;

        private Entry(String insertion, String text, String hint, int matchIndex, int matchLength) {
            this(insertion, text, hint, matchIndex, matchLength, null);
        }

        private Entry(String insertion, String text, String hint, int matchIndex, int matchLength, String packPath) {
            this.insertion = insertion;
            this.text = text;
            this.hint = hint == null ? "" : hint;
            this.matchIndex = matchIndex;
            this.matchLength = matchLength;
            this.packPath = packPath;
        }
    }
}
