package com.elfmcys.yesstevemodel.gui;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.entity.PlayerPreviewEntity;
import com.elfmcys.yesstevemodel.client.gui.ModelMetadataPresenter;
import com.elfmcys.yesstevemodel.client.gui.PlayerModelScreen;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.model.PlayerModelBundle;
import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.client.renderer.RendererManager;
import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.client.upload.IResourceLocatable;
import com.elfmcys.yesstevemodel.client.upload.UploadManager;
import com.elfmcys.yesstevemodel.gui.ModelInfoLayout.Action;
import com.elfmcys.yesstevemodel.gui.ModelInfoLayout.Credit;
import com.elfmcys.yesstevemodel.gui.ModelInfoLayout.Kind;
import com.elfmcys.yesstevemodel.gui.components.groups.InfoGroup;
import com.elfmcys.yesstevemodel.model.format.ServerModelInfo;
import com.elfmcys.yesstevemodel.resource.models.AuthorInfo;
import com.elfmcys.yesstevemodel.resource.models.MainModelInfo;
import com.elfmcys.yesstevemodel.resource.models.Metadata;
import com.elfmcys.yesstevemodel.resource.models.ModelProperties;
import com.elfmcys.yesstevemodel.util.data.OrderedStringMap;
import com.elfmcys.yesstevemodel.util.data.StringPair;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.Nullable;

