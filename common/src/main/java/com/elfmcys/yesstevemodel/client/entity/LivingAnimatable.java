package com.elfmcys.yesstevemodel.client.entity;

import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.animation.condition.ConditionManager;
import com.elfmcys.yesstevemodel.client.model.VehicleModelBundle;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.AnimationController;
import com.elfmcys.yesstevemodel.client.animation.molang.MolangEventDispatcher;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.model.ProjectileModelBundle;
import com.elfmcys.yesstevemodel.client.upload.UploadManager;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.Animation;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.BoneAnimation;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.geckolib3.core.processor.IBone;
import com.elfmcys.yesstevemodel.geckolib3.model.provider.data.EntityModelData;
import com.elfmcys.yesstevemodel.client.upload.IResourceLocatable;
import com.elfmcys.yesstevemodel.model.ModelLoadPriority;
import com.mojang.blaze3d.systems.RenderSystem;
import it.unimi.dsi.fastutil.booleans.BooleanArrayList;
import it.unimi.dsi.fastutil.booleans.BooleanList;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector2f;

import java.util.ArrayList;
import java.util.List;

public abstract class LivingAnimatable<T extends LivingEntity> extends GeoEntity<T> {

    /** Requested skin, including a selection that has not finished uploading. */
    public String currentTextureName;

    private final Vector2f armorBoneOffset;

    private boolean needsInit;

    private IValue playerUpdateIValue;

    private final BooleanList updateExpressionArgs;

    private boolean forceDisabled;

    private boolean extraRenderFlag;

    public LivingAnimatable(T t, boolean isActive) {
        super(t, isActive);
        this.armorBoneOffset = new Vector2f();
        this.needsInit = false;
        this.playerUpdateIValue = null;
        this.updateExpressionArgs = new BooleanArrayList(1);
        this.forceDisabled = false;
        this.extraRenderFlag = false;
        this.updateExpressionArgs.size(1);
    }

    @Override
    public void applyHeadTracking(AnimationEvent<? extends AnimatableEntity<T>> event, boolean wasAnimEvaluated) {
        AnimatedGeoModel model = getCurrentModel();
        if (model != null && !model.headBones().isEmpty()) {
            IBone bone = model.headBones().get(model.headBones().size() - 1);
            if (wasAnimEvaluated) {
                this.armorBoneOffset.set(bone.getRotationX(), bone.getRotationY());
            }
            EntityModelData data = event.getModelData();
            bone.setRotationX(this.armorBoneOffset.x + ((float) Math.toRadians(data.headPitch)));
            bone.setRotationY(this.armorBoneOffset.y + ((float) Math.toRadians(data.netHeadYaw)));
        }
    }

    @Override
    public void resetHeadTracking(boolean wasAnimEvaluated) {
        AnimatedGeoModel model = getCurrentModel();
        if (model != null && !model.headBones().isEmpty()) {
            IBone bone = model.headBones().get(model.headBones().size() - 1);
            bone.setRotationX(this.armorBoneOffset.x);
            bone.setRotationY(this.armorBoneOffset.y);
        }
    }

    @Override
    public LivingEntityFrameState<T> createPositionTracker(T t) {
        return new LivingEntityFrameState<>(t);
    }

    @Override
    public LivingEntityFrameState<T> getPositionTracker() {
        return (LivingEntityFrameState) super.getPositionTracker();
    }

    public void setCurrentTexture(String str) {
        this.currentTextureName = str;
        updateCurrentTexture();
    }

    public void initModelWithTexture(String str, String str2) {
        markModelInitialized();
        this.currentTextureName = str2;
        setModelId(str);
        updateCurrentTexture();
    }

    public void setForceDisabled(boolean forceDisabled) {
        this.forceDisabled = forceDisabled;
    }

    public boolean isForceDisabled() {
        return this.forceDisabled;
    }

    public boolean isModelActive() {
        return isModelInitialized() && !this.forceDisabled && isRenderShapeReady();
    }

    @Override
    public void onModelLoaded(ModelAssembly context) {
        super.onModelLoaded(context);
        updateCurrentTexture();
        List<IValue> values = context.getExpressionCache().getEvents().get(MolangEventDispatcher.PLAYER_UPDATE);
        if (values != null) {
            this.playerUpdateIValue = MolangEventDispatcher.createUpdateExpression(values, this.updateExpressionArgs);
        } else {
            this.playerUpdateIValue = null;
        }
    }

