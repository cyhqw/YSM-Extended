package com.elfmcys.yesstevemodel.gui;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.entity.PlayerPreviewEntity;
import com.elfmcys.yesstevemodel.client.gui.PlayerModelScreen;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.client.renderer.RendererManager;
import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.Animation;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.util.StringPool;
import com.elfmcys.yesstevemodel.gui.components.AnimationRow;
import com.elfmcys.yesstevemodel.gui.components.TextureGrid;
import com.elfmcys.yesstevemodel.gui.components.buttons.FooterButton;
import com.elfmcys.yesstevemodel.gui.components.groups.CategoryGroup;
import com.elfmcys.yesstevemodel.gui.components.groups.TextureGroup;
import com.elfmcys.yesstevemodel.util.data.OrderedStringMap;
import com.mojang.blaze3d.platform.InputConstants;
import it.unimi.dsi.fastutil.objects.Object2ReferenceMap;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public class ModernPlayerTextureScreen extends OptionScreen {
    private static final int SEARCH_HEIGHT = 18;
    private static final List<String> CATEGORY_ORDER = List.of("_textures", "main", "extra", "arm", "fp_arm", "tac", "carryon", "parcool", "swem", "slashblade", "tlm", "immersive_melodies", "irons_spell_books", "arrow");

    public final ModelAssembly renderContext;
    public final String modelId;
    public final OrderedStringMap<String, ? extends OuterFileTexture> textureMap;
    private final PlayerPreviewEntity modelHolder;
    private TextureGrid textureGrid;
    private String previewTexture;
    private EditBox searchBox;
    private String currentAnimation = StringPool.EMPTY;

    private int previewLeft, previewTop, previewRight, previewBottom;

    private float yaw = 165.0f;
    private float pitch = -5.0f;
    private float zoom = 80.0f;
    private float offsetX = 0.0f;
    private float offsetY = 0.0f;
    private boolean showGround = true;
    private FooterButton groundButton;

    private boolean draggingPreview;
    private int draggingButton = -1;

    public ModernPlayerTextureScreen(PlayerModelScreen parent, String modelId, ModelAssembly modelAssembly) {
        super(Component.translatable("gui.yes_steve_model.texture_screen.title"), parent);
        this.renderContext = modelAssembly;
        this.modelId = modelId;
        this.textureMap = modelAssembly.getAnimationBundle().getTextures();
        this.modelHolder = new PlayerPreviewEntity();
    }

    @Override
    protected UiIcon titleIcon() {
        return UiIcon.PALETTE;
    }

    @Override
    protected void layoutAreas(boolean tabs) {
        super.layoutAreas(tabs);
        previewTop = rowAreaTop;
    }

    @Override
    protected int defaultBodyBottom() {
        return panelBottom;
    }

    @Override
    protected boolean shouldUseCompactTabs(int frameWidth) {
        return frameWidth < 640;
    }

    @Override
    protected int computeRowAreaRight() {
        return panelRight - previewWidth() - panelGap();
    }

    private int previewWidth() {
        return (panelRight - rowAreaLeft) * (theme.isRounded() ? 54 : 46) / 100;
    }

    public boolean isTextureRowVisible(int y, int height) {
        return y < rowAreaBottom && y + height > rowAreaTop;
    }

    public int textureViewportTop() { return rowAreaTop; }
    public int textureViewportBottom() { return rowAreaBottom; }

    @Override
    protected void registerGroups() {
        if (!textureMap.isEmpty()) {
            TextureGroup tg = new TextureGroup();
            textureGrid = new TextureGrid(this);
            tg.add(textureGrid);
            groups.add(tg);
        }
        Object2ReferenceMap<String, Animation> mainAnims = renderContext.getAnimationBundle().getMainAnimations();
        Map<String, List<String>> buckets = new LinkedHashMap<>();
        for (Map.Entry<String, Animation> e : mainAnims.entrySet()) {
            String name = e.getKey();
            if (name.startsWith("——")) continue;
            String key = e.getValue().sourceKey;
            if (key == null) key = "misc";
            buckets.computeIfAbsent(key, k -> new ArrayList<>()).add(name);
        }
        List<String> sortedCats = new ArrayList<>(buckets.keySet());
        sortedCats.sort((a, b) -> {
            int ia = CATEGORY_ORDER.indexOf(a);
            int ib = CATEGORY_ORDER.indexOf(b);
            if (ia < 0) ia = Integer.MAX_VALUE;
            if (ib < 0) ib = Integer.MAX_VALUE;
            if (ia != ib) return Integer.compare(ia, ib);
            return a.compareTo(b);
        });
        for (String cat : sortedCats) {
            CategoryGroup g = new CategoryGroup(cat);
            buckets.get(cat).sort(String.CASE_INSENSITIVE_ORDER);
            for (String name : buckets.get(cat)) {
                g.add(new AnimationRow(0, 0, 0, 18, name, this));
            }
            groups.add(g);
        }
        if (groups.size() > 1 && groups.getFirst() instanceof TextureGroup) groups.addLast(groups.removeFirst());
    }

    @Override
    protected void init() {
        super.init();
        if (textureGrid != null) textureGrid.refreshLabels();
        hideFooterButtons();

        previewLeft = panelRight - previewWidth();
        previewRight = panelRight;
        previewBottom = rowAreaBottom - 22;
        int span = previewRight - previewLeft;
        int floorLabel = Math.max(font.width(previewText("ground_on")), font.width(previewText("ground_off")));
        int floorWidth = Math.min(span / 2, Math.max((span - 8) / 3, floorLabel + 10));
        int toolWidth = (span - floorWidth - 8) / 2;
        tool(previewLeft, toolWidth, "stop", () -> selectAnimation("idle"));
        tool(previewLeft + toolWidth + 4, toolWidth, "reset", this::resetView);
        groundButton = tool(previewRight - floorWidth, floorWidth, showGround ? "ground_on" : "ground_off", () -> {
            showGround = !showGround;
            groundButton.setMessage(previewText(showGround ? "ground_on" : "ground_off"));
        });

        String oldQuery = searchBox != null ? searchBox.getValue() : "";
        searchBox = WhiteRoundedUi.createSearchBox(font, rowAreaLeft, previewTop, rowAreaRight - rowAreaLeft,
                SEARCH_HEIGHT, previewText("search"), true);
        searchBox.setMaxLength(64);
        searchBox.setValue(oldQuery);
        searchBox.setResponder(s -> applySearchFilter());
        addRenderableWidget(searchBox);
        searchBox.setVisible(activeGroup != null && !(activeGroup instanceof TextureGroup));
    }

    private static Component previewText(String key) { return Component.translatable("gui.yes_steve_model.preview." + key); }

    private FooterButton tool(int left, int width, String key, Runnable action) {
        return addRenderableWidget(new FooterButton(left, previewBottom + 4, width, 18, theme, previewText(key), action));
    }

    @Override
    protected void selectGroup(OptionGroup group) {
        boolean showSearch = !(group instanceof TextureGroup);
        if (showSearch && textureGrid != null) textureGrid.releasePreviews();
        rowAreaTop = showSearch ? previewTop + SEARCH_HEIGHT + 4 : previewTop;
        super.selectGroup(group);
        if (searchBox != null) {
            searchBox.setVisible(showSearch);
            if (!showSearch && getFocused() == searchBox) setFocused(null);
        }
        applySearchFilter();
    }

    private void applySearchFilter() {
        if (activeGroup == null) return;
        String s = searchBox != null ? searchBox.getValue().toLowerCase().trim() : "";
        for (OptionRow<?> r : activeRows) r.closeOverlay();
        activeRows.clear();
        for (OptionRow<?> template : activeGroup.getRows()) {
            if (!s.isEmpty() && template instanceof AnimationRow ar && !ar.matches(s)) continue;
            activeRows.add(template);
        }
        layoutActiveRows();
    }

    private void resetView() {
        offsetX = 0.0f;
        offsetY = 0.0f;
        zoom = 80.0f;
        yaw = 165.0f;
        pitch = -5.0f;
    }

    public void selectAnimation(String name) {
        this.currentAnimation = name;
        if (!modelHolder.getAnimationStateMachine().isCurrentAnimation(name)) {
            modelHolder.getAnimationStateMachine().setCurrentAnimation(name);
        }
    }

    public String currentAnimation() {
        return currentAnimation;
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) this.minecraft.gui.setScreen(parentScreen);
    }

    @Override
    public void removed() {
        if (textureGrid != null) textureGrid.releasePreviews();
        modelHolder.resetModel();
        previewTexture = null;
        super.removed();
    }

    @Override
    protected void renderExtras(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        if (searchBox.isVisible() && searchBox.getValue().isEmpty() && !searchBox.isFocused()) {
            WhiteRoundedUi.drawSearchHint(g, font, searchBox, previewText("search"), theme.muted());
        }
        if (activeRows.isEmpty()) {
            int available = rowAreaRight - rowAreaLeft;
            theme.drawPanelCard(g, rowAreaLeft, rowAreaTop, available, 24);
            String empty = WhiteRoundedUi.fitText(font, previewText("empty").getString(), available - 16);
            g.text(font, empty, rowAreaLeft + 8, rowAreaTop + 8, theme.muted(), !theme.isRounded());
        }
        theme.drawPreviewCard(g, previewLeft, previewTop, previewRight - previewLeft, previewBottom - previewTop);
        renderPreview(g, partialTick);
    }

    private void renderPreview(GuiGraphicsExtractor g, float partialTick) {
        if (this.minecraft == null || this.minecraft.player == null) return;
        if (!modelHolder.getAnimationStateMachine().isCurrentAnimation(currentAnimation)) {
            modelHolder.getAnimationStateMachine().setCurrentAnimation(currentAnimation);
        }
        g.enableScissor(previewLeft, previewTop, previewRight, previewBottom);
        PlayerCapability.get(this.minecraft.player).ifPresent(cap -> {
            String texture = cap.getSelectedTextureName();
            if (!texture.equals(previewTexture) || !modelId.equals(modelHolder.getModelId())) {
                modelHolder.initModelWithTexture(modelId, texture);
                previewTexture = texture;
            }
            float cx = (previewLeft + previewRight) / 2.0f + offsetX;
            int viewHeight = previewBottom - previewTop;
            float cy = previewTop + viewHeight * .53f + offsetY;
            float scale = Math.min(viewHeight * .37f, (previewRight - previewLeft) * .43f) * zoom / 80;
            ModelPreviewRenderer.renderEntityPreview(g, cx, cy, scale, pitch, yaw, this.minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true), modelHolder, RendererManager.getPlayerRenderer(), showGround);
        });
        g.disableScissor();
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
        double mouseX = event.x();
        double mouseY = event.y();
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
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (draggingPreview && button == draggingButton) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT) {
                yaw = (float) (yaw + dragX * 1.2);
                pitch = Math.clamp((float) (pitch - dragY * 0.8), -90.0f, 90.0f);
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
            zoom = Math.clamp((float) (zoom * (1.0 + delta * 0.1)), 18.0f, 360.0f);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalDelta, delta);
    }

    private boolean isInPreview(double mouseX, double mouseY) {
        return mouseX >= previewLeft && mouseX < previewRight && mouseY >= previewTop && mouseY < previewBottom;
    }
}
