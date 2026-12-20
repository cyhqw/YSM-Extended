package com.elfmcys.yesstevemodel.client.gui.button;

import com.elfmcys.yesstevemodel.client.gui.ModelMetadataPresenter;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.upload.IResourceLocatable;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import com.elfmcys.yesstevemodel.resource.models.AuthorInfo;
import com.google.common.collect.Lists;
import java.net.URI;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.GuiGraphicsExtractor.HoveredTextEffects;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.InputWithModifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

public class AuthorButton extends Button {
    private final AuthorInfo authorInfo;
    private final ModelAssembly modelAssembly;
    private final Identifier resourceLocation;
    private IResourceLocatable avatarTexture;
    private final int authorIndex;
    private final List<Component> componentList;
    private int selectedContactIndex = -1;
    private final Screen parentScreen;

    public AuthorButton(int x, int y, AuthorInfo authorInfo, ModelAssembly modelAssembly, Identifier resourceLocation, int authorIndex, Screen screen) {
        super(x, y, 70, 130, Component.empty(), button -> {}, DEFAULT_NARRATION);
        this.authorInfo = authorInfo;
        this.modelAssembly = modelAssembly;
        this.resourceLocation = resourceLocation;
        this.authorIndex = authorIndex;
        this.componentList = Lists.newArrayList();
        if (this.authorInfo != null) {
            renderTooltip(false);
        }

        this.parentScreen = screen;
    }

    public static AuthorButton createAuthorButton(int x, int y, Screen screen) {
        return new AuthorButton(x, y, null, null, null, -1, screen);
    }

    public AuthorButton withAvatarTexture(IResourceLocatable avatarTexture) {
        this.avatarTexture = avatarTexture;
        return this;
    }

