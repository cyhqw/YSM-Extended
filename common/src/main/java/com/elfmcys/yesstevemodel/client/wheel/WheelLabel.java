package com.elfmcys.yesstevemodel.client.wheel;

import net.minecraft.network.chat.Style;
import net.minecraft.client.gui.Font;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import java.util.ArrayList;
import java.util.List;

record WheelLabel(List<FormattedCharSequence> lines, boolean truncated) {
    static String normalize(String name) { return name.replace("\r\n", "\n").replace('\r', '\n'); }

    static WheelLabel fit(Font font, String name, int width, int limit) {
        var wrapped = font.getSplitter().splitLines(Component.literal(normalize(name)), width, Style.EMPTY);
        var visible = new ArrayList<FormattedCharSequence>(Math.min(wrapped.size(), limit));
        boolean truncated = wrapped.size() > limit;
        for (int index = 0; index < Math.min(wrapped.size(), limit); index++) {
            var line = wrapped.get(index);
            if (truncated && index == limit - 1) line = FormattedText.composite(
                    font.substrByWidth(line, Math.max(0, width - font.width("…"))), Component.literal("…"));
            visible.add(Language.getInstance().getVisualOrder(line));
        }
        return new WheelLabel(visible, truncated);
    }
}