    @Override
    public void setCurrentModel(AnimatedGeoModel model) {
        super.setCurrentModel(model);
        if (model != null && !model.headBones().isEmpty()) {
            IBone bone = model.headBones().get(model.headBones().size() - 1);
            this.armorBoneOffset.set(bone.getRotationX(), bone.getRotationY());
        }
    }

    @Override
    public void resetModel() {
        super.resetModel();
        this.currentTextureName = null;
        this.forceDisabled = false;
    }

    @Override
    public void reset() {
        super.reset();
        this.armorBoneOffset.set(0.0f);
        this.extraRenderFlag = false;
        this.needsInit = true;
    }

    @Override
    public void setupAnim(float seekTime, boolean isFirstPerson) {
        super.setupAnim(seekTime, isFirstPerson);
        if (this.needsInit) {
            this.needsInit = false;
            List<IValue> values = getAnimationExpressions(MolangEventDispatcher.PLAYER_INIT);
            if (values != null) {
                executeExpression(MolangEventDispatcher.createInitExpression(values), true, true, null);
            }
        }
        if (this.playerUpdateIValue != null) {
            this.updateExpressionArgs.set(0, isFirstPerson);
            getEvaluationContext().preparePlayerUpdate(this.playerUpdateIValue);
        }
    }

    public ConditionManager getModelConfig() {
        return getModelAssembly().getAnimationBundle().getConditionManager();
    }

    /** The inherited charge supplies the arm pose, while the hold clip supplies the weapon. */
    public boolean usesCustomSpearForCharge(InteractionHand hand) {
        LivingEntity entity = getEntity();
        if (!entity.isUsingItem() || entity.getUsedItemHand() != hand) return false;
        boolean main = hand == InteractionHand.MAIN_HAND;
        ConditionManager conditions = getModelConfig();
        var hold = main ? conditions.getHoldMainhand() : conditions.getHoldOffhand();
        if (!hold.usesCustomSpear(entity, hand)) return false;
        var use = main ? conditions.getUseMainhand() : conditions.getUseOffhand();
        String name = use.doTest(entity, hand);
        if (!name.equals(main ? "use_mainhand:lance" : "use_offhand:lance")) return false;
        Animation charge = getAnimation(name);
        return charge != null && charge.isFromPrimaryAssembly;
    }

    private void updateCurrentTexture() {
        if (getRenderShape() instanceof LivingAnimatable<?>.TexturedModelWrapper wrapper && !wrapper.isDefault) {
            wrapper.selectTexture();
        }
    }

    @Override
    public GeoModel getAnimationProcessor() {
        return getModelAssembly().getAnimationBundle().getMainModel();
    }

    @Override
    @Nullable
    public Animation getAnimation(String str) {
        return getModelAssembly().getAnimationBundle().getMainAnimations().get(str);
    }

    @Override
    public List<BoneAnimation> getAnimationBones(Animation animation) {
        if (!animation.isFromPrimaryAssembly) return animation.boneAnimations;
        InteractionHand hand = switch (animation.animationName) {
            case "use_mainhand:lance" -> InteractionHand.MAIN_HAND;
            case "use_offhand:lance" -> InteractionHand.OFF_HAND;
            default -> null;
        };
        if (hand == null) return animation.boneAnimations;

        var bundle = getModelAssembly().getAnimationBundle();
        BoneAnimation head = bundle.getLanceHeadCorrection();
        boolean customWeapon = usesCustomSpearForCharge(hand);
        if (head == null && !customWeapon) return animation.boneAnimations;

        var tracks = new ArrayList<>(animation.boneAnimations);
        if (head != null) tracks.add(head);
        if (customWeapon) {
            // Keep the hold layer in control of visibility through the first frame after release.
            String locator = hand == InteractionHand.MAIN_HAND ? "RightHandLocator" : "LeftHandLocator";
            tracks.removeIf(bone -> locator.equals(bone.boneName));
        }
        return tracks;
    }

    @Override
    @Nullable
    public AnimationController getAnimationEntries(String str) {
        return getModelAssembly().getAnimationBundle().getAnimationEntries().get(str);
    }

    /** Keep the GUI selection stable while a newly requested skin is uploading. */
    public String getSelectedTextureName() {
        return currentTextureName != null ? currentTextureName : getCurrentTextureName();
    }

    public String getCurrentTextureName() {
        ModelAssembly assembly = getModelAssembly();
        return assembly == null || assembly.getAnimationBundle() == null || assembly.getAnimationBundle().getTextures().isEmpty()
                ? "" : assembly.getAnimationBundle().getTextures().getKeyAt(getTextureIndex());
    }

