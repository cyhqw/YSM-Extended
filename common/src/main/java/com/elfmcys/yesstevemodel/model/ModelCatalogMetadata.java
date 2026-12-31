package com.elfmcys.yesstevemodel.model;

import com.elfmcys.yesstevemodel.model.cache.ModelMetadataSnapshot;
import com.elfmcys.yesstevemodel.model.format.ServerAnimationInfo;
import com.elfmcys.yesstevemodel.model.format.ServerModelData;
import com.elfmcys.yesstevemodel.model.format.ServerModelInfo;
import com.elfmcys.yesstevemodel.resource.YSMServerMapper;
import com.elfmcys.yesstevemodel.resource.models.MainModelInfo;
import com.elfmcys.yesstevemodel.resource.pojo.RawYsmModel;

import java.util.LinkedHashMap;
import java.util.Map;

/** Shared catalog projection. Authorization is supplied by the current repository. */
public class ModelCatalogMetadata extends ModelMetadataSnapshot {
    boolean auth;
    boolean customSkinModel;
    transient ServerModelData restored;
    Map<String, String[]> animations;
    String[] textures;
    String[][] projectiles;
    String[][] vehicles;

    public static ServerModelData fromModel(String modelId, RawYsmModel raw, boolean isAuth, boolean customSkin) {
        return new ModelCatalogMetadata().describe(modelId, raw, isAuth, customSkin);
    }

    void describe(String id, RawYsmModel raw, boolean isAuth) {
        describe(id, raw, isAuth, "misc/2_steve".equals(id) || "misc/1_alex".equals(id));
    }

    private ServerModelData describe(String id, RawYsmModel raw, boolean isAuth, boolean customSkin) {
        auth = isAuth;
        customSkinModel = customSkin;
        ModelMetadataSnapshot.captureInto(raw, this);
        animations = new LinkedHashMap<>();
        raw.mainEntity.animationFiles.forEach((name, file) -> animations.put(name, file.animations.keySet().toArray(String[]::new)));
        textures = raw.mainEntity.textures.keySet().toArray(String[]::new);
        projectiles = raw.projectiles.stream()
                .map(entity -> entity.matchIds != null ? entity.matchIds : new String[0]).toArray(String[][]::new);
        vehicles = raw.vehicles.stream()
                .map(entity -> entity.matchIds != null ? entity.matchIds : new String[0]).toArray(String[][]::new);
        restored = modelData(id, YSMServerMapper.buildModelInfo(metadata, properties, footer, translations,
                new MainModelInfo(bones, cubes, faces)));
        return restored;
    }

    ServerModelData modelData(String id, ServerModelInfo info) {
        var names = new ServerAnimationInfo(animations == null ? Map.of() : animations, textures == null ? new String[0] : textures);
        return new ServerModelData(id, names, projectiles, vehicles, info, customSkinModel, auth);
    }
}
