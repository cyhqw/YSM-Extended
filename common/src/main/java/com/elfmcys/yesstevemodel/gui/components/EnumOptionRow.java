package com.elfmcys.yesstevemodel.gui.components;

import com.elfmcys.yesstevemodel.gui.UiIcon;
import com.elfmcys.yesstevemodel.gpu.RoundedRect;
import com.elfmcys.yesstevemodel.gui.Option;
import com.elfmcys.yesstevemodel.gui.OptionRow;
import com.elfmcys.yesstevemodel.gui.WhiteRoundedUi;
import java.util.function.Function;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public class EnumOptionRow<E extends Enum<E>> extends OptionRow<E> {
    private final E[] values;
    private final Function<E, Component> valueLabel;
    private boolean open;
    private float listScroll;

    public EnumOptionRow(int x, int y, int width, int height, Option<E> option, E[] values) {
        this(x, y, width, height, option, values, value -> Component.literal(prettify(value.name())));
    }

    public EnumOptionRow(int x, int y, int width, int height, Option<E> option, E[] values, Function<E, Component> valueLabel) {
        super(x, y, width, height, option);
        this.values = values;
        this.valueLabel = valueLabel;
    }

    @Override
    protected int controlWidth() {
        if (theme.isDefaultConfig()) return Math.clamp(width / 3, 94, 150);
        return Math.clamp(width / 2, 100, 220);
    }

    @Override
    protected void renderControl(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        int cx = controlX();
        int cy = controlY();
        int cw = controlWidth();
        int ch = controlHeight();
        boolean hover = isMouseOverControl(mouseX, mouseY);
        if (theme.isRounded()) {
            int fill = open ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_HOVER) : (hover ? WhiteRoundedUi.color(WhiteRoundedUi.SURFACE_CONTAINER) : WhiteRoundedUi.card());
            int border = open ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : (hover ? WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE_STRONG) : WhiteRoundedUi.color(WhiteRoundedUi.OUTLINE));
            RoundedRect.fill(g, cx, cy, cw, ch, 4.0F, fill);
            RoundedRect.outline(g, cx, cy, cw, ch, 4.0F, open ? 1.3F : 1.0F, border);
        } else if (!theme.isDefaultConfig()) {
            g.fill(cx, cy, cx + cw, cy + ch, hover || open ? theme.selected() : theme.surface());
            g.outline(cx, cy, cw, ch, theme.edge());
        }

        Component text = valueLabel.apply(option.get());
        var font = Minecraft.getInstance().font;
        int arrowX = cx + cw - (theme.isDefaultConfig() ? 6 : 10);
        int arrowColor = theme.isRounded() && open ? WhiteRoundedUi.color(WhiteRoundedUi.PRIMARY) : theme.muted();
        if (theme.isDefaultConfig()) {
            int ink = open || isHovered() ? theme.accent() : theme.ink();
            g.text(font, text, arrowX - 5 - font.width(text), cy + (ch - 8) / 2, ink, true);
            arrowColor = theme.accent();
        } else {
            g.text(font, text, cx + 6, cy + (ch - 8) / 2, theme.ink(), false);
        }
        (open ? UiIcon.CHEVRON_UP : UiIcon.CHEVRON_DOWN).draw(g, arrowX - 2, cy + ch / 2 - 5, 10, arrowColor);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        if (!theme.isDefaultConfig() && !isMouseOverControl(mouseX, mouseY)) return;
        open = !open;
        if (open) {
            int cur = currentIndex();
            int firstVisible = (int) (listScroll / 14);
            if (cur < firstVisible || cur >= firstVisible + 8) {
                listScroll = Math.max(0, Math.min(cur, values.length - 8)) * 14;
            }
        }
    }

    @Override
    public boolean isOverlayOpen() {
        return open;
    }

    @Override
    public void closeOverlay() {
        open = false;
    }

    @Override
    public void renderOverlay(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick, float scrollDisplay, ScreenRectangle frame) {
        if (!open) return;
        int cx = controlX();
        int cw = controlWidth();
        int visible = Math.min(8, values.length);
        int listH = visible * 14 + 2;
        int listX = cx;
        int listY = overlayY(scrollDisplay, listH, frame);
        boolean rounded = theme.isRounded();
        g.nextStratum();
        if (rounded) {
            WhiteRoundedUi.drawCard(g, listX, listY, cw, listH, 6.0F, 2, theme.popup(), theme.edge());
        } else {
            g.fill(listX, listY, listX + cw, listY + listH, theme.popup());
            if (theme.isDefaultConfig()) g.outline(listX, listY, cw, listH, theme.accent());
        }

        int first = firstVisible(visible);
        int current = currentIndex();
        for (int i = 0; i < visible; i++) {
            int idx = first + i;
            if (idx >= values.length) break;
            int itemY = listY + 1 + i * 14;
            boolean hover = mouseX >= listX && mouseX < listX + cw && mouseY >= itemY && mouseY < itemY + 14;
            boolean selected = idx == current;
            if (rounded) {
                if (selected || hover) {
                    RoundedRect.fill(g, listX + 2, itemY + 1, cw - 4, 12.0F, 4.0F,
                            WhiteRoundedUi.color(selected ? WhiteRoundedUi.PRIMARY_CONTAINER : WhiteRoundedUi.SURFACE_HOVER));
                }
                g.text(Minecraft.getInstance().font, valueLabel.apply(values[idx]), listX + 7, itemY + 3,
                        selected ? WhiteRoundedUi.color(WhiteRoundedUi.ON_PRIMARY_CONTAINER) : theme.ink(), false);
            } else {
                g.fill(listX + 1, itemY, listX + cw - 1, itemY + 14, theme.cell(selected, hover));
                int ink = theme.isDefaultConfig() && selected ? theme.accent() : theme.ink();
                g.text(Minecraft.getInstance().font, valueLabel.apply(values[idx]), listX + 6, itemY + 3, ink, theme.isDefaultConfig());
            }
        }

        if (values.length > visible) {
            int trackX = listX + cw - 4;
            int trackTop = listY + 2;
            int trackBot = listY + listH - 2;
            int trackH = trackBot - trackTop;
            int thumbH = Math.max(8, trackH * visible / values.length);
            int thumbY = trackTop + (int) ((trackH - thumbH) * listScroll / Math.max(1, (values.length - visible) * 14));
            if (rounded) {
                RoundedRect.pill(g, trackX, thumbY, 2.0F, thumbH, theme.edge());
            } else {
                g.fill(trackX + 1, trackTop - 1, trackX + 3, trackBot + 1, theme.control());
                g.fill(trackX + 1, thumbY, trackX + 3, thumbY + thumbH, theme.muted());
            }
        }
    }

    @Override
    public boolean overlayMouseClicked(double mouseX, double mouseY, int button, float scrollDisplay, ScreenRectangle frame) {
        if (!open) return false;
        int cx = controlX();
        int cw = controlWidth();
        int visible = Math.min(8, values.length);
        int listH = visible * 14 + 2;
        int listX = cx;
        int listY = overlayY(scrollDisplay, listH, frame);
        if (mouseX < listX || mouseX >= listX + cw || mouseY < listY || mouseY >= listY + listH) return false;
        int first = firstVisible(visible);
        int slot = (int) ((mouseY - listY - 1) / 14);
        int idx = first + slot;
        if (idx >= 0 && idx < values.length) {
            option.setPending(values[idx]);
            open = false;
        }
        return true;
    }

    @Override
    public boolean overlayMouseScrolled(double mouseX, double mouseY, double delta, float scrollDisplay, ScreenRectangle frame) {
        if (!open) return false;
        int cx = controlX();
        int cw = controlWidth();
        int visible = Math.min(8, values.length);
        int listH = visible * 14 + 2;
        int listX = cx;
        int listY = overlayY(scrollDisplay, listH, frame);
        if (mouseX < listX || mouseX >= listX + cw || mouseY < listY || mouseY >= listY + listH) return false;
        int max = Math.max(0, (values.length - visible) * 14);
        listScroll = (float) Math.max(0, Math.min(max, listScroll - delta * 14));
        return true;
    }

    private int firstVisible(int visible) {
        int first = (int) (listScroll / 14);
        return Math.max(0, Math.min(first, Math.max(0, values.length - visible)));
    }

    private static String prettify(String name) {
        String[] parts = name.split("_");
        StringBuilder sb = new StringBuilder(name.length());
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i];
            if (p.isEmpty()) continue;
            if (i > 0) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0)));
            if (p.length() > 1) sb.append(p.substring(1).toLowerCase());
        }
        return sb.toString();
    }

    private int currentIndex() {
        E current = option.get();
        for (int i = 0; i < values.length; i++) {
            if (values[i] == current) return i;
        }
        return 0;
    }
}
