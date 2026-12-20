package com.elfmcys.yesstevemodel.client.gui.button;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.ClientOnlyMode;
import com.elfmcys.yesstevemodel.client.ClientOnlySelection;
import com.elfmcys.yesstevemodel.client.entity.PlayerPreviewEntity;
import com.elfmcys.yesstevemodel.client.gui.ModelMetadataPresenter;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.client.renderer.RendererManager;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.network.message.C2SRequestSwitchModelPacket;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;

public class TextureButton extends Button {
    public final PlayerPreviewEntity previewEntity;
    public final ModelAssembly modelAssembly;

    public TextureButton(int x, int y, PlayerPreviewEntity previewEntity, ModelAssembly modelAssembly) {
        super(x, y, 54, 102, Component.empty(), button -> {}, DEFAULT_NARRATION);
        this.previewEntity = previewEntity;
        this.modelAssembly = modelAssembly;
    }

    public void onPress(InputWithModifiers input) {
        LocalPlayer localPlayer = Minecraft.getInstance().player;
        if (localPlayer != null) {
            PlayerCapability.get(localPlayer).ifPresent(cap -> {
                cap.setCurrentTexture(this.previewEntity.getCurrentTextureName());
                if (NetworkHandler.isClientConnected() && !ClientOnlyMode.isForced()) {
                    NetworkHandler.sendToServer(new C2SRequestSwitchModelPacket(this.previewEntity.getModelId(), this.previewEntity.getCurrentTextureName()));
                    return;
                }
                cap.initModelWithTexture(this.previewEntity.getModelId(), this.previewEntity.getCurrentTextureName());
                ClientOnlySelection.save(this.previewEntity.getModelId(), this.previewEntity.getCurrentTextureName());
            });
        }
    }

    public void extractContents(GuiGraphicsExtractor guiGraphics) {
        Minecraft minecraft = Minecraft.getInstance();
        Font font = minecraft.font;
        boolean whiteRounded = WhiteRoundedUi.active();
        if (whiteRounded) {
            WhiteRoundedUi.drawCard(guiGraphics, getX(), getY(), width, height, 8.0F, isHighlighted() ? 1 : 0,
                    isHighlighted() ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER) : WhiteRoundedUi.SURFACE_CARD,
                    isHighlighted() ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE_VARIANT));
        } else {
            guiGraphics.fillGradient(getX(), getY(), getX() + width, getY() + height, 0xFF434242, 0xFF434242);
        }

        renderPlayerPreview(guiGraphics, minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(true));
        String textureName = previewEntity.getCurrentTextureName();
        MutableComponent label = Component.literal(
                ModelMetadataPresenter.getLocalizedModelString(modelAssembly, "files.player.texture.%s".formatted(textureName), textureName));
        List<FormattedCharSequence> lines = font.split(label, 50);
        int textColor = whiteRounded ? WhiteRoundedUi.color(WhiteRoundedUi.INK) : 0xFFF3EFE0;
        if (lines.size() > 1) {
            drawCenteredText(guiGraphics, font, lines.get(0), height - 19, textColor, !whiteRounded);
            drawCenteredText(guiGraphics, font, lines.get(1), height - 10, textColor, !whiteRounded);
        } else {
            drawCenteredText(guiGraphics, font, label, height - 15, textColor, !whiteRounded);
        }

        if (isHighlighted()) {
            if (whiteRounded) {
                RoundedRect.outline(guiGraphics, getX(), getY(), width, height, 8.0F, 1.5F, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY));
            } else {
                guiGraphics.fillGradient(getX(), getY() + 1, getX() + 1, getY() + height - 1, 0xFFF3EFE0, 0xFFF3EFE0);
                guiGraphics.fillGradient(getX(), getY(), getX() + width, getY() + 1, 0xFFF3EFE0, 0xFFF3EFE0);
                guiGraphics.fillGradient(getX() + width - 1, getY() + 1, getX() + width, getY() + height - 1, 0xFFF3EFE0, 0xFFF3EFE0);
                guiGraphics.fillGradient(getX(), getY() + height - 1, getX() + width, getY() + height, 0xFFF3EFE0, 0xFFF3EFE0);
            }
        }
    }

    public void renderPlayerPreview(GuiGraphicsExtractor guiGraphics, float partialTick) {
        guiGraphics.enableScissor(getX(), getY(), getX() + width, getY() + height - 20);
        ModelPreviewRenderer.renderLivingEntityPreview(guiGraphics, getX() + width / 2.0F, getY() + height / 2.0F + 24.0F, 35.0F, partialTick, previewEntity, RendererManager.getPlayerRenderer(), false, true);
        guiGraphics.disableScissor();
        guiGraphics.nextStratum();
    }

    private void drawCenteredText(GuiGraphicsExtractor guiGraphics, Font font, FormattedCharSequence text, int y, int color, boolean shadow) {
        guiGraphics.text(font, text, getX() + (width - font.width(text)) / 2, getY() + y, color, shadow);
    }

    private void drawCenteredText(GuiGraphicsExtractor guiGraphics, Font font, Component text, int y, int color, boolean shadow) {
        guiGraphics.text(font, text, getX() + (width - font.width(text)) / 2, getY() + y, color, shadow);
    }
}
