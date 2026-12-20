package com.elfmcys.yesstevemodel.client.gui.button;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.gui.ModelMetadataPresenter;
import com.elfmcys.yesstevemodel.client.upload.UploadManager;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import com.elfmcys.yesstevemodel.resource.models.ModelPackData;
import com.elfmcys.yesstevemodel.util.FileTypeUtil;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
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

    public void extractContents(GuiGraphicsExtractor guiGraphics) {
        Minecraft minecraft = Minecraft.getInstance();
        Font font = minecraft.font;
        boolean whiteRounded = WhiteRoundedUi.active();
        if (whiteRounded) {
            WhiteRoundedUi.drawCard(guiGraphics, getX(), getY(), width, height, 7.0F, isHighlighted() ? 1 : 0,
                    isHighlighted() ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER) : WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_CONTAINER),
                    isHighlighted() ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE_VARIANT));
        } else {
            guiGraphics.fillGradient(getX(), getY(), getX() + width, getY() + height, 0xFF9B51E0, 0xFF9B51E0);
        }

        Identifier icon = UploadManager.isNamedTextureReady(uploadedIcon) ? uploadedIcon : fallbackIcon;
        guiGraphics.blit(GuiPipeline.TEXTURED, icon, getX(), getY(), 0.0F, 0.0F, width, height, width, height);
        if (whiteRounded) {
            // The texture can contain its own label background, independent of the current theme.
            RoundedRect.fill(guiGraphics, getX() + 1, getY() + height - 21, width - 2, 20, 3.0F, WhiteRoundedUi.card() | 0xFF000000);
        }
        int textColor = whiteRounded ? WhiteRoundedUi.color(WhiteRoundedUi.INK) : 0xFF555555;
        List<FormattedCharSequence> lines = font.split(getMessage(), Math.max(1, width - 7));
        if (lines.size() > 1) {
            drawCenteredString(guiGraphics, font, lines.get(0), getX() + width / 2, getY() + height - 19, textColor);
            drawCenteredString(guiGraphics, font, lines.get(1), getX() + width / 2, getY() + height - 10, textColor);
        } else {
            drawCenteredString(guiGraphics, font, getMessage(), getX() + width / 2, getY() + height - 15, textColor);
        }

        if (isHighlighted()) {
            if (whiteRounded) {
                RoundedRect.outline(guiGraphics, getX(), getY(), width, height, 7.0F, 1.5F, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY));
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
