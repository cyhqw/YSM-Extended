package com.elfmcys.yesstevemodel.client.gui.button;

import net.minecraft.client.gui.GuiPipeline;

import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.input.MouseButtonEvent;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.capability.StarModelsCapability;
import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.ClientOnlyMode;
import com.elfmcys.yesstevemodel.client.ClientOnlySelection;
import com.elfmcys.yesstevemodel.client.animation.AnimationTracker;
import com.elfmcys.yesstevemodel.client.entity.PlayerPreviewEntity;
import com.elfmcys.yesstevemodel.client.gui.ModelMetadataPresenter;
import com.elfmcys.yesstevemodel.client.gui.ModelTransferIndicator;
import com.elfmcys.yesstevemodel.model.ModelCatalogEntry;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.model.PlayerModelBundle;
import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.client.renderer.RendererManager;
import com.elfmcys.yesstevemodel.client.upload.IResourceLocatable;
import com.elfmcys.yesstevemodel.client.upload.UploadManager;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.Animation;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.network.message.C2SRequestSwitchModelPacket;
import com.elfmcys.yesstevemodel.resource.models.Metadata;
import com.elfmcys.yesstevemodel.util.FileTypeUtil;
import com.mojang.blaze3d.platform.InputConstants;
import it.unimi.dsi.fastutil.objects.Object2ReferenceMap;
import it.unimi.dsi.fastutil.objects.Object2ReferenceMaps;
import net.minecraft.util.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.apache.commons.lang3.StringUtils;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

public class ModelButton extends Button {

