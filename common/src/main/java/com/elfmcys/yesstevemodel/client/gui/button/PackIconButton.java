package com.elfmcys.yesstevemodel.client.gui.button;

import net.minecraft.client.gui.GuiPipeline;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.resource.models.ModelPackData;
import com.elfmcys.yesstevemodel.client.gui.ModelMetadataPresenter;
import com.elfmcys.yesstevemodel.client.upload.UploadManager;
import com.elfmcys.yesstevemodel.util.FileTypeUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.apache.commons.lang3.StringUtils;

import java.util.Collections;
import java.util.List;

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
        fallbackIcon = builtinIcon != null && Minecraft.getInstance().getResourceManager().getResource(builtinIcon).isPresent()
                ? builtinIcon : DEFAULT_PACK_ICON;
    }

    @Override
    public void extractContents(GuiGraphicsExtractor guiGraphics) {
        int mouseX = guiGraphics.mouseX();
        int mouseY = guiGraphics.mouseY();
        float partialTick = guiGraphics.partialTicks();
        Minecraft minecraft = Minecraft.getInstance();
        Font font = minecraft.font;
        guiGraphics.fillGradient(getX(), getY(), getX() + this.width, getY() + this.height, -6598176, -6598176);
        Identifier icon = UploadManager.isNamedTextureReady(uploadedIcon) ? uploadedIcon : fallbackIcon;
        guiGraphics.blit(GuiPipeline.TEXTURED, icon, getX(), getY(), 0.0f, 0.0f, this.width, this.height, this.width, this.height);
        List<FormattedCharSequence> listSplit = font.split(getMessage(), Math.max(1, this.width - 7));
        if (listSplit.size() > 1) {
            drawCenteredString(guiGraphics, font, listSplit.get(0), getX() + (this.width / 2), (getY() + this.height) - 19, 0xFF555555);
            drawCenteredString(guiGraphics, font, listSplit.get(1), getX() + (this.width / 2), (getY() + this.height) - 10, 0xFF555555);
        } else {
            drawCenteredString(guiGraphics, font, getMessage(), getX() + (this.width / 2), (getY() + this.height) - 15, 0xFF555555);
        }
        if (isHighlighted()) {
            guiGraphics.fillGradient(getX(), getY() + 1, getX() + 1, (getY() + this.height) - 1, -1982745, -1982745);
            guiGraphics.fillGradient(getX(), getY(), getX() + this.width, getY() + 1, -1982745, -1982745);
            guiGraphics.fillGradient((getX() + this.width) - 1, getY() + 1, getX() + this.width, (getY() + this.height) - 1, -1982745, -1982745);
            guiGraphics.fillGradient(getX(), (getY() + this.height) - 1, getX() + this.width, getY() + this.height, -1982745, -1982745);
        }
    }

    public void renderDescription(GuiGraphicsExtractor guiGraphics, Screen screen, int mouseX, int mouseY) {
        String str = ModelMetadataPresenter.getLocalizedString(this.packData, "description", this.packData.getDescription());
        if (StringUtils.isBlank(str)) {
            return;
        }
        List<Component> listSingletonList = Collections.singletonList(Component.literal(str));
        if (isHovered()) {
            guiGraphics.nextStratum();
            guiGraphics.setComponentTooltipForNextFrame(Minecraft.getInstance().font, listSingletonList, mouseX, mouseY);
        }
    }

    private static void drawCenteredString(GuiGraphicsExtractor guiGraphics, Font font, Component component, int centerX, int y, int color) {
        guiGraphics.text(font, component, centerX - (font.width(component) / 2), y, color, false);
    }

    private static void drawCenteredString(GuiGraphicsExtractor guiGraphics, Font font, FormattedCharSequence formattedCharSequence, int centerX, int y, int color) {
        guiGraphics.text(font, formattedCharSequence, centerX - (font.width(formattedCharSequence) / 2), y, color, false);
    }
}
