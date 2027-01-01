package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.capability.VehicleCapability;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewContext;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewOptions;
import com.elfmcys.yesstevemodel.client.wheel.WheelCamera;
import com.elfmcys.yesstevemodel.compat.iris.IrisCompat;
import com.elfmcys.yesstevemodel.compat.realcamera.RealCameraCompat;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.util.Color;
import com.elfmcys.yesstevemodel.geckolib3.extended.LivingEntityRendererAccessor;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.model.provider.data.EntityModelData;
import com.elfmcys.yesstevemodel.geckolib3.util.EModelRenderCycle;
import com.elfmcys.yesstevemodel.geckolib3.util.IRenderCycle;
import com.elfmcys.yesstevemodel.util.CameraUtil;
import com.mojang.math.Axis;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import com.elfmcys.yesstevemodel.api.client.RenderLivingBridge;
import com.elfmcys.yesstevemodel.compat.firstperson.FirstPersonHeadVisibility;

import java.util.List;

public abstract class GeoReplacedEntityRenderer<TEntity extends LivingEntity, T extends LivingAnimatable<TEntity>> extends LivingEntityRenderer<TEntity, PlayerModel<TEntity>> implements IGeoRenderer<T> {

    public final List<GeoLayerRenderer<T>> layerRenderers = new ObjectArrayList<>();

    public Matrix4f dispatchedMat = new Matrix4f();

    public Matrix4f renderEarlyMat = new Matrix4f();

    public MultiBufferSource rtb;

    private IRenderCycle currentModelRenderCycle = EModelRenderCycle.INITIAL;

    public GeoReplacedEntityRenderer(EntityRendererProvider.Context context) {
        super(context, new PlayerModel(context.bakeLayer(ModelLayers.PLAYER_SLIM), true), 0.5f);
        this.rtb = null;
    }

    public static int packOverlayCoords(LivingEntity entity, float u) {
        return OverlayTexture.pack(OverlayTexture.u(u), OverlayTexture.v(entity.hurtTime > 0 || entity.deathTime > 0));
    }

    @Override
    @NotNull
    public IRenderCycle getCurrentModelRenderCycle() {
        return this.currentModelRenderCycle;
    }

    @Override
    public void setCurrentModelRenderCycle(IRenderCycle cycle) {
        this.currentModelRenderCycle = cycle;
    }

    @Override
    public void renderEarly(T animatable, PoseStack poseStack, float partialTick, MultiBufferSource bufferSource, VertexConsumer buffer, int packedLight, int packedOverlayIn, float red, float green, float blue, float alpha) {
        // 使用 .set 来避免每次渲染创建新的 Matrix4f, 减少 allocation rate
        this.renderEarlyMat.set(poseStack.last().pose());
        IGeoRenderer.super.renderEarly(animatable, poseStack, partialTick, bufferSource, buffer, packedLight, packedOverlayIn, red, green, blue, alpha);
    }

    public void renderEntity(T t, float entityYaw, float partialTick, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        renderEntityWithTexture(t, null, entityYaw, partialTick, poseStack, bufferSource, packedLight);
    }

