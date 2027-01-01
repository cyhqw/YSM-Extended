package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.capability.VehicleCapability;
import com.elfmcys.yesstevemodel.client.animation.AnimationTracker;
import com.elfmcys.yesstevemodel.client.entity.IPreviewAnimatable;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.client.entity.PlayerPreviewEntity;
import com.elfmcys.yesstevemodel.client.gui.GalleryThumbnails;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewContext;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewOptions;
import com.elfmcys.yesstevemodel.geckolib3.core.processor.IBone;
import com.elfmcys.yesstevemodel.geckolib3.geo.GeoReplacedEntityRenderer;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.util.RenderUtils;
import com.elfmcys.yesstevemodel.util.AnimatableCacheUtil;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.lwjgl.opengl.GL11;

import java.util.List;
import java.util.function.Consumer;

public final class ModelPreviewRenderer {

    private static boolean isPreviewMode = false;

    private static boolean isExtraPlayerMode = false;

    private static boolean isFirstPersonMode = false;

    public static void setPreviewMode(boolean previewMode) {
        isPreviewMode = previewMode;
    }

    public static boolean isPreview() {
        return isPreviewMode;
    }

    public static void setExtraPlayerMode(boolean extraPlayerMode) {
        isExtraPlayerMode = extraPlayerMode;
    }

    public static boolean isExtraPlayer() {
        return isExtraPlayerMode;
    }

    public static void setFirstPersonMode(boolean firstPersonMode) {
        isFirstPersonMode = firstPersonMode;
    }

    public static boolean isFirstPerson() {
        return isFirstPersonMode;
    }

