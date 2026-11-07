package com.elfmcys.yesstevemodel.resource;

import com.elfmcys.yesstevemodel.resource.models.MainModelInfo;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ServerMetadataTest {
    @Test
    void serverMetadataPreservesSelectionAndAuthorizationWithoutDecodingRenderResources() {
        RawYsmModel raw = new RawYsmModel();
        raw.metadata.name = "Server model";
        raw.properties.sha256 = "0123456789abcdef".repeat(4);
        raw.properties.defaultTexture = "blue";
        raw.properties.isFree = false;
        raw.properties.extraAnimations.put("wave", "greeting");
        raw.footer.version = 32;
        RawYsmModel.RawTexture invalidTexture = new RawYsmModel.RawTexture();
        invalidTexture.data = new byte[]{0, 1, 2};
        raw.mainEntity.textures.put("blue", invalidTexture);
        RawYsmModel.RawLanguageFile language = new RawYsmModel.RawLanguageFile("", new java.util.LinkedHashMap<>());
        language.data.put("model.title", "Server model");
        raw.languageFiles.put("en_us", language);

        var info = YSMServerMapper.buildModelInfo(raw, new MainModelInfo(3, 4, 24));
        assertEquals("blue", info.getModelProperties().getDefaultTexture());
        assertFalse(info.getModelProperties().isFree());
        assertEquals(raw.properties.sha256, info.getModelHash());
        assertEquals(32, info.getFormatVersion());
        assertEquals(24, info.getMainModelInfo().faces());
        assertEquals(Map.of("model.title", "Server model"), info.getTranslations().get("en_us"));
        language.data.clear();
        assertEquals("Server model", info.getTranslations().get("en_us").get("model.title"));
    }
}