import java.net.URI;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class ModernModelInfoScreen extends OptionScreen {
    private static final int SHOWCASE_MIN_PANEL_WIDTH = 448;
    private static final int SHOWCASE_GAP = 14;

    public final ModelAssembly renderContext;
    private final ServerModelInfo modelData;
    private final List<IResourceLocatable> avatarLocatables = new ArrayList<>();
    private final List<Spec> modelSpecs = new ArrayList<>();
    @Nullable
    private PlayerPreviewEntity previewEntity;

    private int showcaseLeft, showcaseTop, showcaseRight, showcaseBottom;
    private int stageLeft, stageTop, stageRight, stageBottom;
    private int specsTop;
    private boolean showSpecs;

    private float previewYaw;
    private float previewPitch;
    private float previewZoom = 1.0f;
    private boolean draggingPreview;

    private record Spec(Component label, String value) {}

    public ModernModelInfoScreen(PlayerModelScreen parent, ModelAssembly modelAssembly) {
        super(Component.translatable("gui.yes_steve_model.model_info.title"), parent);
        this.renderContext = modelAssembly;
        this.modelData = modelAssembly.getModelData();
        resolveAvatarTextures();
        collectModelSpecs();
        resetPreviewView();
    }

    private void resolveAvatarTextures() {
        avatarLocatables.clear();
        if (modelData.getExtraInfo() == null) return;
        List<AuthorInfo> authors = modelData.getExtraInfo().getAuthors();
        Map<String, OuterFileTexture> avatars = renderContext.getTextureRegistry().getAuthorAvatars();
        for (AuthorInfo author : authors) {
            OuterFileTexture avatar = avatars.get(author.getName());
            avatarLocatables.add(avatar != null ? UploadManager.getOrCreateLocatable(avatar, false) : null);
        }
    }

    private void collectModelSpecs() {
        modelSpecs.clear();
        NumberFormat fmt = NumberFormat.getIntegerInstance(Locale.ROOT);
        MainModelInfo info = modelData.getMainModelInfo();
        if (info != null) {
            modelSpecs.add(new Spec(Component.translatable("gui.yes_steve_model.model_info.stat.bones"), fmt.format(info.getBones())));
            modelSpecs.add(new Spec(Component.translatable("gui.yes_steve_model.model_info.stat.faces"), fmt.format(info.getFaces())));
        }
        int textureCount = renderContext.getTextureNames().size();
        if (textureCount > 0) {
            modelSpecs.add(new Spec(Component.translatable("gui.yes_steve_model.model_info.stat.textures"), fmt.format(textureCount)));
        }
        PlayerModelBundle bundle = renderContext.getAnimationBundle();
        if (bundle != null && bundle.getMainAnimations() != null) {
            int animCount = 0;
            for (String key : bundle.getMainAnimations().keySet()) {
                if (!key.startsWith("——")) animCount++;
            }
            if (animCount > 0) {
                modelSpecs.add(new Spec(Component.translatable("gui.yes_steve_model.model_info.stat.animations"), fmt.format(animCount)));
            }
        } else if (info != null) {
            modelSpecs.add(new Spec(Component.translatable("gui.yes_steve_model.model_info.stat.cubes"), fmt.format(info.getCubes())));
        }
        if (modelSpecs.size() > 4) {
            modelSpecs.subList(4, modelSpecs.size()).clear();
        }
    }

    private void resetPreviewView() {
        ModelProperties props = modelData.getModelProperties();
        boolean lockFront = props != null && props.isDisablePreviewRotation();
        previewYaw = lockFront ? 180.0f : 162.0f;
        previewPitch = lockFront ? 0.0f : -4.0f;
        previewZoom = 1.0f;
    }

    private boolean hasShowcase() {
        return panelRight - panelLeft >= SHOWCASE_MIN_PANEL_WIDTH;
    }

    private int showcaseWidth() {
        return Math.clamp((panelRight - panelLeft) * 33 / 100, 144, 224);
    }

    private int showcaseGap() {
        return panelRight - panelLeft >= 500 ? SHOWCASE_GAP : 10;
    }

    @Override
    protected int maxFrameWidth() {
        return 700;
    }

    @Override
    protected int maxFrameHeight() {
        return 356;
    }

    @Override
    protected boolean showTabs() {
        return false;
    }

    @Override
    protected int computeRowAreaLeft() {
        return hasShowcase() ? panelLeft + showcaseWidth() + showcaseGap() : panelLeft;
    }

    @Override
    protected void registerGroups() {
        Metadata meta = modelData.getExtraInfo();
        if (meta == null) return;

        InfoGroup page = new InfoGroup("page");

        String name = localized("metadata.name", meta.getName());
        String tips = localized("metadata.tips", meta.getTips());
        String license = licenseText(meta.getLicense());
        List<Action> links = actions(meta.getLink(), true);
        if (!name.isBlank() || !license.isBlank() || !links.isEmpty() || !tips.isBlank()) {
            page.add(new ModelInfoSection(this, layout -> layout.summary(name, license, links, tips, !meta.getAuthors().isEmpty())));
        }
        if (!meta.getAuthors().isEmpty()) {
            List<Credit> credits = new ArrayList<>();
            for (int i = 0; i < meta.getAuthors().size(); i++) {
                AuthorInfo author = meta.getAuthors().get(i);
                String prefix = "metadata.authors." + i + ".";
                credits.add(new Credit(localized(prefix + "name", author.getName()), localized(prefix + "role", author.getRole()),
                        localized(prefix + "comment", author.getComment()), actions(author.getContact(), false)));
            }
            page.add(new ModelInfoSection(this, layout -> layout.credits(
                    Component.translatable("gui.yes_steve_model.model_info.tab.authors").getString(), credits)));
        }

        if (!page.getRows().isEmpty()) groups.add(page);
    }

    IResourceLocatable avatarAt(int index) {
        return avatarLocatables.get(index);
    }

    private String localized(String key, String fallback) {
        return StringUtils.stripToEmpty(ModelMetadataPresenter.getLocalizedModelString(renderContext, key, fallback));
    }

    private static String licenseText(StringPair license) {
        if (license == null || StringUtils.isBlank(license.getFirst())) return "";
        String description = StringUtils.isBlank(license.getSecond()) ? "" : " — " + license.getSecond();
        return Component.translatable("gui.yes_steve_model.model_info.license").getString() + " " + license.getFirst() + description;
    }

    static List<Action> actions(OrderedStringMap<String, String> source, boolean projectLinks) {
        if (source == null || source.isEmpty()) return List.of();
        List<Action> actions = new ArrayList<>(source.size());
        for (int i = 0; i < source.size(); i++) {
            String value = source.getValueAt(i);
            if (StringUtils.isBlank(value)) continue;
            String label = StringUtils.defaultIfBlank(source.getKeyAt(i), value);
            String key = "gui.yes_steve_model.url." + label;
            if (projectLinks && Language.getInstance().has(key)) label = Component.translatable(key).getString();
            boolean open = projectLinks || value.startsWith("http://") || value.startsWith("https://");
            actions.add(new Action(label, value, open ? Kind.OPEN : Kind.COPY));
        }
        return actions;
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
        saveBtn.setPrimary(false);
        saveBtn.setMessage(Component.translatable("gui.yes_steve_model.config.done"));
        saveBtn.setX(panelRight - saveBtn.getWidth());

        if (hasShowcase()) {
            showcaseLeft = panelLeft;
            showcaseTop = rowAreaTop;
            showcaseRight = panelLeft + showcaseWidth();
            showcaseBottom = rowAreaBottom;

            int specRows = modelSpecs.isEmpty() ? 0 : (modelSpecs.size() + 1) / 2;
            int specsHeight = specRows == 0 ? 0 : specRows * 24 + 10;
            showSpecs = specRows > 0 && (showcaseBottom - showcaseTop) >= specsHeight + 76;
            stageLeft = showcaseLeft;
            stageTop = showcaseTop;
            stageRight = showcaseRight;
            stageBottom = showSpecs ? showcaseBottom - specsHeight - 4 : showcaseBottom;
            specsTop = stageBottom + 4;
        } else {
            showcaseLeft = showcaseRight = stageLeft = stageRight = 0;
            showcaseTop = showcaseBottom = stageTop = stageBottom = specsTop = 0;
            showSpecs = false;
        }
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) this.minecraft.gui.setScreen(parentScreen);
    }

    @Override
    public void removed() {
        if (previewEntity != null) {
            previewEntity.resetModel();
        }
        super.removed();
    }

    @Override
    protected void renderExtras(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (hasShowcase()) {
            renderShowcase(graphics);
        }
        if (activeRows.isEmpty()) {
            graphics.text(font, Component.translatable("gui.yes_steve_model.model_info.empty"),
                    rowAreaLeft + 4, rowAreaTop + 8, theme.muted(), false);
        }
    }

    private void renderShowcase(GuiGraphicsExtractor g) {
        int hairline = theme.isRounded() ? WhiteRoundedUi.withAlpha(theme.softEdge(), 0.65f) : theme.softEdge();

        // Single architectural vertical divider connecting the header and footer hairlines.
        int dividerX = showcaseRight + showcaseGap() / 2;
        g.fill(dividerX, panelTop + 18, dividerX + 1, panelBottom - 23, hairline);

        int stageW = stageRight - stageLeft;
        int stageH = stageBottom - stageTop;
        float baseScale = Math.min(stageH * 0.39f, stageW * 0.44f);
        float modelCenterY = stageTop + stageH * 0.56f;
        int groundY = Math.min(stageBottom - 8, Math.round(modelCenterY + baseScale * 0.84f));
        int groundW = Math.clamp(stageW * 46 / 100, 36, 92);
        int groundX = stageLeft + (stageW - groundW) / 2;
        int groundColor = theme.isRounded() ? WhiteRoundedUi.withAlpha(theme.softEdge(), 0.48f) : theme.softEdge();
        g.fill(groundX, groundY, groundX + groundW, groundY + 1, groundColor);
        int midX = stageLeft + stageW / 2;
        g.fill(midX - 6, groundY + 2, midX + 6, groundY + 3, WhiteRoundedUi.withAlpha(groundColor, 0.55f));

        renderModelStage(g);

        if (showSpecs) {
            renderModelSpecs(g, hairline);
        }
    }

    private void renderModelStage(GuiGraphicsExtractor g) {
        if (this.minecraft == null || this.minecraft.player == null || this.minecraft.level == null) return;
        if (previewEntity == null) {
            previewEntity = new PlayerPreviewEntity();
        }
        ModelProperties props = modelData.getModelProperties();
        String anim = props != null && StringUtils.isNotBlank(props.getPreviewAnimation()) ? props.getPreviewAnimation() : "idle";
        if (!previewEntity.getAnimationStateMachine().isCurrentAnimation(anim)) {
            previewEntity.getAnimationStateMachine().setCurrentAnimation(anim);
        }
        g.enableScissor(stageLeft, stageTop, stageRight, stageBottom);
        PlayerCapability.get(this.minecraft.player).ifPresent(cap -> {
            if (!cap.getModelId().equals(previewEntity.getModelId())
                    || !cap.getCurrentTextureName().equals(previewEntity.getCurrentTextureName())) {
                previewEntity.initModelWithTexture(cap.getModelId(), cap.getCurrentTextureName());
            }
            int stageW = stageRight - stageLeft;
            int stageH = stageBottom - stageTop;
            float cx = (stageLeft + stageRight) * 0.5f;
            float cy = stageTop + stageH * 0.56f;
            float scale = Math.min(stageH * 0.39f, stageW * 0.44f) * previewZoom;
            ModelPreviewRenderer.renderPlayerPreview(g, cx, cy, scale, previewPitch, previewYaw,
                    this.minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true),
                    previewEntity, RendererManager.getPlayerRenderer());
        });
        g.disableScissor();
        g.nextStratum();
    }

    private void renderModelSpecs(GuiGraphicsExtractor g, int hairline) {
        g.fill(showcaseLeft + 4, specsTop, showcaseRight - 4, specsTop + 1, hairline);

        int gridLeft = showcaseLeft + 6;
        int gridTop = specsTop + 6;
        int gridW = Math.max(1, (showcaseRight - showcaseLeft) - 12);
        int cols = modelSpecs.size() == 1 ? 1 : 2;
        int colGap = cols == 2 ? 10 : 0;
        int cellW = Math.max(1, (gridW - colGap) / cols);
        int cellH = 24;

        for (int i = 0; i < modelSpecs.size(); i++) {
            Spec spec = modelSpecs.get(i);
            int col = i % cols;
            int row = i / cols;
            int cx = gridLeft + col * (cellW + colGap);
            int cy = gridTop + row * cellH;
            Component valueComp = Component.literal(spec.value()).withStyle(ChatFormatting.BOLD);
            String labelText = font.width(spec.label()) > cellW
                    ? font.plainSubstrByWidth(spec.label().getString(), Math.max(1, cellW))
                    : spec.label().getString();
            g.text(font, labelText, cx, cy, theme.muted(), false);
            g.text(font, valueComp, cx, cy + 10, theme.ink(), false);
        }
    }

    @Override
    protected void renderDescription(GuiGraphicsExtractor g, int descY) {
        Component hint = null;
        if (hoveredRow instanceof ModelInfoSection section) {
            hint = section.hoveredHint(g.mouseX(), g.mouseY() + Math.round(rowScrollDisplay));
        }
        if (hint == null) return;

        int maxW = Math.max(1, saveBtn.getX() - panelLeft - 12);
        List<FormattedCharSequence> lines = font.split(hint, maxW);
        if (!lines.isEmpty()) {
            int textY = saveBtn.getY() + (saveBtn.getHeight() - 9) / 2 + 1;
            g.text(font, lines.getFirst(), panelLeft + 4, textY, theme.muted(), false);
        }
    }

    private boolean isInStage(double mouseX, double mouseY) {
        return hasShowcase() && mouseX >= stageLeft && mouseX < stageRight && mouseY >= stageTop && mouseY < stageBottom;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && isInStage(event.x(), event.y())) {
            if (doubleClick) {
                resetPreviewView();
                draggingPreview = false;
            } else {
                draggingPreview = true;
            }
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (draggingPreview) {
            previewYaw = (float) (previewYaw + dx * 1.15);
            previewPitch = Math.clamp((float) (previewPitch - dy * 0.7), -55.0f, 55.0f);
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (draggingPreview && event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            draggingPreview = false;
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalDelta, double delta) {
        if (isInStage(mouseX, mouseY)) {
            previewZoom = Math.clamp((float) (previewZoom * (1.0 + delta * 0.08)), 0.72f, 1.65f);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalDelta, delta);
    }

    public void openUrlWithConfirm(String url) {
        if (StringUtils.isBlank(url)) return;
        try {
            ConfirmLinkScreen.confirmLinkNow(this, URI.create(url));
        } catch (IllegalArgumentException ignored) {
            Minecraft.getInstance().keyboardHandler.setClipboard(url);
        }
    }
}