    public static boolean isFirstPersonOnRenderThread() {
        RenderSystem.assertOnRenderThread();
        return isFirstPersonMode;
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
                double myRidingOffset = passengerVerticalOffset(vehicle, entity);
                if (((entity instanceof Player) && PlayerCapability.get(entity).isPresent())) {
                    myRidingOffset -= 0.5d;
                }
                poseStack.translate(0.0d, myRidingOffset, 0.0d);
            });
        }
    }

    public static <E extends LivingEntity, T extends LivingAnimatable<E>> void renderPlayerPreview(
            GuiGraphics graphics, float x, float y, float scale, float pitch, float yaw, float partialTick,
            T animatable, GeoReplacedEntityRenderer<E, T> renderer) {
        renderEntityPreview(graphics, x, y, scale, pitch, yaw, partialTick, animatable, renderer, false);
    }

    public static <E extends LivingEntity, T extends LivingAnimatable<E>> void renderEntityPreview(
            GuiGraphics graphics, float x, float y, float scale, float pitch, float yaw, float partialTick,
            T animatable, GeoReplacedEntityRenderer<E, T> renderer, boolean renderGround) {
        if (renderer == null || !preparePreview(animatable)) return;
        E entity = animatable.getEntity();
        AnimationTracker tracker = animatable instanceof IPreviewAnimatable preview
                ? preview.getAnimationStateMachine() : null;
        Quaternionf camera = Axis.XP.rotationDegrees(pitch - 10);
        renderPreview(graphics, x, y, scale, 250, camera, false, poses -> {
            poses.translate(0, 0.8, 0);
            poses.mulPose(Axis.ZP.rotationDegrees(180).mul(camera));
            if (tracker != null && tracker.isCurrentAnimation("sleep")) {
                poses.pushPose();
                poses.mulPose(Axis.YP.rotationDegrees(yaw + 180));
                poses.translate(-0.5, 0, 0.5);
                renderBlock(Blocks.RED_BED, poses, graphics.bufferSource());
                poses.popPose();
            }
            if (renderGround) renderGroundPreview(yaw, poses, graphics.bufferSource());
            Pose pose = entity.getPose();
            if (tracker != null) {
                pose = applyAnimationPose(pose, tracker, poses, yaw);
                renderVehicleForAnimation(entity, tracker, poses, graphics.bufferSource(), yaw, partialTick);
            }
            graphics.bufferSource().endBatch();
            PreviewOptions options = new PreviewOptions(-yaw, -yaw, 0, pose, false, LightTexture.FULL_BRIGHT, 180);
            renderModel(animatable, renderer, partialTick, poses, graphics.bufferSource(), options);
        });
    }

    public static <E extends LivingEntity, T extends LivingAnimatable<E>> void renderLivingEntityPreview(
            GuiGraphics graphics, float x, float y, float scale, float partialTick,
            T animatable, GeoReplacedEntityRenderer<E, T> renderer, boolean disablePreviewRotation, boolean hideEquipment) {
        renderGridPreview(graphics, x, y + (disablePreviewRotation ? 5.5f : 0), scale, partialTick,
                animatable, renderer, disablePreviewRotation, hideEquipment);
    }

    public static boolean renderCardPreview(GuiGraphics graphics, int x, int y, int width, int height,
                                            float partialTick, PlayerPreviewEntity preview, boolean disableRotation,
                                            @Nullable GalleryThumbnails thumbnails) {
        if (width <= 0 || height <= 0) return false;
        float scale = 30.0f * Math.min(1.0f, Math.min(width / 50.0f, height / 68.0f));
        float anchorY = y + height - (disableRotation ? 0.5f : 5.0f) * scale / 30.0f;
        graphics.flush();
        graphics.enableScissor(x, y, x + width, y + height);
        RenderTarget target = null;
        boolean ready;
        Minecraft minecraft = Minecraft.getInstance();
        RenderTarget main = minecraft.getMainRenderTarget();
        try {
            if (thumbnails != null) {
                // A moving divider clips the final blit, never the preview saved for a disabled model.
                RenderSystem.disableScissor();
                double guiScale = minecraft.getWindow().getGuiScale();
                target = thumbnails.previewTarget(preview.getModelId(), (int) Math.ceil(width * guiScale),
                        (int) Math.ceil(height * guiScale));
                target.clear(Minecraft.ON_OSX);
                target.bindWrite(false);
                RenderSystem.viewport(-(int) Math.round(x * guiScale), (int) Math.round((y + height) * guiScale) - main.viewHeight,
                        main.viewWidth, main.viewHeight);
            }
            ready = renderGridPreview(graphics, x + width / 2.0f, anchorY, scale, partialTick,
                    preview, RendererManager.getPlayerRenderer(), disableRotation, true);
        } finally {
            if (thumbnails != null) main.bindWrite(true);
            graphics.disableScissor();
        }
        if (target != null && ready) blitCard(graphics, target, x, y, width, height);
        return ready;
    }

    private static void blitCard(GuiGraphics graphics, RenderTarget target, int x, int y, int width, int height) {
        int previousTexture = RenderSystem.getShaderTexture(0);
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        RenderSystem.disableDepthTest();
        try {
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            RenderSystem.setShaderTexture(0, target.getColorTextureId());
            var matrix = graphics.pose().last().pose();
            var vertices = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            vertices.addVertex(matrix, x, y, 0).setUv(0, 1);
            vertices.addVertex(matrix, x, y + height, 0).setUv(0, 0);
            vertices.addVertex(matrix, x + width, y + height, 0).setUv(1, 0);
            vertices.addVertex(matrix, x + width, y, 0).setUv(1, 1);
            BufferUploader.drawWithShader(vertices.buildOrThrow());
        } finally {
            RenderSystem.setShaderTexture(0, previousTexture);
            RenderSystem.enableDepthTest();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
        }
    }

    private static <E extends LivingEntity, T extends LivingAnimatable<E>> boolean renderGridPreview(
            GuiGraphics graphics, float x, float y, float scale, float partialTick,
            T animatable, GeoReplacedEntityRenderer<E, T> renderer, boolean disablePreviewRotation, boolean hideEquipment) {
        if (renderer == null || !preparePreview(animatable)) return false;
        E entity = animatable.getEntity();
        float yaw = disablePreviewRotation ? 180 : 200;
        float headYaw = entity.getVehicle() instanceof LivingEntity vehicle ? vehicle.getYRot() : yaw;
        Quaternionf camera = Axis.XP.rotationDegrees(disablePreviewRotation ? 0 : -10);
        renderPreview(graphics, x, y, scale, 50, camera, false, poses -> {
            poses.mulPose(Axis.ZP.rotationDegrees(180).mul(camera));
            if (headYaw != yaw) poses.mulPose(Axis.YP.rotationDegrees(headYaw - yaw));
            PreviewOptions options = new PreviewOptions(yaw, headYaw, 0, entity.getPose(),
                    hideEquipment, LightTexture.FULL_BRIGHT, yaw);
            renderModel(animatable, renderer, partialTick, poses, graphics.bufferSource(), options);
        });
        // Rendering ticks a card's deferred texture preparation before testing readiness.
        return animatable.isModelReady();
    }

    private static <E extends LivingEntity, T extends LivingAnimatable<E>> void renderModel(
            T animatable, GeoReplacedEntityRenderer<E, T> renderer, float partialTick, PoseStack poses,
            MultiBufferSource buffers, PreviewOptions options) {
        PreviewContext.with(animatable.getEntity(), options, () -> {
            renderer.renderEntity(animatable, 0, partialTick, poses, buffers, options.packedLight());
            return null;
        });
    }

    private static boolean preparePreview(LivingAnimatable<?> animatable) {
        return !(animatable instanceof PlayerPreviewEntity preview) || preview.preparePreviewLevel();
    }

    private static Pose applyAnimationPose(Pose pose, AnimationTracker tracker, PoseStack poses, float yaw) {
        if (tracker.isCurrentAnimation("sleep")) {
            poses.mulPose(Axis.YP.rotationDegrees(yaw - 90));
            poses.translate(0.5, 0.5625, 0);
            pose = Pose.SLEEPING;
        }
        if (tracker.isCurrentAnimation("swim") || tracker.isCurrentAnimation("swim_stand")) pose = Pose.SWIMMING;
        if (tracker.isCurrentAnimation("sneak") || tracker.isCurrentAnimation("sneaking")) pose = Pose.CROUCHING;
        if (tracker.isCurrentAnimation("sit")) poses.translate(0, -0.5, 0);
        if (tracker.isCurrentAnimation("ride")) poses.translate(0, 0.85, 0);
        if (tracker.isCurrentAnimation("ride_pig")) poses.translate(0, 0.3125, 0);
        if (tracker.isCurrentAnimation("boat")) poses.translate(0, -0.45, 0);
        return pose;
    }

    private static void renderBlock(Block block, PoseStack poses, MultiBufferSource buffers) {
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(block.defaultBlockState(), poses, buffers,
                LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
    }

    private static void renderGroundPreview(float yaw, PoseStack poses, MultiBufferSource buffers) {
        poses.pushPose();
        poses.mulPose(Axis.YP.rotationDegrees(yaw));
        poses.translate(-1.5, -1, -2.5);
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                poses.translate(0, 0, 1);
                renderBlock(Blocks.GRASS_BLOCK, poses, buffers);
            }
            poses.translate(1, 0, -3);
        }
        poses.translate(-1, 1, 1);
        renderBlock(Blocks.SHORT_GRASS, poses, buffers);
        poses.translate(0, 0, 1);
        renderBlock(Blocks.RED_TULIP, poses, buffers);
        poses.popPose();
    }

    private static void renderVehicleForAnimation(Entity rider, AnimationTracker tracker, PoseStack poses,
                                                   MultiBufferSource buffers, float yaw, float partialTick) {
        EntityType<?> type;
        if (tracker.isCurrentAnimation("ride")) type = EntityType.HORSE;
        else if (tracker.isCurrentAnimation("ride_pig")) type = EntityType.PIG;
        else if (tracker.isCurrentAnimation("boat")) type = EntityType.BOAT;
        else return;
        var key = EntityType.getKey(type);
        Entity vehicle = AnimatableCacheUtil.ENTITIES_CACHE.getIfPresent(key);
        if (vehicle == null || vehicle.level() != rider.level()) {
            vehicle = type.create(rider.level());
            if (vehicle == null) return;
            AnimatableCacheUtil.ENTITIES_CACHE.put(key, vehicle);
        }
        poses.pushPose();
        poses.mulPose(Axis.YP.rotationDegrees(yaw));
        renderDispatchedEntity(vehicle, passengerVerticalOffset(vehicle, rider), partialTick, poses,
                buffers, new PreviewOptions(0, 0, 0, vehicle.getPose(), false));
        poses.popPose();
    }

    private static double passengerVerticalOffset(Entity vehicle, Entity rider) {
        return vehicle.getY() - vehicle.getPassengerRidingPosition(rider).y
                + rider.getVehicleAttachmentPoint(vehicle).y;
    }

    public static void renderPlayerOverlay(GuiGraphics graphics, LocalPlayer player, double x, double y,
                                           float scale, float yawOffset, int zDepth, float partialTick) {
        float yaw = Mth.lerp(partialTick, player.yBodyRotO, player.yBodyRot) + yawOffset - 180;
        Quaternionf camera = Axis.YP.rotationDegrees(yaw);
        renderPreview(graphics, x + scale * 0.5, y + scale * 2, scale, zDepth, camera, true, poses -> {
            poses.mulPose(Axis.ZP.rotationDegrees(180.1f).mul(camera));
            renderDispatchedEntity(player, 0, partialTick, poses, graphics.bufferSource(), PreviewOptions.livePose());
        });
    }

    private static void renderDispatchedEntity(Entity entity, double y, float partialTick, PoseStack poses,
                                                MultiBufferSource buffers, PreviewOptions options) {
        PreviewContext.with(entity, options, () -> {
            Minecraft.getInstance().getEntityRenderDispatcher().render(entity, 0, y, 0, 0, partialTick,
                    poses, buffers, options.packedLight());
            return null;
        });
    }

    /** Keep the HUD's accumulated layer depth outside the local Z reflection, especially on NeoForge. */
    private static void renderPreview(GuiGraphics graphics, double x, double y, float scale, int depth,
                                      Quaternionf camera, boolean overlay, Consumer<PoseStack> draw) {
        if (!(scale > 0)) return;
        graphics.flush();
        PoseStack poses = new PoseStack();
        poses.last().pose().set(graphics.pose().last().pose());
        poses.translate(x, y, 0);
        poses.last().pose().scale(1, 1, -1);
        poses.translate(0, 0, -depth);
        poses.scale(scale, scale, scale);

        EntityRenderDispatcher dispatcher = Minecraft.getInstance().getEntityRenderDispatcher();
        Quaternionf previousCamera = dispatcher.cameraOrientation();
        boolean previousPreview = isPreviewMode;
        boolean previousOverlay = isExtraPlayerMode;
        boolean previousFirst = isFirstPersonMode;
        isPreviewMode = !overlay;
        isExtraPlayerMode = overlay;
        isFirstPersonMode = false;
        try {
            Lighting.setupForEntityInInventory();
            dispatcher.overrideCameraOrientation(camera.conjugate(new Quaternionf()));
            dispatcher.setRenderShadow(false);
            RenderSystem.runAsFancy(() -> draw.accept(poses));
            graphics.bufferSource().endBatch();
        } finally {
            isPreviewMode = previousPreview;
            isExtraPlayerMode = previousOverlay;
            isFirstPersonMode = previousFirst;
            dispatcher.overrideCameraOrientation(previousCamera);
            dispatcher.setRenderShadow(true);
            Lighting.setupFor3DItems();
        }
    }
}
