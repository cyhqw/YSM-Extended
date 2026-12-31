package com.elfmcys.yesstevemodel.pinyin;

import com.github.promeg.pinyinhelper.Pinyin;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class PinyinMatcher {
    private static final Map<String, Text> cache = new ConcurrentHashMap<>();

    private PinyinMatcher() {
    }

    public static int indexOf(String value, String query) {
        return text(value).indexOfLowerCase(query.toLowerCase(Locale.ROOT));
    }

    public static boolean contains(String value, String query) {
        return indexOf(value, query) >= 0;
    }

    /** A catalog can keep its prepared terms even if another screen fills the shared cache. */
    public static Text text(String value) {
        if (value == null) value = "";
        Text cached = cache.get(value);
        if (cached != null) return cached;
        if (cache.size() >= 4096) cache.clear();
        return cache.computeIfAbsent(value, Text::new);
    }

    public static final class Text {
        private final String value;
        private final String lowerCase;
        private final boolean chinese;
        private volatile Forms forms;

        private Text(String value) {
            this.value = value;
            this.lowerCase = value.toLowerCase(Locale.ENGLISH);
            this.chinese = containsChinese(value);
        }

        public String value() { return value; }

        public int indexOfLowerCase(String query) {
            int direct = lowerCase.indexOf(query);
            if (direct >= 0 || !chinese) return direct;
            Forms phonetic = forms;
            if (phonetic == null) {
                phonetic = build(value);
                forms = phonetic;
            }
            int full = phonetic.full.indexOf(query);
            return full >= 0 ? phonetic.fullSourceIndex[full] : phonetic.initials.indexOf(query);
        }
    }

    private static boolean containsChinese(String value) {
        for (int i = 0; i < value.length(); i++) {
            if (value.charAt(i) >= 0x4E00 && value.charAt(i) <= 0x9FFF) {
                return true;
            }
        }
        return false;
    }

    private static Forms build(String value) {
        StringBuilder full = new StringBuilder();
        StringBuilder initials = new StringBuilder();
        int[] fullIndex = new int[value.length() * 8];
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            String syllable = null;
            if (ch >= 0x4E00 && ch <= 0x9FFF) {
                // TinyPinyin uses the first pronunciation and V for u-umlaut,
                // matching the former search index without its GPL dependency.
                syllable = Pinyin.toPinyin(ch).toLowerCase(Locale.ROOT);
            }
            if (syllable == null || syllable.isEmpty()) {
                syllable = String.valueOf(Character.toLowerCase(ch));
            }
            for (int j = 0; j < syllable.length(); j++) {
                if (full.length() < fullIndex.length) {
                    fullIndex[full.length()] = i;
                    full.append(syllable.charAt(j));
                }
            }
            // Each source character contributes exactly one initial.
            initials.append(syllable.charAt(0));
        }
        return new Forms(full.toString(), initials.toString(), Arrays.copyOf(fullIndex, full.length()));
    }

    private record Forms(String full, String initials, int[] fullSourceIndex) {
    }
}