    @Override
    @NotNull
    public ResourceLocation getTextureLocation() {
        if (isModelReady()) {
            var wrapper = (LivingAnimatable<?>.TexturedModelWrapper) getRenderShape();
            return wrapper.currentTexture.getResourceLocation().orElseGet(ClientModelManager::getDefaultTexture);
        }
        return ClientModelManager.getDefaultTexture();
    }

    @Override
    public int getTextureIndex() {
        return isModelReady() ? ((LivingAnimatable<?>.TexturedModelWrapper) getRenderShape()).displayedIndex : 0;
    }

    @Override
    public float getWidthScale() {
        return getModelAssembly().getModelData().getModelProperties().getWidthScale();
    }

    @Override
    public float getHeightScale() {
        return getModelAssembly().getModelData().getModelProperties().getHeightScale();
    }

    public boolean isRenderLayersFirst() {
        return getModelAssembly().getModelData().getModelProperties().isRenderLayersFirst();
    }

    public boolean isExtraRenderFlag() {
        return this.extraRenderFlag;
    }

    public void setExtraRenderFlag(boolean extraRenderFlag) {
        this.extraRenderFlag = extraRenderFlag;
    }

    public class TexturedModelWrapper extends ModelWrapper {

        public IResourceLocatable currentTexture;

        // Keep the auxiliary textures reachable while this model is worn. Spare skins are requested on selection.
        private final List<IResourceLocatable> auxiliaryTextures;
        private int displayedIndex;
        private int requestedIndex;
        private @Nullable IResourceLocatable pendingTexture;
        private final int textureResolution;

        public TexturedModelWrapper(ModelAssembly modelAssembly, boolean isActive, boolean prewarmEntities, boolean registerImmediately, int textureResolution) {
            super(modelAssembly, isActive);
            this.textureResolution = textureResolution;
            selectTexture();
            if (prewarmEntities && (!modelAssembly.getProjectileModels().isEmpty() || !modelAssembly.getVehicleModels().isEmpty())) {
                this.auxiliaryTextures = new ArrayList<>();
                for (ProjectileModelBundle projectileModelBundle : modelAssembly.getProjectileModels().values()) {
                    this.auxiliaryTextures.add(UploadManager.getOrCreateLocatable(projectileModelBundle.getTexture(), false));
                }
                for (VehicleModelBundle vehicleModelBundle : modelAssembly.getVehicleModels().values()) {
                    this.auxiliaryTextures.add(UploadManager.getOrCreateLocatable(vehicleModelBundle.getTexture(), false));
                }
            } else {
                this.auxiliaryTextures = List.of();
            }
        }

        private void selectTexture() {
            var bundle = context.getAnimationBundle();
            var textures = bundle.getTextures();
            int index = textures.getKeys().indexOf(currentTextureName);
            if (index < 0 && !isDefault) {
                index = 0;
                currentTextureName = textures.getKeyAt(0);
            }
            if (currentTexture != null && requestedIndex == index) return;
            AbstractTexture texture = index < 0 ? bundle.getDefaultTexture() : textures.getValueAt(index);
            var next = UploadManager.getOrCreateLocatableWithSize(texture, false, textureResolution);
            ModelLoadPriority priority = ModelLoadPriority.WORLD;
            if (LivingAnimatable.this instanceof IPreviewAnimatable) priority = ModelLoadPriority.PREVIEW;
            else if (LivingAnimatable.this instanceof CustomPlayerEntity player && player.isLocalPlayerModel()) priority = ModelLoadPriority.CURRENT;
            UploadManager.prioritize(texture, priority.ordinal());

            // Only this assembly's last visible skin and the newest request need strong references.
            requestedIndex = index;
            if (currentTexture == null || currentTexture.getResourceLocation().isEmpty() || next.getResourceLocation().isPresent()) {
                display(next);
            } else {
                pendingTexture = next;
            }
        }

        private void display(IResourceLocatable texture) {
            currentTexture = texture;
            displayedIndex = requestedIndex;
            pendingTexture = null;
        }

        @Override
        public boolean isValid() {
            // MoLang workers also query readiness. Only the render thread commits a completed switch.
            if (pendingTexture != null && RenderSystem.isOnRenderThread() && pendingTexture.getResourceLocation().isPresent()) {
                display(pendingTexture);
            }
            return this.currentTexture.getResourceLocation().isPresent();
        }
    }
}
