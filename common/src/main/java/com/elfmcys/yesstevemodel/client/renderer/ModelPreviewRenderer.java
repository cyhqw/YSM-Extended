package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.capability.VehicleCapability;
import com.elfmcys.yesstevemodel.client.animation.AnimationTracker;
import com.elfmcys.yesstevemodel.client.entity.IPreviewAnimatable;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.client.entity.PlayerPreviewEntity;
import com.elfmcys.yesstevemodel.client.entity.PreviewEntityIds;
import com.elfmcys.yesstevemodel.client.gui.GalleryThumbnails;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewContext;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewOptions;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewSceneRenderState;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewSceneRenderState.BlockEntry;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewSceneRenderState.EntityEntry;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewSceneRenderState.Entry;
import com.elfmcys.yesstevemodel.client.renderer.state.YsmLivingRenderState;
import com.elfmcys.yesstevemodel.geckolib3.core.processor.IBone;
import com.elfmcys.yesstevemodel.geckolib3.geo.GeoEntityRenderer;
import com.elfmcys.yesstevemodel.geckolib3.geo.GeoReplacedEntityRenderer;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.util.RenderUtils;
import com.elfmcys.yesstevemodel.mixin.client.GuiGraphicsExtractorAccessor;
import com.elfmcys.yesstevemodel.util.AnimatableCacheUtil;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.blaze3d.textures.GpuTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

public final class ModelPreviewRenderer {
    private static boolean isPreviewMode;
    private static boolean isExtraPlayerMode;
    private static boolean isFirstPersonMode;

    private ModelPreviewRenderer() {}

    public static void setPreviewMode(boolean previewMode) { isPreviewMode = previewMode; }
    public static boolean isPreview() { return isPreviewMode; }
    public static void setExtraPlayerMode(boolean extraPlayerMode) { isExtraPlayerMode = extraPlayerMode; }
    public static boolean isExtraPlayer() { return isExtraPlayerMode; }
    public static void setFirstPersonMode(boolean firstPersonMode) { isFirstPersonMode = firstPersonMode; }
    public static boolean isFirstPerson() { return isFirstPersonMode; }

    public static boolean isFirstPersonOnRenderThread() {
        RenderSystem.assertOnRenderThread();
        return isFirstPersonMode;
    }

    public static <T> T withModes(boolean preview, boolean extra, boolean first, Supplier<T> action) {
        boolean previousPreview = isPreviewMode;
        boolean previousExtra = isExtraPlayerMode;
        boolean previousFirst = isFirstPersonMode;
        isPreviewMode = preview;
        isExtraPlayerMode = extra;
        isFirstPersonMode = first;
        try {
            return action.get();
        } finally {
            isPreviewMode = previousPreview;
            isExtraPlayerMode = previousExtra;
            isFirstPersonMode = previousFirst;
        }
    }

    public static void renderVehicleModel(Entity entity, PoseStack poseStack, float partialTick) {
        Entity vehicle = entity.getVehicle();
        if (vehicle != null) {
            VehicleCapability.forRendering(vehicle).ifPresent(cap -> {
                int index;
                AnimatedGeoModel model;
                List<IBone> list;
                if (!cap.isModelInitialized() || !cap.isModelReady() || (index = vehicle.getPassengers().indexOf(entity)) < 0 || (model = cap.getCurrentModel()) == null || model.passengerGroupChains().isEmpty() || index >= model.passengerGroupChains().size() || (list = model.passengerGroupChains().get(index)) == null) {
                    return;
                }
                float bodyRotation = CustomVehicleRenderer.getBodyRotation(vehicle, Mth.lerp(partialTick, vehicle.yRotO, vehicle.getYRot()), partialTick);
                poseStack.mulPose(Axis.YP.rotationDegrees(180.0f - bodyRotation));
                RenderUtils.prepMatrixForLocator(poseStack, list);
                poseStack.mulPose(Axis.YN.rotationDegrees(180.0f - bodyRotation));
                double ridingOffset = passengerVerticalOffset(vehicle, entity);
                if (entity instanceof Player && PlayerCapability.get(entity).isPresent()) ridingOffset -= 0.5d;
                poseStack.translate(0.0d, ridingOffset, 0.0d);
            });
        }
    }

