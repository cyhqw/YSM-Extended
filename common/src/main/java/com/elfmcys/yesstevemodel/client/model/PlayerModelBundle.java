package com.elfmcys.yesstevemodel.client.model;

import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.BoneAnimation;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.TransitionKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.Vector3v;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoBone;
import com.elfmcys.yesstevemodel.client.animation.condition.ConditionManager;
import com.elfmcys.yesstevemodel.client.animation.condition.ArmorConditions;
import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.elfmcys.yesstevemodel.geckolib3.core.controller.controllers.FirstPersonArmAnimationController;
import com.elfmcys.yesstevemodel.geckolib3.core.controller.controllers.PlayerAnimationController;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.AnimationController;
import com.elfmcys.yesstevemodel.compat.touhoulittlemaid.TouhouLittleMaidCompat;
import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.client.entity.PlayerGeoEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.Animation;
import com.elfmcys.yesstevemodel.util.data.OrderedStringMap;
import it.unimi.dsi.fastutil.objects.Object2ReferenceMap;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

public class PlayerModelBundle {

    private final GeoModel mainModel;

    private final GeoModel armModel;

    private final Object2ReferenceMap<String, Animation> mainAnimations;

    private final Object2ReferenceMap<String, Animation> armAnimations;

    private final ConditionManager conditionManager;

    private final ArmorConditions modelProcessor;

    private final Object2ReferenceMap<String, AnimationController> animationEntries;

    private final OrderedStringMap<String, ? extends OuterFileTexture> textures;

    private final String defaultTextureName;

    private final OuterFileTexture defaultTexture;

    private final Consumer<CustomPlayerEntity> playerControllerInstaller;

    private final Consumer<PlayerGeoEntity> armControllerInstaller;

    private final Object maidControllerInstaller;

    private final boolean fallFlyingPitchHandledByAnimation;

    @Nullable
    private final BoneAnimation lanceHeadCorrection;

    @Nullable
    public BoneAnimation getLanceHeadCorrection() { return lanceHeadCorrection; }

    // Some rigs counter-rotate a child of Head on the same keys as UpperBody. The inherited
    // charge replaces both UpperBody and Head, so blend that extra rotation out with them.
    @Nullable
    private static BoneAnimation lanceHeadCorrection(GeoModel model, Animation run) {
        if (run == null || run.isFromPrimaryAssembly || model.bakedBones == null) return null;
        BoneAnimation torso = null;
        for (BoneAnimation track : run.boneAnimations) {
            if (track.rotationKeyFrames.isEmpty()) continue;
            if (track.boneName.equals("Head")) return null;
            if (track.boneName.equals("UpperBody")) torso = track;
        }
        if (torso == null || torso.rotationKeyFrames.size() < 2) return null;
        for (BoneAnimation track : run.boneAnimations) {
            if (!track.boneName.endsWith("Head") || !sameRotationTimes(torso, track)) continue;
            for (var bone : model.bakedBones) {
                if (!bone.name.equals(track.boneName)) continue;
                for (int i = bone.parentIdx; i >= 0; i = model.bakedBones.get(i).parentIdx) {
                    var parent = model.bakedBones.get(i);
                    if (!parent.name.equals("Head")) continue;
                    if (parent.pivotX != bone.pivotX || parent.pivotY != bone.pivotY || parent.pivotZ != bone.pivotZ) break;
                    var zero = Vector3v.constant(0, 0, 0);
                    return new BoneAnimation(bone.name, List.of(new TransitionKeyFrame(0, zero, zero)), List.of(), List.of());
                }
            }
        }
        return null;
    }

    private static boolean sameRotationTimes(BoneAnimation first, BoneAnimation second) {
        if (first.rotationKeyFrames.size() != second.rotationKeyFrames.size()) return false;
        for (int i = 0; i < first.rotationKeyFrames.size(); i++) {
            if (first.rotationKeyFrames.get(i).endTick != second.rotationKeyFrames.get(i).endTick) return false;
        }
        return true;
    }

    public boolean isFallFlyingPitchHandledByAnimation() { return this.fallFlyingPitchHandledByAnimation; }

    /** The host currently loads authored YSM bundles. */
    public boolean isImportedPlayerModel() { return false; }

    private static boolean detectsFallFlyingRootRotation(GeoModel model, Object2ReferenceMap<String, Animation> animations) {
        Animation animation = animations.get("elytra_fly");
        if (animation == null || animation.isEmpty()) {
            return false;
        }
        for (BoneAnimation boneAnimation : animation.boneAnimations) {
            if (boneAnimation.rotationKeyFrames.isEmpty()) {
                continue;
            }
            for (GeoBone bone : model.bones) {
                if (bone.getName().equals(boneAnimation.boneName)
                        && (bone.parentIdx < 0 || bone.parentName == null || bone.parentName.isEmpty())) {
                    return true;
                }
            }
        }
        return false;
    }

    public PlayerModelBundle(GeoModel mainModel,
                             GeoModel armModel,
                             Object2ReferenceMap<String, Animation> mainAnimations,
                             Object2ReferenceMap<String, Animation> armAnimations,
                             ConditionManager conditionManager,
                             ArmorConditions modelProcessor,
                             Object2ReferenceMap<String, AnimationController> animationEntries,
                             OrderedStringMap<String, ? extends OuterFileTexture> textures,
                             String defaultTextureName, OuterFileTexture defaultTexture, ModelResourceBundle modelResourceBundle) {
        this.mainModel = mainModel;
        this.fallFlyingPitchHandledByAnimation = detectsFallFlyingRootRotation(mainModel, mainAnimations);
        this.lanceHeadCorrection = lanceHeadCorrection(mainModel, mainAnimations.get("run"));
        this.armModel = armModel;
        this.mainAnimations = mainAnimations;
        this.armAnimations = armAnimations;
        this.conditionManager = conditionManager;
        this.animationEntries = animationEntries;
        this.modelProcessor = modelProcessor;
        this.textures = textures;
        this.defaultTextureName = defaultTextureName;
        this.defaultTexture = defaultTexture;
        this.playerControllerInstaller = PlayerAnimationController.buildControllers(this, modelResourceBundle);
        this.armControllerInstaller = FirstPersonArmAnimationController.buildControllers(this, modelResourceBundle);
        this.maidControllerInstaller = TouhouLittleMaidCompat.buildControllers(this, modelResourceBundle);
    }

    public GeoModel getMainModel() {
        return this.mainModel;
    }

    public GeoModel getArmModel() {
        return this.armModel;
    }

    public Object2ReferenceMap<String, Animation> getMainAnimations() {
        return this.mainAnimations;
    }

    public Object2ReferenceMap<String, Animation> getArmAnimations() {
        return this.armAnimations;
    }

    public ConditionManager getConditionManager() {
        return this.conditionManager;
    }

    public ArmorConditions getModelProcessor() {
        return this.modelProcessor;
    }

    public Object2ReferenceMap<String, AnimationController> getAnimationEntries() { // 动画控制器
        return this.animationEntries;
    }

    public OrderedStringMap<String, ? extends OuterFileTexture> getTextures() {
        return this.textures;
    }

    public String getDefaultTextureName() {
        return this.defaultTextureName;
    }

    public OuterFileTexture getDefaultTexture() {
        return this.defaultTexture;
    }

    public Consumer<CustomPlayerEntity> getPlayerControllerInstaller() {
        return this.playerControllerInstaller;
    }

    public Consumer<PlayerGeoEntity> getArmControllerInstaller() {
        return this.armControllerInstaller;
    }

    public Object getMaidControllerInstaller() {
        return this.maidControllerInstaller;
    }
}
