package com.elfmcys.yesstevemodel.model;

import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;

/** Required inputs for the client model assembler, checked before publishing a catalog entry. */
final class LocalModelValidator {
    private LocalModelValidator() {}

    static void validate(RawYsmModel model) {
        if (model.mainEntity.mainModel == null) {
            throw new IllegalArgumentException("Local model has no player geometry; check files.player.model.main.");
        }
        if (model.mainEntity.textures.isEmpty()) {
            throw new IllegalArgumentException("Local model has no player texture; check files.player.texture.");
        }
        for (var texture : model.mainEntity.textures.values()) {
            if (texture.data == null || texture.data.length == 0 || texture.width <= 0 || texture.height <= 0) {
                throw new IllegalArgumentException("Local model has an invalid player texture: " + texture.name);
            }
        }
    }
}
