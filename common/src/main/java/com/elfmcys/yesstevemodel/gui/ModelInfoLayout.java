package com.elfmcys.yesstevemodel.gui;

import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** All positions are relative to the section, including the mouse targets. */
final class ModelInfoLayout {
    static final int AVATAR = 32;
    static final int GAP = 10;
    static final int MIN_COLUMN = 144;
    static final int INSET = 6;
    static final int BUTTON_HEIGHT = 15;
    static final int BUTTON_PADDING = 17; // label insets and the action glyph
    static final float TITLE_SCALE = 1.5f;
    static final int SUMMARY = -1;

    interface Text {
        int width(String value, boolean bold);
        String ellipsize(String value, int width);
        List<FormattedCharSequence> split(String value, int width, boolean bold);
    }

    enum Ink { DISPLAY, TITLE, BODY, SECONDARY, ROLE }
    enum Kind { OPEN, COPY, EXPAND, COLLAPSE }
    record Action(String label, String value, Kind kind) {}
    record Credit(String name, String role, String comment, List<Action> contacts) {}
    record Card(int x, int y, int width, int height, int index) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + width && my >= y && my < y + height;
        }
    }
    record Line(int x, int y, FormattedCharSequence text, Ink ink) {}
    record Rule(int x, int y, int width, int height) {}
    record Portrait(int x, int y, int index) {}
    record Button(int x, int y, int width, String label, Action action, int index) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + width && my >= y && my < y + BUTTON_HEIGHT;
        }
    }

    final List<Card> cards = new ArrayList<>();
    final List<Line> lines = new ArrayList<>();
    final List<Rule> rules = new ArrayList<>();
    final List<Portrait> portraits = new ArrayList<>();
    final List<Button> buttons = new ArrayList<>();
    final int width;
    final int lineHeight;
    private final Text text;
    private final Set<Integer> expanded;
    private final String more, less;
    int height;

    ModelInfoLayout(int width, int lineHeight, Text text, Set<Integer> expanded, String more, String less) {
        this.width = Math.max(1, width);
        this.lineHeight = lineHeight;
        this.text = text;
        this.expanded = expanded;
        this.more = more;
        this.less = less;
    }

    static int columns(int width) {
        return Math.clamp((width + GAP) / (MIN_COLUMN + GAP), 1, 4);
    }

    Button buttonAt(double x, double y) {
        for (Button button : buttons) if (button.contains(x, y)) return button;
        return null;
    }

    Card cardAt(double x, double y) {
        for (Card card : cards) if (card.contains(x, y)) return card;
        return null;
    }

    void summary(String title, String license, List<Action> links, String tips, boolean hasCredits) {
        int padX = 4;
        int top = 4;
        int inner = Math.max(1, width - 2 * padX);
        boolean hasTitle = !title.isBlank();
        boolean hasLicense = !license.isBlank();

        if (hasTitle) {
            int scaledSpan = Math.max(1, (int) (inner / TITLE_SCALE));
            int displayLineHeight = Math.round(lineHeight * TITLE_SCALE);
            List<FormattedCharSequence> wrapped = wrap(title, scaledSpan, true);
            for (FormattedCharSequence seq : wrapped) {
                lines.add(new Line(padX, top, seq, Ink.DISPLAY));
                top += displayLineHeight;
            }
        }

        if (!tips.isBlank() && !tips.equals(title)) {
            if (hasTitle) top += 3;
            top = details(tips, List.of(), SUMMARY, padX, top, inner, hasCredits, hasTitle ? Ink.SECONDARY : Ink.BODY);
        }

        if (hasLicense) {
            if (top > 4) top += 3;
            top = write(license, padX, top, inner, Ink.SECONDARY);
        }

        if (!links.isEmpty()) {
            if (top > 4) top += 7;
            top = buttons(links, SUMMARY, padX, top, inner);
        }

        if (hasCredits && top > 4) {
            top += 9;
            rules.add(new Rule(padX, top, inner, 1));
            top += 5;
        } else if (top > 4) {
            top += 4;
        }

        height = top;
    }

    void credits(String heading, List<Credit> authors) {
        if (authors.isEmpty()) return;
        int padX = 4;
        int top = 2;
        int inner = Math.max(1, width - 2 * padX);
        int headingW = text.width(heading, true);
        write(heading, padX, top, inner, Ink.TITLE);

        String count = Integer.toString(authors.size());
        int countX = padX + headingW + 6;
        if (countX + text.width(count, false) <= width - padX) {
            write(count, countX, top, Math.max(1, width - padX - countX), Ink.SECONDARY);
        }

        int y = top + lineHeight + 8;
        int maxCols = columns(inner);
        int cols = Math.min(maxCols, authors.size());
        int pad = cols >= 3 ? 5 : INSET;
        int colGap = cols >= 3 ? 8 : GAP;
        int cardW = (inner - (cols - 1) * colGap) / cols;

        for (int first = 0; first < authors.size(); first += cols) {
            int rowBottom = y;
            int rowCount = Math.min(cols, authors.size() - first);
            for (int col = 0; col < rowCount; col++) {
                int index = first + col;
                int cardX = padX + col * (cardW + colGap);
                int thisW = col == cols - 1 ? (padX + inner) - cardX : cardW;
                boolean soloHorizontal = authors.size() == 1 && maxCols > 1;
                int contentEnd = credit(authors.get(index), index, cardX + pad, y + pad,
                        Math.max(1, thisW - 2 * pad), soloHorizontal);
                rowBottom = Math.max(rowBottom, contentEnd + pad);
            }
            int cardHeight = Math.max(AVATAR + 2 * pad, rowBottom - y);
            for (int col = 0; col < rowCount; col++) {
                int index = first + col;
                int cardX = padX + col * (cardW + colGap);
                int thisW = col == cols - 1 ? (padX + inner) - cardX : cardW;
                cards.add(new Card(cardX, y, thisW, cardHeight, index));
            }
            y += cardHeight;
            if (first + cols < authors.size()) {
                rules.add(new Rule(padX, y + 3, inner, 1));
                y += 8;
            }
        }
        height = y + 4;
    }

    private int credit(Credit author, int index, int x, int y, int span, boolean horizontal) {
        portraits.add(new Portrait(x, y, index));
        int identityWidth = horizontal ? Math.min(Math.max(MIN_COLUMN, span * 38 / 100), span - 60) : span;
        int textX = x + AVATAR + 8;
        int textWidth = Math.max(1, identityWidth - AVATAR - 8);
        List<FormattedCharSequence> name = wrap(author.name, textWidth, true);
        List<FormattedCharSequence> role = wrap(author.role, textWidth, false);

        int gap = name.isEmpty() || role.isEmpty() ? 0 : 2;
        int textHeight = (name.size() + role.size()) * lineHeight + gap;
        int nameY = y + Math.max(0, (AVATAR - textHeight) / 2);
        int roleY = write(name, textX, nameY, Ink.TITLE) + gap;
        int identityTextEnd = write(role, textX, roleY, Ink.ROLE);

        int end = Math.max(y + AVATAR, identityTextEnd);
        if (author.comment.isBlank() && author.contacts.isEmpty()) return end;

        if (horizontal) {
            int dividerX = x + identityWidth + 4;
            rules.add(new Rule(dividerX, y + 2, 1, Math.max(AVATAR - 4, end - y - 4)));
            int detailX = dividerX + 10;
            int detailSpan = Math.max(1, x + span - detailX);
            return Math.max(end, details(author.comment, author.contacts, index, detailX, y + 1, detailSpan, true, Ink.SECONDARY));
        }

        int detailY = end + 6;
        return Math.max(end, details(author.comment, author.contacts, index, x, detailY, span, true, Ink.SECONDARY));
    }

    private int details(String comment, List<Action> contacts, int index, int x, int y, int span, boolean foldable, Ink ink) {
        List<FormattedCharSequence> wrapped = wrap(comment, span, false);
        if (foldable && wrapped.size() > 2) {
            boolean open = expanded.contains(index);
            // Reserve the same width in either state so the control stays under the pointer.
            int w = Math.min(span / 3, Math.max(text.width(more, false), text.width(less, false)) + BUTTON_PADDING);
            Action toggle = new Action(open ? less : more, "", open ? Kind.COLLAPSE : Kind.EXPAND);
            wrapped = wrap(comment, Math.max(1, span - w - 4), false);
            addButton(x + span - w, y + Math.max(0, 2 * lineHeight - BUTTON_HEIGHT), w, toggle, index);
            if (!open) wrapped = wrapped.subList(0, Math.min(2, wrapped.size()));
        }
        int bottom = write(wrapped, x, y, ink);
        if (!wrapped.isEmpty() && !contacts.isEmpty()) bottom += 5;
        return buttons(contacts, index, x, bottom, span);
    }

    private int buttonWidth(Action action, int span) {
        return Math.min(span, text.width(action.label, false) + BUTTON_PADDING);
    }

    private int buttons(List<Action> actions, int index, int x, int y, int span) {
        int next = x;
        for (Action action : actions) {
            int w = buttonWidth(action, span);
            if (next > x && next + w > x + span) {
                next = x;
                y += BUTTON_HEIGHT + 4;
            }
            addButton(next, y, w, action, index);
            next += w + 5;
        }
        return actions.isEmpty() ? y : y + BUTTON_HEIGHT;
    }

    private void addButton(int x, int y, int width, Action action, int index) {
        int available = Math.max(0, width - BUTTON_PADDING);
        String label = action.label;
        if (text.width(label, false) > available) label = text.ellipsize(label, available);
        buttons.add(new Button(x, y, width, label, action, index));
    }

    private List<FormattedCharSequence> wrap(String value, int span, boolean bold) {
        return value.isBlank() ? List.of() : text.split(value, span, bold);
    }

    private int write(String value, int x, int y, int span, Ink ink) {
        return write(wrap(value, span, ink == Ink.TITLE), x, y, ink);
    }

    private int write(List<FormattedCharSequence> wrapped, int x, int y, Ink ink) {
        for (FormattedCharSequence line : wrapped) {
            lines.add(new Line(x, y, line, ink));
            y += lineHeight;
        }
        return y;
    }
}
