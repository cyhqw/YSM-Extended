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
    private static final List<String> CATEGORY_ORDER = List.of("_textures", "main", "extra", "arm", "fp_arm", "tac", "carryon", "parcool", "swem", "slashblade", "tlm", "immersive_melodies", "irons_spell_books", "arrow");

    public final ModelAssembly renderContext;
    public final String modelId;
    public final OrderedStringMap<String, ? extends OuterFileTexture> textureMap;
    private final PlayerPreviewEntity modelHolder;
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

    @Override protected int defaultBodyBottom() { return panelBottom - 26; }

    @Override
    protected boolean shouldUseCompactTabs(int frameWidth) {
        return frameWidth < 640;
    }

    @Override
    protected int computeRowAreaRight() {
        return panelRight - previewWidth() - (theme.isRounded() ? 12 : 6);
    }

    private int previewWidth() {
        return (panelRight - rowAreaLeft) * (theme.isRounded() ? 54 : 46) / 100;
    }

    @Override
    protected void registerGroups() {
        if (!textureMap.isEmpty()) {
            TextureGroup tg = new TextureGroup();
            tg.add(new TextureGrid(this));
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
        removeWidget(applyBtn);
        removeWidget(undoBtn);
        removeWidget(cancelBtn);
        applyBtn.setVisible(false);
        undoBtn.setVisible(false);
        cancelBtn.setVisible(false);
        applyBtn.active = false;
        undoBtn.active = false;
        saveBtn.setMessage(Component.translatable("gui.yes_steve_model.config.done"));
        saveBtn.setX(panelRight - saveBtn.getWidth());
        if (theme.isRounded()) {
            saveBtn.setFlat(true);
            tabButtons.forEach(tab -> tab.setFlat(true));
        }

        previewLeft = panelRight - previewWidth();
        previewTop = rowAreaTop;
        previewRight = panelRight;
        previewBottom = rowAreaBottom - 20;
        int span = previewRight - previewLeft;
        int third = (span - 4) / 3;
        tool(previewLeft, third, "stop", () -> selectAnimation("idle"));
        tool(previewLeft + third + 2, third, "reset", this::resetView);
        groundButton = tool(previewLeft + 2 * third + 4, span - 2 * third - 4, showGround ? "ground_on" : "ground_off", () -> {
            showGround = !showGround;
            groundButton.setMessage(previewText(showGround ? "ground_on" : "ground_off"));
        });

        int searchW = theme.isRounded() ? Math.min(160, (panelRight - panelLeft) / 2)
                : Math.clamp(panelRight - panelLeft - 258, 80, 140);
        int searchX = panelRight - 2 - searchW;
        String oldQuery = searchBox != null ? searchBox.getValue() : "";
        searchBox = new WhiteRoundedUi.RoundedEditBox(this.font, searchX, panelTop, searchW, 18, previewText("search")) {
            @Override public boolean isBordered() { return false; }

            @Override public int textInsetLeft() { return theme.isRounded() ? 6 : 0; }
            @Override public int textInsetTop() { return theme.isRounded() ? Math.max(0, (getHeight() - 9) / 2) : 0; }
            @Override public int getInnerWidth() { return getWidth() - (theme.isRounded() ? 12 : 8); }

            @Override public void extractWidgetRenderState(GuiGraphicsExtractor graphics) {
                if (theme.isRounded()) {
                    int line = isFocused() ? theme.accent() : isHovered() ? theme.muted() : theme.edge();
                    graphics.fill(getX(), getBottom() - 2, getRight(), getBottom() - 1, line);
                } else {
                    graphics.fill(getX(), getY(), getRight(), getBottom(), theme.control());
                    graphics.outline(getX(), getY(), getWidth(), getHeight(), isFocused() ? theme.accent() : theme.edge());
                }
                super.extractWidgetRenderState(graphics);
            }
        };
        searchBox.setTextShadow(false);
        searchBox.setTextColor(theme.ink());
        searchBox.setHint(previewText("search").copy().withColor(theme.muted()));
        searchBox.setMaxLength(64);
        searchBox.setValue(oldQuery);
        searchBox.setResponder(s -> applySearchFilter());
        addRenderableWidget(searchBox);
        searchBox.setVisible(activeGroup != null && !(activeGroup instanceof TextureGroup));
    }

    private static Component previewText(String key) { return Component.translatable("gui.yes_steve_model.preview." + key); }

    private FooterButton tool(int left, int width, String key, Runnable action) {
        var button = new FooterButton(left, previewBottom + 3, width, 17, theme, previewText(key), action);
        button.setFlat(theme.isRounded());
        return addRenderableWidget(button);
    }

    @Override
    protected void selectGroup(OptionGroup group) {
        super.selectGroup(group);
        if (searchBox != null) {
            searchBox.setVisible(!(group instanceof TextureGroup));
            if (group instanceof TextureGroup && getFocused() == searchBox) setFocused(null);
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
    protected void renderExtras(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        if (theme.isRounded()) {
            int top = compactTabs ? tabAreaBottom + 1 : panelTop + 18;
            int bottom = panelBottom - 23;
            int divider = (rowAreaRight + previewLeft) / 2;
            if (compactTabs) {
                g.fill(panelLeft, top - 1, panelRight, top, theme.softEdge());
            } else {
                int left = (tabAreaRight + rowAreaLeft) / 2;
                g.fill(left, top, left + 1, bottom, theme.softEdge());
            }
            g.fill(divider, top, divider + 1, bottom, theme.softEdge());
            g.fill(divider + 1, previewBottom, previewRight, previewBottom + 1, theme.softEdge());
        } else {
            g.fill(previewLeft, previewTop, previewRight, previewBottom, theme.cell());
        }
        renderPreview(g, partialTick);
        if (activeRows.isEmpty()) g.text(font, previewText("empty"), rowAreaLeft + 4, rowAreaTop + 5, theme.muted(), false);
    }

    @Override
    protected void renderDescription(GuiGraphicsExtractor g, int descY) {
        Component label = hoveredRow instanceof AnimationRow row ? row.getMessage().copy().append(" · " + row.animKey) : previewText("gestures");
        var lines = font.split(label, saveBtn.getX() - panelLeft - 10);
        int lineY = saveBtn.getY() + (lines.size() == 1 ? 5 : 0);
        for (var line : lines) {
            g.text(font, line, panelLeft + 4, lineY, theme.muted(), false);
            lineY += font.lineHeight;
            if (lineY + font.lineHeight > panelBottom) break;
        }
    }

    private void renderPreview(GuiGraphicsExtractor g, float partialTick) {
        if (this.minecraft == null || this.minecraft.player == null) return;
        if (!modelHolder.getAnimationStateMachine().isCurrentAnimation(currentAnimation)) {
            modelHolder.getAnimationStateMachine().setCurrentAnimation(currentAnimation);
        }
        g.enableScissor(previewLeft, previewTop, previewRight, previewBottom);
        PlayerCapability.get(this.minecraft.player).ifPresent(cap -> {
            modelHolder.initModelWithTexture(modelId, cap.getCurrentTextureName());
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
