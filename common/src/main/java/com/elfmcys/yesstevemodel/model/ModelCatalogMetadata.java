package com.elfmcys.yesstevemodel.model;

import com.elfmcys.yesstevemodel.model.format.ServerAnimationInfo;
import com.elfmcys.yesstevemodel.model.format.ServerModelData;
import com.elfmcys.yesstevemodel.resource.YSMServerMapper;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;

import java.util.LinkedHashMap;
import java.util.Map;

/** Shared catalog projection. Authorization is supplied by the current repository. */
public final class ModelCatalogMetadata {
    private ModelCatalogMetadata() {}

    public static ServerModelData fromModel(String modelId, RawYsmModel raw, boolean isAuth, boolean customSkin) {
        Map<String, String[]> animations = new LinkedHashMap<>();
        raw.mainEntity.animationFiles.forEach((name, file) -> animations.put(name, file.animations.keySet().toArray(String[]::new)));
        ServerAnimationInfo info = new ServerAnimationInfo(animations, raw.mainEntity.textures.keySet().toArray(String[]::new));
        String[][] projectiles = raw.projectiles.stream()
                .map(entity -> entity.matchIds != null ? entity.matchIds : new String[0]).toArray(String[][]::new);
        String[][] vehicles = raw.vehicles.stream()
                .map(entity -> entity.matchIds != null ? entity.matchIds : new String[0]).toArray(String[][]::new);
        return new ServerModelData(modelId, info, projectiles, vehicles, YSMServerMapper.buildModelInfo(raw), customSkin, isAuth);
    }
}