    public static <E extends LivingEntity, T extends LivingAnimatable<E>> void renderPlayerPreview(
            GuiGraphicsExtractor graphics, float x, float y, float scale, float pitch, float yaw,
            float partialTick, T animatable, GeoReplacedEntityRenderer<E, T> renderer) {
        renderEntityPreview(graphics, x, y, scale, pitch, yaw, partialTick, animatable, renderer, false);
    }

    public static <E extends LivingEntity, T extends LivingAnimatable<E>> void renderEntityPreview(
            GuiGraphicsExtractor graphics, float x, float y, float scale, float pitch, float yaw,
            float partialTick, T animatable, GeoReplacedEntityRenderer<E, T> renderer, boolean renderGround) {
        withModes(true, false, false, () -> {
            if (!preparePreview(animatable)) return null;
            E entity = animatable.getEntity();
            AnimationTracker tracker = animatable instanceof IPreviewAnimatable preview
                    ? preview.getAnimationStateMachine() : null;
            Matrix4f base = animationPreviewTransform(pitch);
            Matrix4f rider = new Matrix4f(base);
            Pose pose = entity.getPose();
            if (isAnimation(tracker, "sleep")) {
                rider.rotateY(radians(yaw - 90)).translate(.5f, .5625f, 0);
                pose = Pose.SLEEPING;
            }
            if (isAnimation(tracker, "swim") || isAnimation(tracker, "swim_stand")) pose = Pose.SWIMMING;
            if (isAnimation(tracker, "sneak") || isAnimation(tracker, "sneaking")) pose = Pose.CROUCHING;
            if (isAnimation(tracker, "sit")) rider.translate(0, -.5f, 0);
            if (isAnimation(tracker, "ride")) rider.translate(0, .85f, 0);
            if (isAnimation(tracker, "ride_pig")) rider.translate(0, .3125f, 0);
            if (isAnimation(tracker, "boat")) rider.translate(0, -.45f, 0);

            PreviewOptions options = new PreviewOptions(-yaw, -yaw, 0, pose, false,
                    LightCoordsUtil.FULL_BRIGHT, 180);
            List<Entry> entries = new ArrayList<>();
            addAnimationVehicle(entries, tracker, entity, rider, yaw, partialTick);
            if (isAnimation(tracker, "sleep")) {
                addBlock(entries, Blocks.BED.red().defaultBlockState(), new Matrix4f(base)
                        .rotateY(radians(yaw + 180)).translate(-.5f, 0, .5f));
            }
            if (renderGround) addGround(entries, base, yaw);
            YsmLivingRenderState state = renderer.createRenderState();
            renderer.extractAnimatable(animatable, state, partialTick, null, options);
            entries.add(new EntityEntry(state, rider));
            enqueueScene(graphics, entries, x, y, scale, Axis.XP.rotationDegrees(pitch - 10));
            return null;
        });
    }

    public static <E extends LivingEntity, T extends LivingAnimatable<E>> void renderLivingEntityPreview(
            GuiGraphicsExtractor graphics, float x, float y, float scale, float partialTick,
            T animatable, GeoReplacedEntityRenderer<E, T> renderer,
            boolean disablePreviewRotation, boolean hideEquipment) {
        renderGridPreview(graphics, x, y + (disablePreviewRotation ? 5.5f : 0), scale, partialTick,
                animatable, renderer, disablePreviewRotation, hideEquipment, null, null);
    }