    public void renderEntityWithTexture(T animatable, @Nullable ResourceLocation textureOverride,
            float entityYaw, float partialTick, PoseStack poses, MultiBufferSource buffers, int light) {
        TEntity entity = animatable.getEntity();
        PreviewOptions preview = PreviewContext.options(entity);
        boolean livePose = preview == null || !preview.overridesPose();
        boolean fireRenderEvents = preview == null && !ModelPreviewRenderer.isPreview() && !ModelPreviewRenderer.isExtraPlayer();
        if (fireRenderEvents && RenderLivingBridge.firePre(entity, this, partialTick, poses, buffers, light)) return;

        boolean world = fireRenderEvents && !IrisCompat.isRenderingShadowPass() && !RealCameraCompat.isVertexCapture(buffers);
        var heldLook = world ? WheelCamera.heldLook(entity, partialTick) : null;
        boolean firstPerson = world && CameraUtil.isFirstPerson(animatable);
        boolean worldPose = world && !firstPerson && heldLook == null && textureOverride == null;
        AnimationEvent<?> event = worldPose ? animatable.processWorldAnimation(partialTick)
                : animatable.processAnimationImpl(partialTick, firstPerson, livePose ? heldLook : data -> {
                    data.lerpBodyRot = preview.bodyYaw();
                    data.rawNetHeadYaw = preview.headYaw() - preview.bodyYaw();
                    data.netHeadYaw = -Mth.clamp(Mth.wrapDegrees(data.rawNetHeadYaw), -85.0f, 85.0f);
                    data.rawHeadPitch = preview.pitch();
                    data.headPitch = -preview.pitch();
                });
        Minecraft client = Minecraft.getInstance();
        if (event != null && client.player != null && animatable.isRenderShapeReady()) {
            EntityModelData data = event.getModelData();
            boolean visible = preview != null || isBodyVisible(entity) && !entity.isInvisibleTo(client.player);
            this.dispatchedMat.set(poses.last().pose());
            setCurrentModelRenderCycle(EModelRenderCycle.INITIAL);
            poses.pushPose();
            try {
                Direction bedOrientation = livePose ? entity.getBedOrientation() : null;
                if (bedOrientation != null && entity.getPose() == Pose.SLEEPING) {
                    float eyeHeight = entity.getEyeHeight(Pose.STANDING) - 0.1f;
                    poses.translate(-bedOrientation.getStepX() * eyeHeight, 0.0f, -bedOrientation.getStepZ() * eyeHeight);
                }
                float scale = entity.getScale();
                poses.scale(scale, scale, scale);
                float yaw = data.lerpBodyRot;
                if (livePose && heldLook == null && entity.onClimbable()) {
                    yaw = entity.getLastClimbablePos().flatMap(pos -> entity.level().getBlockState(pos)
                                    .getOptionalValue(HorizontalDirectionalBlock.FACING))
                            .map(direction -> direction.getOpposite().get2DDataValue() * 90.0f).orElse(yaw);
                }
                setupRotations(entity, poses, data.lerpedAge, yaw, partialTick, scale);
                if (livePose && entity.getVehicle() != null) {
                    VehicleCapability.find(entity.getVehicle()).ifPresent(cap -> {
                        Vector3f offset = cap.getExpressionOffset();
                        if (offset != null) poses.mulPose(new Quaternionf().rotateZYX(offset.z, 0.0f, offset.x).invert());
                    });
                }
                preRenderCallback(entity, poses, partialTick);
                poses.translate(0.0f, 0.01f, 0.0f);
                drawModel(animatable, textureOverride, visible, partialTick, poses, buffers, light, event);
            } finally {
                poses.popPose();
            }
            if (world && visible && !entity.isSpectator()) {
                renderWorldEffects(animatable, partialTick, poses, buffers);
            }
        }
        if (preview == null) {
            ((LivingEntityRendererAccessor) this).tlm$renderNameTag(entity, entityYaw, partialTick, poses, buffers, light);
        }
        if (fireRenderEvents) RenderLivingBridge.firePost(entity, this, partialTick, poses, buffers, light);
    }

    private void drawModel(T animatable, @Nullable ResourceLocation textureOverride, boolean visible, float partialTick,
                           PoseStack poses, MultiBufferSource buffers, int light, AnimationEvent<?> event) {
        TEntity entity = animatable.getEntity();
        AnimatedGeoModel model = animatable.getCurrentModel();
        int textureIndex = textureOverride == null ? animatable.getTextureIndex() : 0;
        boolean translucent = model.getGeoModel().isTranslucentTexture(textureIndex);
        RenderType type = getRenderType(textureOverride == null ? animatable.getTextureLocation() : textureOverride,
                visible, Minecraft.getInstance().shouldEntityAppearGlowing(entity), translucent);
        // Baked UV coverage is only valid for the selected, fully loaded model texture.
        int passTexture = textureOverride == null && translucent && animatable.isModelReady() ? textureIndex : -1;
        int overlay = packOverlayCoords(entity, getHurtOverlayProgress(entity, partialTick));
        boolean renderLayers = !entity.isSpectator() && !PreviewContext.hidesEquipment(entity);
        boolean layersFirst = animatable.isRenderLayersFirst();
        Color color = getRenderColor(animatable, partialTick, poses, buffers, null, light);
        float red = color.getRed() / 255.0f, green = color.getGreen() / 255.0f;
        float blue = color.getBlue() / 255.0f, alpha = color.getAlpha() / 255.0f;
        try (FirstPersonHeadVisibility ignored = FirstPersonHeadVisibility.hide(animatable, model, buffers)) {
            renderWithBone(model, animatable, partialTick, poses, buffers, null, light, overlay, red, green, blue, alpha);
            if (renderLayers && layersFirst) {
                render(animatable, partialTick, poses, buffers, light, event, event.getModelData());
            }
            if (type != null) {
                renderWithBoneAndRenderType(model, animatable, partialTick, type, poses, buffers, passTexture,
                        null, light, overlay, red, green, blue, alpha);
            }
            if (renderLayers && !layersFirst) {
                render(animatable, partialTick, poses, buffers, light, event, event.getModelData());
            }
        }
    }