    public void extractContents(GuiGraphicsExtractor guiGraphics) {
        Font font = Minecraft.getInstance().font;
        boolean whiteRounded = WhiteRoundedUi.active();
        if (authorInfo == null || modelAssembly == null || resourceLocation == null) {
            if (whiteRounded) {
                WhiteRoundedUi.drawCard(guiGraphics, getX(), getY(), width, height, 8.0F, 0,
                        WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_CONTAINER), WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE_VARIANT));
                guiGraphics.text(font, "......", getX() + (width - font.width("......")) / 2, getY() + height / 2,
                        WhiteRoundedUi.color(WhiteRoundedUi.INK_DISABLED), false);
            } else {
                guiGraphics.fillGradient(getX(), getY(), getX() + width, getY() + height, 0x8F434242, 0x8F434242);
                guiGraphics.centeredText(font, Component.literal("......"), getX() + width / 2, getY() + height / 2, 0xFF000000 | TextColor.GRAY.getValue());
            }
            return;
        }

        if (whiteRounded) {
            WhiteRoundedUi.drawCard(guiGraphics, getX(), getY(), width, height, 8.0F, isHighlighted() ? 1 : 0,
                    isHighlighted() ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER) : WhiteRoundedUi.SURFACE_CARD,
                    isHighlighted() ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE_VARIANT));
        } else if (isHighlighted()) {
            guiGraphics.fillGradient(getX(), getY(), getX() + width, getY() + height, 0x8F306BAC, 0x8F306BAC);
        } else {
            guiGraphics.fillGradient(getX(), getY(), getX() + width, getY() + height, 0x8F434242, 0x8F434242);
        }

        Identifier avatar = avatarTexture == null ? resourceLocation : avatarTexture.getResourceLocation().orElse(resourceLocation);
        guiGraphics.blit(GuiPipeline.TEXTURED, avatar, getX() + 3, getY() + 3, 0.0F, 0.0F, 64, 64, 64, 64, 64, 64);
        String name = ModelMetadataPresenter.getLocalizedModelString(modelAssembly, "metadata.authors.%d.name".formatted(authorIndex), authorInfo.getName());
        String role = ModelMetadataPresenter.getLocalizedModelString(modelAssembly, "metadata.authors.%d.role".formatted(authorIndex), authorInfo.getRole());
        String comment = ModelMetadataPresenter.getLocalizedModelString(modelAssembly, "metadata.authors.%d.comment".formatted(authorIndex), authorInfo.getComment());

        MutableComponent nameComponent = Component.literal(name);
        if (whiteRounded) {
            nameComponent.withColor(WhiteRoundedUi.color(WhiteRoundedUi.INK));
        } else {
            nameComponent.withStyle(ChatFormatting.GOLD);
        }
        guiGraphics.textRendererForWidget(this, HoveredTextEffects.NONE)
                .acceptScrollingWithDefaultCenter(nameComponent, getX() + 2, getX() + width - 2, getY() + 72, getY() + 82);
        if (whiteRounded) {
            guiGraphics.text(font, role, getX() + (width - font.width(role)) / 2, getY() + 82, WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY), false);
            drawWrappedText(guiGraphics, Component.literal(comment), getX() + 3, getY() + 95, 64, WhiteRoundedUi.color(WhiteRoundedUi.INK_SECONDARY));
        } else {
            guiGraphics.centeredText(font, role, getX() + 35, getY() + 82, 0xFF000000 | TextColor.GREEN.getValue());
            drawWrappedText(guiGraphics, Component.literal(comment), getX() + 3, getY() + 95, 64, 0xFFFFFFFF);
        }
    }

    public void drawWrappedText(GuiGraphicsExtractor guiGraphics, FormattedText formattedText, int x, int y, int wrapWidth, int color) {
        Font font = Minecraft.getInstance().font;
        for (FormattedCharSequence line : font.split(formattedText, wrapWidth)) {
            guiGraphics.text(font, line, x, y, color, false);
            y += 9;
            if (y > getY() + height) {
                return;
            }
        }
    }

    public void refreshContactComponents(GuiGraphicsExtractor guiGraphics, Screen screen, int mouseX, int mouseY) {
        if (isHovered && !componentList.isEmpty()) {
            guiGraphics.setComponentTooltipForNextFrame(Minecraft.getInstance().font, componentList, mouseX, mouseY);
        } else if (selectedContactIndex != -1) {
            selectedContactIndex = -1;
            renderTooltip(false);
        }
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalDelta, double delta) {
        if (delta > 0.0) {
            if (selectedContactIndex > 0) {
                selectedContactIndex--;
                renderTooltip(false);
            }
            return true;
        }
        if (delta < 0.0) {
            if (selectedContactIndex < componentList.size() - 2) {
                selectedContactIndex++;
                renderTooltip(false);
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalDelta, delta);
    }

    private void renderTooltip(boolean copied) {
        if (authorInfo == null) {
            return;
        }
        componentList.clear();
        for (int i = 0; i < authorInfo.getContact().size(); i++) {
            MutableComponent contact = Component.literal(authorInfo.getContact().getKeyAt(i) + ": " + authorInfo.getContact().getValueAt(i));
            if (i == selectedContactIndex) {
                contact.append(Component.literal(copied ? " ✓" : " ◀").withStyle(ChatFormatting.YELLOW, ChatFormatting.BOLD));
            }
            componentList.add(contact);
        }
        if (!componentList.isEmpty()) {
            componentList.add(Component.translatable("gui.yes_steve_model.model.info.contact.click_hint").withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    public void onPress(InputWithModifiers input) {
        if (authorInfo == null) {
            return;
        }
        int index = selectedContactIndex == -1 ? 0 : selectedContactIndex;
        if (index < 0 || index >= authorInfo.getContact().size()) {
            return;
        }
        String link = authorInfo.getContact().getValueAt(index);
        if (link == null) {
            return;
        }
        if (link.startsWith("http://") || link.startsWith("https://")) {
            try {
                ConfirmLinkScreen.confirmLinkNow(parentScreen, URI.create(link));
                return;
            } catch (IllegalArgumentException ignored) {
                // Keep malformed contact links available as copyable text.
            }
        }
        Minecraft.getInstance().keyboardHandler.setClipboard(link);
        if (selectedContactIndex == -1) {
            selectedContactIndex = 0;
        }
        renderTooltip(true);
    }
}