    /** Keep the target at the card's full size. The moving gallery divider only clips the final blit. */
    public static boolean renderCardPreview(GuiGraphicsExtractor graphics, int x, int y, int width, int height,
                                            float partialTick, PlayerPreviewEntity preview, boolean disableRotation,
                                            @Nullable GalleryThumbnails thumbnails) {
        if (width <= 0 || height <= 0) return false;
        ScreenRectangle target = new ScreenRectangle(x, y, width, height);
        float scale = 30.0f * Math.min(1.0f, Math.min(width / 50.0f, height / 68.0f));
        float anchorY = y + height - (disableRotation ? 0.5f : 5.0f) * scale / 30.0f;
        return renderGridPreview(graphics, x + width / 2.0f, anchorY, scale, partialTick,
                preview, RendererManager.getPlayerRenderer(), disableRotation, true, target,
                thumbnails == null ? null : thumbnails.previewTarget(preview.getModelId()));
    }

    private static <E extends LivingEntity, T extends LivingAnimatable<E>> boolean renderGridPreview(
            GuiGraphicsExtractor graphics, float x, float y, float scale, float partialTick,
            T animatable, GeoReplacedEntityRenderer<E, T> renderer, boolean disablePreviewRotation,
            boolean hideEquipment, @Nullable ScreenRectangle target, @Nullable Consumer<GpuTexture> capture) {
        return withModes(true, false, false, () -> {
            if (!preparePreview(animatable)) return false;
            E entity = animatable.getEntity();
            float previewYaw = disablePreviewRotation ? 180 : 200;
            float headYaw = previewYaw;
            Matrix4f transform = gridPreviewTransform(disablePreviewRotation);
            if (entity.getVehicle() instanceof LivingEntity vehicle) {
                headYaw = vehicle.getYRot();
                transform.rotateY(radians(headYaw - previewYaw));
            }
            PreviewOptions options = new PreviewOptions(previewYaw, headYaw, 0, entity.getPose(),
                    hideEquipment, LightCoordsUtil.FULL_BRIGHT, previewYaw);
            YsmLivingRenderState state = renderer.createRenderState();
            renderer.extractAnimatable(animatable, state, partialTick, null, options);
            // Extraction ticks the preview and may complete an asynchronous texture switch.
            if (state.layers.isEmpty() && (state.mesh == null || state.mesh.isEmpty())) {
                return animatable.isModelReady();
            }
            enqueueScene(graphics, List.of(new EntityEntry(state, transform)), x, y, scale,
                    Axis.XP.rotationDegrees(disablePreviewRotation ? 0 : -10), target, capture);
            return true;
        });
    }

    public static void renderPlayerOverlay(GuiGraphicsExtractor graphics, LocalPlayer player,
                                           double x, double y, float scale, float yawOffset,
                                           int ignoredZDepth, float partialTick) {
        withModes(false, true, false, () -> {
            float bodyYaw = Mth.lerp(partialTick, player.yBodyRotO, player.yBodyRot);
            EntityRenderState state = createEntityPreview(player, partialTick, PreviewOptions.livePose());
            // Native PIP depth is independent of the HUD's two-dimensional layer placement.
            enqueueScene(graphics, List.of(new EntityEntry(state, paperdollTransform(bodyYaw, yawOffset))),
                    (float) (x + scale * .5), (float) (y + scale * 2), scale,
                    Axis.YP.rotationDegrees(bodyYaw + yawOffset - 180));
            return null;
        });
    }

