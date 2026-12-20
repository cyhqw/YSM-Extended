package com.elfmcys.yesstevemodel.gui.components;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.gui.ModelMetadataPresenter;
import com.elfmcys.yesstevemodel.client.upload.IResourceLocatable;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.ModernModelInfoScreen;
import com.elfmcys.yesstevemodel.gui.OptionRow;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import com.elfmcys.yesstevemodel.resource.models.AuthorInfo;
import com.elfmcys.yesstevemodel.util.data.OrderedStringMap;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.apache.commons.lang3.StringUtils;

public final class AuthorRow extends OptionRow<Object> {
    private static final Identifier DEFAULT_AVATAR = Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, "texture/default_avatar.png");
    private static final int AVATAR_SIZE = 48;
    private final ModernModelInfoScreen owner;
    private final AuthorInfo author;
    private final int authorIndex;
    private final IResourceLocatable avatarLocatable;
    private int hoveredContactIndex = -1;

    public AuthorRow(ModernModelInfoScreen owner, AuthorInfo author, int authorIndex, IResourceLocatable avatarLocatable) {
        super(0, 0, 0, AVATAR_SIZE + 8, null);
        this.owner = owner;
        this.author = author;
        this.authorIndex = authorIndex;
        this.avatarLocatable = avatarLocatable;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g) {
        int mouseX = g.mouseX();
        int mouseY = g.mouseY();
        if (theme.isRounded()) {
            WhiteRoundedUi.drawCard(g, getX(), getY(), width, height, 8.0F, 0, theme.cell(), theme.softEdge());
        } else {
            g.fill(getX(), getY(), getX() + width, getY() + height, theme.cell());
        }

        int ax = getX() + 4;
        int ay = getY() + 4;
        Identifier avatar = avatarLocatable != null ? avatarLocatable.getResourceLocation().orElse(DEFAULT_AVATAR) : DEFAULT_AVATAR;
        g.blit(GuiPipeline.TEXTURED, avatar, ax, ay, 0.0f, 0.0f, AVATAR_SIZE, AVATAR_SIZE, 64, 64, 64, 64);
        Font font = Minecraft.getInstance().font;
        String name = ModelMetadataPresenter.getLocalizedModelString(owner.renderContext, "metadata.authors.%d.name".formatted(authorIndex), author.getName());
        String role = ModelMetadataPresenter.getLocalizedModelString(owner.renderContext, "metadata.authors.%d.role".formatted(authorIndex), author.getRole());
        String comment = ModelMetadataPresenter.getLocalizedModelString(owner.renderContext, "metadata.authors.%d.comment".formatted(authorIndex), author.getComment());
        int tx = ax + AVATAR_SIZE + 8;
        int textRight = getX() + width - 6;
        int maxTextW = Math.max(40, textRight - tx);
        g.text(font, Component.literal(name).withStyle(ChatFormatting.BOLD), tx, getY() + 6, theme.ink(), false);
        if (StringUtils.isNotBlank(role)) {
            int nameW = font.width(name);
            g.text(font, Component.literal(role), tx + nameW + 8, getY() + 6, theme.muted(), false);
        }

        int commentY = getY() + 17;
        if (StringUtils.isNotBlank(comment)) {
            List<FormattedCharSequence> lines = font.split(Component.literal(comment), maxTextW);
            int max = Math.min(lines.size(), 2);
            for (int i = 0; i < max; i++) {
                g.text(font, lines.get(i), tx, commentY, theme.muted(), false);
                commentY += 10;
            }
        }

        hoveredContactIndex = -1;
        OrderedStringMap<String, String> contacts = author.getContact();
        if (contacts != null && contacts.size() > 0) {
            int chipY = getY() + height - 14;
            int chipX = tx;
            for (int i = 0; i < contacts.size(); i++) {
                String key = contacts.getKeyAt(i);
                int chipW = font.width(key) + 8;
                if (chipX + chipW > textRight) break;
                boolean chipHover = mouseX >= chipX && mouseX < chipX + chipW && mouseY >= chipY && mouseY < chipY + 12;
                if (theme.isRounded()) {
                    int fill = WhiteRoundedUi.color(chipHover ? WhiteRoundedUi.PRIMARY_CONTAINER : WhiteRoundedUi.SURFACE_CONTAINER);
                    int border = WhiteRoundedUi.color(chipHover ? WhiteRoundedUi.PRIMARY : WhiteRoundedUi.OUTLINE);
                    int ink = WhiteRoundedUi.color(chipHover ? WhiteRoundedUi.ON_PRIMARY_CONTAINER : WhiteRoundedUi.INK);
                    RoundedRect.pill(g, chipX, chipY, chipW, 12.0F, fill);
                    RoundedRect.pillOutline(g, chipX, chipY, chipW, 12.0F, 0.9F, border);
                    g.text(font, Component.literal(key), chipX + 4, chipY + 2, ink, false);
                } else {
                    g.fill(chipX, chipY, chipX + chipW, chipY + 12, chipHover ? theme.selected() : theme.surface());
                    g.text(font, Component.literal(key), chipX + 4, chipY + 2, theme.ink(), false);
                }
                if (chipHover) hoveredContactIndex = i;
                chipX += chipW + 4;
            }
        }
    }

    @Override
    protected void renderControl(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        if (hoveredContactIndex < 0) return;
        OrderedStringMap<String, String> contacts = author.getContact();
        if (contacts == null || hoveredContactIndex >= contacts.size()) return;
        String value = contacts.getValueAt(hoveredContactIndex);
        if (StringUtils.isBlank(value)) return;
        if (value.startsWith("http://") || value.startsWith("https://")) {
            owner.openUrlWithConfirm(value);
        } else {
            Minecraft.getInstance().keyboardHandler.setClipboard(value);
        }
    }
}