    private static final Identifier ICON_TEXTURE = Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "texture/icon.png");

    public final boolean isStarred;

    private final int backgroundColor;

    public final ModelAssembly renderContext;

    public final PlayerPreviewEntity modelIdHolder;

    private final String modelId;

    private final String modelName;

    private final String authorName;

    private final double animationDuration;

    private final boolean disablePreviewRotation;
    private final boolean transferMotion;

    private final Component displayName;

    private final String targetModelId;

    @Nullable
    private IResourceLocatable backgroundTexture;

    @Nullable
    private IResourceLocatable foregroundTexture;

    @Nullable
    private String cachedLanguage;

    @Nullable
    private List<Component> tooltipLines;

    @Nullable
    private List<Component> detailedTooltipLines;

    private long lastHoverTime;

    public ModelButton(int x, int y, boolean isAuthLocked, PlayerPreviewEntity playerPreviewEntity, ModelAssembly textureRegistry) {
        this(x, y, isAuthLocked, playerPreviewEntity, textureRegistry, playerPreviewEntity.getModelId());
    }

    public ModelButton(int x, int y, boolean isAuthLocked, PlayerPreviewEntity playerPreviewEntity, ModelAssembly textureRegistry, String targetModelId) {
        this(x, y, isAuthLocked, playerPreviewEntity, textureRegistry, targetModelId, true);
    }

    public ModelButton(int x, int y, boolean isAuthLocked, PlayerPreviewEntity playerPreviewEntity, ModelAssembly textureRegistry, String targetModelId, boolean transferMotion) {
        super(x, y, 52, 90, createDisplayName(targetModelId, textureRegistry), button -> {
        }, DEFAULT_NARRATION);
        this.transferMotion = transferMotion;
        this.targetModelId = targetModelId;
        this.backgroundTexture = null;
        this.foregroundTexture = null;
        this.tooltipLines = null;
        this.detailedTooltipLines = null;
        this.lastHoverTime = -1L;
        this.isStarred = isAuthLocked;
        this.backgroundColor = isAuthLocked ? 2130706432 : -12369342;
        this.renderContext = textureRegistry;
        this.modelIdHolder = playerPreviewEntity;
        this.disablePreviewRotation = textureRegistry.getModelData().getModelProperties().isDisablePreviewRotation();
        this.displayName = Component.literal(FileTypeUtil.getNameWithoutArchiveExtension(targetModelId));
        this.backgroundTexture = textureRegistry.getTextureRegistry().getGuiBackground() == null ? null : UploadManager.getOrCreateLocatableWithSize(textureRegistry.getTextureRegistry().getGuiBackground(), false, 200);
        this.foregroundTexture = textureRegistry.getTextureRegistry().getGuiForeground() == null ? null : UploadManager.getOrCreateLocatableWithSize(textureRegistry.getTextureRegistry().getGuiForeground(), false, 200);
        PlayerModelBundle animationBundle = ClientModelManager.isModelPending(this.targetModelId) ? null : textureRegistry.getAnimationBundle();
        Object2ReferenceMap<String, Animation> bundles = animationBundle == null ? Object2ReferenceMaps.emptyMap() : animationBundle.getMainAnimations();
        if (bundles.containsKey("hover")) {
            this.modelId = "hover";
        } else {
            this.modelId = "empty";
        }
        if (bundles.containsKey("hover_fadeout")) {
            this.modelName = "hover_fadeout";
            this.animationDuration = bundles.get("hover_fadeout").animationLength * 50.0f;
        } else {
            this.modelName = "empty";
            this.animationDuration = 0.0d;
        }
        if (bundles.containsKey("focus")) {
            this.authorName = "focus";
        } else {
            this.authorName = "empty";
        }
    }

    private static MutableComponent createDisplayName(String targetModelId, ModelAssembly modelAssembly) {
        Metadata metadata2 = modelAssembly.getModelData().getExtraInfo();
        if (metadata2 == null || StringUtils.isBlank(metadata2.getName())) {
            return Component.literal(FileTypeUtil.getNameWithoutArchiveExtension(targetModelId));
        }
        return Component.literal(ModelMetadataPresenter.getLocalizedModelString(modelAssembly, "metadata.name", metadata2.getName()));
    }

    public Component getMessage() {
        if (GeneralConfig.SHOW_MODEL_ID_FIRST.get().booleanValue()) {
            return this.displayName;
        }
        return super.getMessage();
    }

    public void onPress(InputWithModifiers input) {
        if (this.isStarred) return;
        ClientModelManager.selectModel(this.targetModelId,
                this.modelIdHolder.isModelReady() ? this.modelIdHolder.getCurrentTextureName() : null);
    }

    public void extractContents(GuiGraphicsExtractor guiGraphics) {
        int mouseX = guiGraphics.mouseX();
        int mouseY = guiGraphics.mouseY();
        float partialTick = guiGraphics.partialTicks();
        AnimationTracker c0117x8455a741Mo1262xaffeef43 = this.modelIdHolder.getAnimationStateMachine();
        if (isHovered()) {
            this.lastHoverTime = Util.getMillis();
            c0117x8455a741Mo1262xaffeef43.setPreviousAnimation(this.modelId);
        } else if (Util.getMillis() - this.lastHoverTime < this.animationDuration) {
            c0117x8455a741Mo1262xaffeef43.setPreviousAnimation(this.modelName);
        } else {
            c0117x8455a741Mo1262xaffeef43.setPreviousAnimation("empty");
        }
        if (isFocused()) {
            c0117x8455a741Mo1262xaffeef43.setQueuedAnimation(this.authorName);
        } else {
            c0117x8455a741Mo1262xaffeef43.setQueuedAnimation("empty");
        }
        Minecraft minecraft = Minecraft.getInstance();
        Font font = minecraft.font;
        int x = getX();
        int y = getY();
        int previewHeight = Math.max(1, this.height - 20);
        guiGraphics.fillGradient(x, y, x + this.width, y + this.height, this.backgroundColor, this.backgroundColor);
        if (this.backgroundTexture != null && this.backgroundTexture.getResourceLocation().isPresent()) {

            guiGraphics.blit(GuiPipeline.TEXTURED, this.backgroundTexture.getResourceLocation().get(), x, y, 0.0f, 0.0f, this.width, this.height, this.width, this.height);
        }
        if (ClientModelManager.isModelPending(this.targetModelId)) {
            drawPending(guiGraphics, font, targetModelId, x, y, width, previewHeight, transferMotion);
        } else {
            float previewScale = 30.0f * Math.min(1.0f, Math.min(this.width / 52.0f, previewHeight / 70.0f));
            guiGraphics.enableScissor(x, y, x + this.width, y + previewHeight);
            ModelPreviewRenderer.renderLivingEntityPreview(guiGraphics, x + this.width / 2.0f, y + previewHeight - previewScale / 6.0f,
                    previewScale, minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true), this.modelIdHolder,
                    RendererManager.getPlayerRenderer(), this.disablePreviewRotation, true);
            guiGraphics.disableScissor();
        }
        guiGraphics.nextStratum();
        if (this.foregroundTexture != null && this.foregroundTexture.getResourceLocation().isPresent()) {

            guiGraphics.blit(GuiPipeline.TEXTURED, this.foregroundTexture.getResourceLocation().get(), x, y, 0.0f, 0.0f, this.width, this.height, this.width, this.height);
        }
        drawDisplayName(guiGraphics, font, getMessage(), x, y, this.width, this.height, 0xFFF3EFE0);
        if (!this.isStarred && isHighlighted()) {
            guiGraphics.fillGradient(x, y + 1, x + 1, (y + this.height) - 1, -790560, -790560);
            guiGraphics.fillGradient(x, y, x + this.width, y + 1, -790560, -790560);
            guiGraphics.fillGradient((x + this.width) - 1, y + 1, x + this.width, (y + this.height) - 1, -790560, -790560);
            guiGraphics.fillGradient(x, (y + this.height) - 1, x + this.width, y + this.height, -790560, -790560);
        }
        if (this.isStarred) {
            guiGraphics.fillGradient(x, y, x + this.width, y + this.height, -1625152990, -1625152990);
        }
        if (minecraft.player != null) {
            StarModelsCapability.get(minecraft.player).ifPresent(cap -> {
                if (cap.containsModel(this.targetModelId)) {
                    guiGraphics.blit(GuiPipeline.TEXTURED, ICON_TEXTURE, (x + this.width) - 14, y, 16.0f, 0.0f, 16, 16, 256, 256);
                }
            });
        }
    }

    public static void drawDisplayName(GuiGraphicsExtractor guiGraphics, Font font, Component displayName,
                                       int x, int y, int width, int height, int color) {
        List<FormattedCharSequence> lines = font.split(displayName, Math.max(1, width - 7));
        if (lines.size() > 1) {
            guiGraphics.centeredText(font, lines.get(0), x + width / 2, y + height - 19, color);
            guiGraphics.centeredText(font, lines.get(1), x + width / 2, y + height - 10, color);
        } else {
            guiGraphics.centeredText(font, displayName, x + width / 2, y + height - 15, color);
        }
    }

    public static void drawPending(GuiGraphicsExtractor graphics, Font font, String id, int x, int y,
                                   int width, int height, boolean motion) {
        var state = ClientModelManager.modelState(id);
        if (ClientModelManager.isRemoteModelMissingCache(id)) {
            ModelTransferIndicator.draw(graphics, font, x, y, width, height, ClientModelManager.modelTransfer(id), motion);
        } else if (state == ModelCatalogEntry.State.QUEUED || state == ModelCatalogEntry.State.LOADING) {
            drawLoading(graphics, x + width / 2.0f, y + height / 2.0f, 8.0f);
        } else if (state != ModelCatalogEntry.State.READY) {
            Component label = Component.translatable(state == ModelCatalogEntry.State.FAILED
                    ? "gui.yes_steve_model.config.model_blacklist.unavailable"
                    : "gui.yes_steve_model.preview.not_loaded");
            graphics.centeredText(font, font.plainSubstrByWidth(label.getString(), Math.max(1, width - 4)),
                    x + width / 2, y + (height - font.lineHeight) / 2, 0xFFB2C0C7);
        }
    }

    public static void drawLoading(GuiGraphicsExtractor guiGraphics, float centerX, float centerY, float radius) {
        Font font = Minecraft.getInstance().font;
        Component label = Component.literal("YSME");
        int labelWidth = font.width(label);
        int labelX = Math.round(centerX - labelWidth / 2.0f);
        int labelY = Math.round(centerY - font.lineHeight / 2.0f);

        float time = (System.nanoTime() % 1_600_000_000L) / 1.6E9f;
        float sweepCenter = time * (labelWidth + 10.0f) - 5.0f;
        int cursorX = labelX;
        String letters = "YSME";
        for (int index = 0; index < letters.length(); index++) {
            String letter = letters.substring(index, index + 1);
            Component styledLetter = Component.literal(letter);
            int letterWidth = font.width(styledLetter);
            float distance = Math.abs(cursorX + letterWidth / 2.0f - labelX - sweepCenter);
            float reflection = Math.max(0.0f, 1.0f - distance / 3.5f);
            int alpha = Mth.lerpInt(reflection, 0xB0, 0xFF);
            int color = (alpha << 24) | 0xFFFFFF;
            guiGraphics.text(font, styledLetter, cursorX, labelY, color, false);
            cursorX += letterWidth;
        }
    }

    public void renderTooltip(GuiGraphicsExtractor guiGraphics, Screen screen, int mouseX, int mouseY) {
        if (isHovered()) {
            guiGraphics.nextStratum();
            String selected = Minecraft.getInstance().getLanguageManager().getSelected();
            if (!Objects.equals(this.cachedLanguage, selected)) {
                this.cachedLanguage = selected;
                this.detailedTooltipLines = null;
                this.tooltipLines = null;
            }
            if (InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT)) {
                if (this.detailedTooltipLines == null) {
                    this.detailedTooltipLines = ModelMetadataPresenter.buildModelTooltip(this.renderContext, selected, this.targetModelId, true);
                }
                guiGraphics.setComponentTooltipForNextFrame(Minecraft.getInstance().font, this.detailedTooltipLines, mouseX, mouseY);
            } else {
                if (this.tooltipLines == null) {
                    this.tooltipLines = ModelMetadataPresenter.buildModelTooltip(this.renderContext, selected, this.targetModelId, false);
                }
                guiGraphics.setComponentTooltipForNextFrame(Minecraft.getInstance().font, this.tooltipLines, mouseX, mouseY);
            }
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        return !this.isStarred && super.mouseClicked(event, doubleClick);
    }
}
