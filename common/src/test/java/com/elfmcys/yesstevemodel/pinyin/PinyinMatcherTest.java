package com.elfmcys.yesstevemodel.pinyin;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PinyinMatcherTest {
    private static final String WINE_FOX = "\u9152\u72d0";

    @Test
    void matchesFullPinyinInitialsAndOriginalText() {
        assertTrue(PinyinMatcher.contains(WINE_FOX, "jiuhu"));
        assertTrue(PinyinMatcher.contains(WINE_FOX, "jh"));
        assertTrue(PinyinMatcher.contains(WINE_FOX, WINE_FOX));
        assertTrue(PinyinMatcher.contains(WINE_FOX, "JIUHU"));
        assertFalse(PinyinMatcher.contains(WINE_FOX, "wolf"));
    }

    @Test
    void preservesSourceIndicesAcrossMixedText() {
        String value = "Fox " + WINE_FOX;
        assertEquals(4, PinyinMatcher.indexOf(value, "jiu"));
        assertEquals(4, PinyinMatcher.indexOf(value, "iu"));
        assertEquals(5, PinyinMatcher.indexOf(value, "hu"));
        assertEquals(5, PinyinMatcher.indexOf(value, "h"));
        assertEquals(0, PinyinMatcher.indexOf(value, "FOX"));
    }

    @Test
    void supportsTraditionalCharactersAndUmlautConvention() {
        assertTrue(PinyinMatcher.contains("\u9f8d", "long"));
        assertTrue(PinyinMatcher.contains("\u5973", "nv"));
        assertTrue(PinyinMatcher.contains("\u7eff", "lv"));
    }

    @Test
    void preservesEmptyAndNonChineseSearchBehavior() {
        assertEquals(0, PinyinMatcher.indexOf("", ""));
        assertEquals(0, PinyinMatcher.indexOf(WINE_FOX, ""));
        assertEquals(-1, PinyinMatcher.indexOf("", "x"));
        assertEquals(1, PinyinMatcher.indexOf("Alex", "le"));
        assertEquals(-1, PinyinMatcher.indexOf("Alex", "jiu"));
    }
}
