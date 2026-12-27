package com.elfmcys.yesstevemodel.client.gui.button;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.gui.ModelMetadataPresenter;
import com.elfmcys.yesstevemodel.client.upload.UploadManager;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.DefaultUiTheme;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import com.elfmcys.yesstevemodel.resource.models.ModelPackData;
import com.elfmcys.yesstevemodel.util.FileTypeUtil;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Button.OnPress;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.apache.commons.lang3.StringUtils;

public class PackIconButton extends Button {
    private static final Identifier DEFAULT_PACK_ICON = Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "texture/default_pack_icon.png");
    private final ModelPackData packData;
    private final Identifier uploadedIcon;
    private final Identifier fallbackIcon;

    public PackIconButton(int x, int y, int width, int height, ModelPackData packData, OnPress onPress) {
        super(x, y, width, height, Component.literal(ModelMetadataPresenter.getLocalizedString(packData, "name", packData.getName())), onPress, DEFAULT_NARRATION);
        this.packData = packData;
        this.uploadedIcon = FileTypeUtil.getPackIconLocation(packData.getPath());
        Identifier builtinIcon = Identifier.tryBuild(YesSteveModel.MOD_ID, "builtin/" + packData.getPath() + "ysm-pack.png");
        this.fallbackIcon = builtinIcon != null && Minecraft.getInstance().getResourceManager().getResource(builtinIcon).isPresent() ? builtinIcon : DEFAULT_PACK_ICON;
    }

    public void extractContents(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        Font font = minecraft.font;
        var theme = DefaultUiTheme.configured();
        boolean whiteRounded = theme.isRounded();
        // Folder cards stay square even in the rounded UI theme.
        if (whiteRounded) {
            // Subtle top stack cue distinguishes model packs/folders from single models while keeping the same card geometry.
            RoundedRect.fill(guiGraphics, getX() + 6, getY() - 2, Math.max(1, width - 12), 3, 0.0F,
                    WhiteRoundedUi.withAlpha(WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE), 0.7F));
            WhiteRoundedUi.drawCard(guiGraphics, getX(), getY(), width, height, 0.0F, isHoveredOrFocused() ? 1 : 0,
                    isHoveredOrFocused() ? theme.cell(false, true) : theme.toolbar(),
                    isHoveredOrFocused() ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE_VARIANT));
        } else {
            guiGraphics.fill(getX(), getY(), getRight(), getBottom(), theme.cell(false, isHoveredOrFocused()));
        }

        Identifier icon = UploadManager.isNamedTextureReady(uploadedIcon) ? uploadedIcon : fallbackIcon;
        guiGraphics.blit(RenderPipelines.GUI_TEXTURED, icon, getX(), getY(), 0.0F, 0.0F, width, height, width, height);
        // Folder labels sit on the pack artwork itself, so keep the classic dark ink in both themes.
        int textColor = 0xFF555555;
        String raw = getMessage().getString();
        int maxW = Math.max(1, width - 6);
        String fitted = font.width(raw) > maxW
                ? font.plainSubstrByWidth(raw, Math.max(1, maxW - font.width("…"))) + "…"
                : raw;
        guiGraphics.text(font, fitted, getX() + (width - font.width(fitted)) / 2, getY() + height - 14, textColor, false);

        if (isHoveredOrFocused()) {
            if (whiteRounded) {
                RoundedRect.outline(guiGraphics, getX(), getY(), width, height, 0.0F, 1.5F, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY));
            } else {
                guiGraphics.fillGradient(getX(), getY() + 1, getX() + 1, getY() + height - 1, 0xFFE1BEE7, 0xFFE1BEE7);
                guiGraphics.fillGradient(getX(), getY(), getX() + width, getY() + 1, 0xFFE1BEE7, 0xFFE1BEE7);
                guiGraphics.fillGradient(getX() + width - 1, getY() + 1, getX() + width, getY() + height - 1, 0xFFE1BEE7, 0xFFE1BEE7);
                guiGraphics.fillGradient(getX(), getY() + height - 1, getX() + width, getY() + height, 0xFFE1BEE7, 0xFFE1BEE7);
            }
        }
    }

    public void renderDescription(GuiGraphicsExtractor guiGraphics, Screen screen, int mouseX, int mouseY) {
        String description = ModelMetadataPresenter.getLocalizedString(packData, "description", packData.getDescription());
        if (StringUtils.isBlank(description) || !isHovered()) {
            return;
        }
        guiGraphics.nextStratum();
        guiGraphics.setComponentTooltipForNextFrame(Minecraft.getInstance().font, Collections.singletonList(Component.literal(description)), mouseX, mouseY);
    }

    private static void drawCenteredString(GuiGraphicsExtractor guiGraphics, Font font, Component component, int centerX, int y, int color) {
        guiGraphics.text(font, component, centerX - font.width(component) / 2, y, color, false);
    }

    private static void drawCenteredString(GuiGraphicsExtractor guiGraphics, Font font, FormattedCharSequence text, int centerX, int y, int color) {
        guiGraphics.text(font, text, centerX - font.width(text) / 2, y, color, false);
    }
}