    /** Visible world effects share the entity's origin, before its name and after the model pose is restored. */
    protected void renderWorldEffects(T animatable, float partialTick, PoseStack poses, MultiBufferSource buffers) {
    }

    public void render(T entity, float partialTick, PoseStack poseStack, MultiBufferSource bufferSource, int packedLightIn, AnimationEvent<?> event, EntityModelData data) {
        for (GeoLayerRenderer<T> layerRenderer : this.layerRenderers) {
            layerRenderer.render(poseStack, bufferSource, packedLightIn, entity, event.getLimbSwing(), event.getLimbSwingAmount(), partialTick, data.lerpedAge, data.rawNetHeadYaw, data.rawHeadPitch);
        }
    }

    public float getHurtOverlayProgress(TEntity entity, float partialTick) {
        return 0.0f;
    }

    public void preRenderCallback(TEntity entity, PoseStack poseStack, float partialTick) {
    }

    @Override
    public void setupRotations(TEntity entity, PoseStack poses, float age, float yaw, float partialTick, float scale) {
        PreviewOptions preview = PreviewContext.options(entity);
        boolean livePose = preview == null || !preview.overridesPose();
        if (livePose && entity.deathTime == 0 && !entity.isAutoSpinAttack()) {
            super.setupRotations(entity, poses, age, yaw, partialTick, scale);
            return;
        }
        // YSM owns the death and spin animations. Keep the base orientation without changing the live entity.
        if (isShaking(entity)) yaw += (float) (Math.cos(entity.tickCount * 3.25) * Math.PI * 0.4);
        if (PreviewContext.pose(entity) == Pose.SLEEPING) {
            Direction bed = livePose ? entity.getBedOrientation() : null;
            poses.mulPose(Axis.YP.rotationDegrees(bed == null ? yaw : 90.0f - bed.toYRot()));
            poses.mulPose(Axis.ZP.rotationDegrees(getFlipDegrees(entity)));
            poses.mulPose(Axis.YP.rotationDegrees(270.0f));
            return;
        }
        poses.mulPose(Axis.YP.rotationDegrees(180.0f - yaw));
        if (isEntityUpsideDown(entity)) {
            poses.translate(0, (entity.getBbHeight() + 0.1f) / scale, 0);
            poses.mulPose(Axis.ZP.rotationDegrees(180.0f));
        }
    }

    @Override
    public boolean shouldShowName(TEntity entity) {
        double d = entity.isDiscrete() ? 32.0d : 64.0d;
        return this.entityRenderDispatcher.distanceToSqr(entity) < d * d && entity == this.entityRenderDispatcher.crosshairPickEntity && entity.hasCustomName() && Minecraft.renderNames();
    }

    public final boolean addLayerRenderer(GeoLayerRenderer<T> layerRenderer) {
        return this.layerRenderers.add(layerRenderer);
    }

    @Override
    public MultiBufferSource getCurrentRTB() {
        return this.rtb;
    }

    @Override
    public void setCurrentRTB(MultiBufferSource bufferSource) {
        this.rtb = bufferSource;
    }
}