    public static boolean renderInventoryPreview(GuiGraphicsExtractor graphics,
                                                  int x0, int y0, int x1, int y1, int size,
                                                  float offsetY, float mouseX, float mouseY,
                                                  LivingEntity entity) {
        return withModes(true, false, false, () -> {
            EntityRenderer<? super LivingEntity, ?> selected = Minecraft.getInstance()
                    .getEntityRenderDispatcher().getRenderer(entity);
            if (!(selected instanceof GeoReplacedEntityRenderer<?, ?> renderer)) return false;
            float centerX = (x0 + x1) * .5f;
            float centerY = (y0 + y1) * .5f;
            float yaw = (float) Math.atan((centerX - mouseX) / 40) * 20;
            float pitch = (float) Math.atan((centerY - mouseY) / 40) * 20;
            Quaternionf camera = Axis.XP.rotationDegrees(pitch);
            Quaternionf rotation = Axis.ZP.rotationDegrees(180).mul(camera);
            PreviewOptions options = new PreviewOptions(180 + yaw, 180 + 2 * yaw,
                    entity.getPose() == Pose.FALL_FLYING ? 0 : -pitch, entity.getPose(), false);
            YsmLivingRenderState state = createLivingPreview(entity, renderer, 1, options, true);
            graphics.entity(state, size, new Vector3f(0, state.boundingBoxHeight / 2 + offsetY, 0),
                    rotation, camera, x0, y0, x1, y1);
            return true;
        });
    }

    static Matrix4f animationPreviewTransform(float pitch) {
        return new Matrix4f().translation(0, .8f, 0).rotateZ(radians(180)).rotateX(radians(pitch - 10));
    }

    static Matrix4f gridPreviewTransform(boolean disableRotation) {
        return new Matrix4f().rotateZ(radians(180)).rotateX(radians(disableRotation ? 0 : -10));
    }

    static Matrix4f paperdollTransform(float bodyYaw, float yawOffset) {
        return new Matrix4f().rotateZ(radians(180.1f)).rotateY(radians(bodyYaw + yawOffset - 180));
    }

    private static float radians(float degrees) {
        return (float) Math.toRadians(degrees);
    }

    private static boolean preparePreview(LivingAnimatable<?> animatable) {
        return !(animatable instanceof PlayerPreviewEntity preview) || preview.preparePreviewLevel();
    }

    private static boolean isAnimation(@Nullable AnimationTracker tracker, String name) {
        return tracker != null && tracker.isCurrentAnimation(name);
    }

