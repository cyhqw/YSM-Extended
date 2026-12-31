package com.elfmcys.yesstevemodel.gui.components;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.ClientOnlyMode;
import com.elfmcys.yesstevemodel.client.ClientOnlySelection;
import com.elfmcys.yesstevemodel.client.entity.PlayerPreviewEntity;
import com.elfmcys.yesstevemodel.client.gui.ModelMetadataPresenter;
import com.elfmcys.yesstevemodel.client.gui.button.ModelButton;
import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.client.renderer.RendererManager;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.util.StringPool;
import com.elfmcys.yesstevemodel.gui.ModernPlayerTextureScreen;
import com.elfmcys.yesstevemodel.gui.OptionRow;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.network.message.C2SRequestSwitchModelPacket;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public final class TextureGrid extends OptionRow<Object> {
    private static final int TEX_BTN_W = 52;
    private static final int TEX_BTN_H = 90;
    private static final int COLUMN_GAP = 5;
    private static final int ROW_GAP = 6;
    private final ModernPlayerTextureScreen owner;
    private final List<String> textureNames;
    private final Preview[] previews;
    private int firstVisible;
    private int endVisible;

    private record Preview(PlayerPreviewEntity holder, WhiteRoundedUi.SelectionBar bar, Component label) {}

    public TextureGrid(ModernPlayerTextureScreen owner) {
        super(0, 0, 0, 0, null);
        this.owner = owner;
        this.textureNames = new ArrayList<>(owner.textureMap.size());
        for (int i = 0; i < owner.textureMap.size(); i++) {
            this.textureNames.add(owner.textureMap.getKeyAt(i));
        }
        previews = new Preview[textureNames.size()];
    }

    private Preview createPreview(String texture) {
        PlayerPreviewEntity holder = PlayerPreviewEntity.forCard();
        holder.getAnimationStateMachine().setCurrentAnimation("idle");
        holder.initModelWithTexture(owner.modelId, texture);
        return new Preview(holder, new WhiteRoundedUi.SelectionBar(), textureLabel(texture));
    }

    private Component textureLabel(String texture) {
        String label = ModelMetadataPresenter.getLocalizedModelString(owner.renderContext, "files.player.texture." + texture, texture);
        return Component.literal(label);
    }

    public void refreshLabels() {
        for (int i = firstVisible; i < endVisible; i++) {
            Preview preview = previews[i];
            if (preview != null) {
                previews[i] = new Preview(preview.holder(), preview.bar(), textureLabel(textureNames.get(i)));
            }
        }
    }

    public void releasePreviews() {
        retainVisible(0, 0);
    }

    private void retainVisible(int first, int end) {
        if (first == firstVisible && end == endVisible) return;
        for (int i = firstVisible; i < endVisible; i++) {
            if ((i < first || i >= end) && previews[i] != null) {
                previews[i].holder().resetModel();
                previews[i] = null;
            }
        }
        firstVisible = first;
        endVisible = end;
    }

    private int cols() {
        return Math.max(1, (width + COLUMN_GAP) / (TEX_BTN_W + COLUMN_GAP));
    }

    private int rows() {
        return (textureNames.size() + cols() - 1) / cols();
    }

    @Override
    public void setWidth(int w) {
        super.setWidth(w);
        height = rows() * (TEX_BTN_H + ROW_GAP) - ROW_GAP;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        if (!owner.isTextureRowVisible(getY(), getHeight())) {
            releasePreviews();
            return;
        }
        String currentTexture = currentTextureName();
        int c = cols();
        int slotW = TEX_BTN_W + COLUMN_GAP;
        int slotH = TEX_BTN_H + ROW_GAP;
        int firstRow = Math.max(0, Math.floorDiv(owner.textureViewportTop() - getY() + ROW_GAP, slotH));
        int endRow = Math.ceilDiv(owner.textureViewportBottom() - getY(), slotH);
        retainVisible(firstRow * c, Math.min(textureNames.size(), endRow * c));
        for (int i = firstVisible; i < endVisible; i++) {
            int col = i % c;
            int row = i / c;
            int x = getX() + col * slotW;
            int y = getY() + row * slotH;
            boolean hover = isHovered() && mouseX >= x && mouseX < x + TEX_BTN_W && mouseY >= y && mouseY < y + TEX_BTN_H;
            if (previews[i] == null) previews[i] = createPreview(textureNames.get(i));
            renderSlot(g, x, y, previews[i], textureNames.get(i).equals(currentTexture), hover, mouseX, mouseY);
        }
    }

    private void renderSlot(GuiGraphicsExtractor g, int x, int y, Preview preview, boolean selected, boolean hover, int mouseX, int mouseY) {
        if (theme.isRounded()) {
            int border = selected || hover ? theme.accent() : theme.softEdge();
            WhiteRoundedUi.drawCard(g, x, y, TEX_BTN_W, TEX_BTN_H, 0, selected || hover ? 1 : 0,
                    theme.cell(false, hover), border);
        } else {
            g.fill(x, y, x + TEX_BTN_W, y + TEX_BTN_H, theme.cell(selected, hover));
        }

        renderHolderPreview(g, x, y, preview.holder());
        g.nextStratum();
        Component label = preview.label();
        var font = Minecraft.getInstance().font;
        ModelButton.drawDisplayName(g, font, label, x, y, TEX_BTN_W, TEX_BTN_H, theme.ink());
        if (hover && font.width(label) > TEX_BTN_W - 6) {
            g.setTooltipForNextFrame(font, label, mouseX, mouseY);
        }
        if (theme.isRounded()) {
            preview.bar().drawHorizontal(g, x + 6, y + TEX_BTN_H, TEX_BTN_W - 12, selected, hover);
        } else if (selected || hover) {
            g.outline(x, y, TEX_BTN_W, TEX_BTN_H, selected ? theme.accent() : theme.muted());
        }
    }

    private String currentTextureName() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return StringPool.EMPTY;
        return PlayerCapability.get(mc.player).map(PlayerCapability::getSelectedTextureName).orElse(StringPool.EMPTY);
    }

    private void renderHolderPreview(GuiGraphicsExtractor g, int x, int y, PlayerPreviewEntity holder) {
        Minecraft mc = Minecraft.getInstance();
        g.enableScissor(x, y, x + TEX_BTN_W, y + TEX_BTN_H - 20);
        ModelPreviewRenderer.renderLivingEntityPreview(g, x + TEX_BTN_W / 2.0f, y + TEX_BTN_H - 25.0f, 30.0f,
                mc.getDeltaTracker().getGameTimeDeltaPartialTick(true), holder, RendererManager.getPlayerRenderer(), false, true);
        g.disableScissor();
    }

    @Override
    protected void renderControl(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int c = cols();
        int slotW = TEX_BTN_W + COLUMN_GAP;
        int slotH = TEX_BTN_H + ROW_GAP;
        int col = (int) ((mouseX - getX()) / slotW);
        int row = (int) ((mouseY - getY()) / slotH);
        if (col < 0 || col >= c) return;
        int idx = row * c + col;
        if (idx < 0 || idx >= textureNames.size()) return;
        double localX = mouseX - getX() - col * slotW;
        double localY = mouseY - getY() - row * slotH;
        if (localX >= TEX_BTN_W || localY >= TEX_BTN_H) return;
        String name = textureNames.get(idx);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        PlayerCapability.get(mc.player).ifPresent(cap -> {
            cap.setCurrentTexture(name);
            if (NetworkHandler.isClientConnected() && !ClientOnlyMode.isForced()) {
                NetworkHandler.sendToServer(new C2SRequestSwitchModelPacket(owner.modelId, name));
                return;
            }
            cap.initModelWithTexture(owner.modelId, name);
            ClientOnlySelection.save(owner.modelId, name);
        });
    }
}
