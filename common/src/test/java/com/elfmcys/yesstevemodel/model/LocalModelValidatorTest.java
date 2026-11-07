package com.elfmcys.yesstevemodel.model;

import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LocalModelValidatorTest {
    @Test
    void missingRequiredGeometryIsRejectedBeforeTheCatalogCanExposeIt() {
        RawYsmModel model = validModel();
        model.mainEntity.mainModel = null;
        assertThrows(IllegalArgumentException.class, () -> LocalModelValidator.validate(model));
    }

    @Test
    void deletingTheLastTextureRejectsTheReplacementInsteadOfLeavingItPermanentlyLoading() {
        RawYsmModel model = validModel();
        model.mainEntity.textures.clear();
        assertThrows(IllegalArgumentException.class, () -> LocalModelValidator.validate(model));
    }

    @Test
    void emptyOrInvalidTextureDataIsRejected() {
        RawYsmModel model = validModel();
        model.mainEntity.textures.get("skin").data = new byte[0];
        assertThrows(IllegalArgumentException.class, () -> LocalModelValidator.validate(model));
        model.mainEntity.textures.get("skin").data = new byte[]{1};
        model.mainEntity.textures.get("skin").width = 0;
        assertThrows(IllegalArgumentException.class, () -> LocalModelValidator.validate(model));
    }

    @Test
    void optionalArmGeometryAndEmptyBoneListsRemainSupported() {
        RawYsmModel model = validModel();
        assertNull(model.mainEntity.armModel);
        assertTrue(model.mainEntity.mainModel.bones.isEmpty());
        assertDoesNotThrow(() -> LocalModelValidator.validate(model));
    }

    private RawYsmModel validModel() {
        RawYsmModel model = new RawYsmModel();
        model.mainEntity.mainModel = new RawYsmModel.RawGeometry();
        RawYsmModel.RawTexture texture = new RawYsmModel.RawTexture();
        texture.name = "skin";
        texture.data = new byte[]{1};
        texture.width = 1;
        texture.height = 1;
        model.mainEntity.textures.put("skin", texture);
        return model;
    }
}
