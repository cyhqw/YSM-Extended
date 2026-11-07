package com.elfmcys.yesstevemodel.compat.slashblade;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SlashBladeClientBridgeTest {
    @Test
    void retainsLegacyAnimationNamesAndSelectsAirVariants() {
        assertEquals("slashblade:combo_a4ex", SlashBladeClientBridge.normalizeName("slashblade:combo_a4_ex", true));
        assertEquals("slashblade:judgement_cut_slash_air", SlashBladeClientBridge.normalizeName("slashblade:judgement_cut", false));
        assertEquals("slashblade:judgement_cut_slash_air_just2", SlashBladeClientBridge.normalizeName("slashblade:judgement_cut_slash_just2", false));
        assertEquals("slashblade:judgement_cut", SlashBladeClientBridge.normalizeName("slashblade:judgement_cut", true));
        assertEquals("addon:custom_combo", SlashBladeClientBridge.normalizeName("addon:custom_combo", false));
    }
}