    private static void addGround(List<Entry> entries, Matrix4f base, float yaw) {
        Matrix4f transform = new Matrix4f(base).rotateY(radians(yaw)).translate(-1.5f, -1, -2.5f);
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                transform.translate(0, 0, 1);
                addBlock(entries, Blocks.GRASS_BLOCK.defaultBlockState(), transform);
            }
            transform.translate(1, 0, -3);
        }
        transform.translate(-1, 1, 1);
        addBlock(entries, Blocks.SHORT_GRASS.defaultBlockState(), transform);
        transform.translate(0, 0, 1);
        addBlock(entries, Blocks.RED_TULIP.defaultBlockState(), transform);
    }

    private static void addBlock(List<Entry> entries, BlockState block, Matrix4f transform) {
        BlockModelRenderState state = new BlockModelRenderState();
        RendererManager.getContext().getBlockModelResolver().update(state, block, BlockDisplayContext.create());
        entries.add(new BlockEntry(state, transform));
    }

    private static void addAnimationVehicle(List<Entry> entries, @Nullable AnimationTracker tracker,
                                            Entity rider, Matrix4f riderTransform, float yaw, float partialTick) {
        EntityType<?> type;
        if (isAnimation(tracker, "ride")) type = EntityTypes.HORSE;
        else if (isAnimation(tracker, "ride_pig")) type = EntityTypes.PIG;
        else if (isAnimation(tracker, "boat")) type = EntityTypes.OAK_BOAT;
        else return;
        var key = EntityType.getKey(type);
        Entity vehicle = AnimatableCacheUtil.ENTITIES_CACHE.getIfPresent(key);
        if (vehicle == null || vehicle.level() != rider.level()) {
            vehicle = type.create(rider.level(), EntitySpawnReason.LOAD);
            if (vehicle == null) return;
            vehicle.setId(PreviewEntityIds.next());
            AnimatableCacheUtil.ENTITIES_CACHE.put(key, vehicle);
        }
        EntityRenderState state = createEntityPreview(vehicle, partialTick,
                new PreviewOptions(0, 0, 0, vehicle.getPose(), false));
        Matrix4f transform = new Matrix4f(riderTransform).rotateY(radians(yaw))
                .translate(0, (float) passengerVerticalOffset(vehicle, rider), 0);
        entries.add(new EntityEntry(state, transform));
    }

    private static double passengerVerticalOffset(Entity vehicle, Entity rider) {
        return vehicle.getY() - vehicle.getPassengerRidingPosition(rider).y
                + rider.getVehicleAttachmentPoint(vehicle).y;
    }

    @SuppressWarnings("unchecked")
    private static <E extends Entity> EntityRenderState createEntityPreview(E entity, float partialTick,
                                                                           PreviewOptions options) {
        EntityRenderer<? super E, ?> selected = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
        if (entity instanceof LivingEntity living && selected instanceof GeoReplacedEntityRenderer<?, ?> renderer) {
            return createLivingPreview(living, renderer, partialTick, options, false);
        }
        if (selected instanceof GeoEntityRenderer<?, ?> renderer) {
            return ((GeoEntityRenderer<E, ?>) renderer).createPreviewState(entity, partialTick, options);
        }
        return PreviewContext.with(entity, options, () -> {
            EntityRenderState state = selected.createRenderState(entity, partialTick);
            state.lightCoords = options.packedLight();
            state.nameTag = null;
            state.scoreText = null;
            state.leashStates = null;
            state.displayFireAnimation = false;
            state.outlineColor = 0;
            state.shadowPieces.clear();
            state.shadowRadius = 0;
            return state;
        });
    }

    @SuppressWarnings("unchecked")
    private static <E extends LivingEntity> YsmLivingRenderState createLivingPreview(
            E entity, GeoReplacedEntityRenderer<?, ?> selected, float partialTick,
            PreviewOptions options, boolean inventory) {
        GeoReplacedEntityRenderer<E, ?> renderer = (GeoReplacedEntityRenderer<E, ?>) selected;
        return inventory ? renderer.createInventoryPreviewState(entity, partialTick, options)
                : renderer.createPreviewState(entity, partialTick, options);
    }

    private static void enqueueScene(GuiGraphicsExtractor graphics, List<? extends Entry> entries,
                                     float anchorX, float anchorY, float scale, Quaternionf camera) {
        enqueueScene(graphics, entries, anchorX, anchorY, scale, camera, null, null);
    }

    private static void enqueueScene(GuiGraphicsExtractor graphics, List<? extends Entry> entries,
                                     float anchorX, float anchorY, float scale, Quaternionf camera,
                                     @Nullable ScreenRectangle target, @Nullable Consumer<GpuTexture> capture) {
        var parameters = graphics.textRenderer().defaultParameters();
        if (!(scale > 0) || parameters.opacity() <= 0 || parameters.pose().determinant() == 0) return;
        ScreenRectangle visible = new ScreenRectangle(0, 0, graphics.guiWidth(), graphics.guiHeight());
        if (parameters.scissor() != null) visible = visible.intersection(parameters.scissor());
        if (visible == null || visible.right() <= visible.left() || visible.bottom() <= visible.top()) return;
        ScreenRectangle local = target == null ? visible.transformMaxBounds(new Matrix3x2f(parameters.pose()).invert()) : target;
        PreviewSceneRenderState scene = new PreviewSceneRenderState(entries,
                local.left(), local.top(), local.right(), local.bottom(), scale, anchorX, anchorY,
                parameters.pose(), parameters.scissor(), camera, capture);
        if (scene.bounds() == null) return;
        ((GuiGraphicsExtractorAccessor) graphics).ysm$getGuiRenderState().addPicturesInPictureState(scene);
    }
}
