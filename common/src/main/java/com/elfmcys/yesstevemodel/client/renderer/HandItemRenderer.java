package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.entity.PlayerGeoEntity;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.compat.iris.IrisCompat;
import com.elfmcys.yesstevemodel.event.api.SpecialPlayerRenderEvent;
import com.elfmcys.yesstevemodel.geckolib3.geo.JavaModelRenderer;
import com.elfmcys.yesstevemodel.geckolib3.geo.PreparedModelMesh;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public class HandItemRenderer {

    private static long displayedFrame;

    private PlayerGeoEntity geoModel;
    private long lastFrame = Long.MIN_VALUE;
    private Level frameLevel;
    private LocalPlayer framePlayer;
    private PlayerCapability frameCapability;
    private ModelAssembly frameAssembly;
    private FrameSnapshot frameSnapshot;
    private boolean shaderBackgroundSubmitted;

    /** Iris may invoke the hand renderer more than once per displayed frame. */
    public static void beginFrame() {
        displayedFrame++;
    }

    public boolean renderHandItem(LocalPlayer player, ModelAssembly assembly, PlayerCapability capability,
            HumanoidArm arm, PoseStack poseStack, MultiBufferSource buffers, int packedLight, float partialTick) {
        FrameSnapshot snapshot = snapshot(player, assembly, capability, packedLight, partialTick);
        if (snapshot == null) return false;
        PreparedModelMesh mesh = arm == HumanoidArm.LEFT ? snapshot.left() : snapshot.right();
        if (mesh == null || mesh.isEmpty()) return false;
        poseStack.pushPose();
        try {
            poseStack.translate(arm == HumanoidArm.LEFT ? 0.25 : -0.25, 1.8, 0.0);
            poseStack.scale(-1.0f, -1.0f, 1.0f);
            JavaModelRenderer.renderPreparedHand(buffers, poseStack.last(), mesh, snapshot.texture());
            return true;
        } finally {
            poseStack.popPose();
        }
    }

    public void renderBackground(LocalPlayer player, ModelAssembly assembly, PlayerCapability capability,
            PoseStack poseStack, MultiBufferSource buffers, int packedLight, float partialTick) {
        FrameSnapshot snapshot = snapshot(player, assembly, capability, packedLight, partialTick);
        if (snapshot == null || snapshot.background() == null || snapshot.background().isEmpty()) return;
        boolean shaderPack = IrisCompat.isShaderPackInUse();
        if (shaderPack && shaderBackgroundSubmitted) return;
        JavaModelRenderer.renderPreparedHand(buffers, poseStack.last(), snapshot.background(), snapshot.texture());
        if (shaderPack) shaderBackgroundSubmitted = true;
    }

    public void retainLevel(@Nullable ClientLevel level) {
        if (level == null || frameLevel != level) clearFrameState();
    }

    private void clearFrameState() {
        // The renderer/context is reusable; only these cached values retain the departed world.
        geoModel = null;
        lastFrame = Long.MIN_VALUE;
        frameLevel = null;
        framePlayer = null;
        frameCapability = null;
        frameAssembly = null;
        frameSnapshot = null;
        shaderBackgroundSubmitted = false;
    }

    @Nullable
    private FrameSnapshot snapshot(LocalPlayer player, ModelAssembly assembly, PlayerCapability capability,
            int packedLight, float partialTick) {
        Level level = player.level();
        if (frameLevel != level) clearFrameState();
        if (lastFrame == displayedFrame && framePlayer == player && frameCapability == capability
                && frameAssembly == assembly) return frameSnapshot;
        lastFrame = displayedFrame;
        frameLevel = level;
        framePlayer = player;
        frameCapability = capability;
        frameAssembly = assembly;
        frameSnapshot = null;
        shaderBackgroundSubmitted = false;
        if (geoModel == null || geoModel.getEntity() != player || geoModel.getPlayerCapability() != capability) {
            geoModel = new PlayerGeoEntity(player, capability);
        }
        boolean previous = ModelPreviewRenderer.isFirstPerson();
        ModelPreviewRenderer.setFirstPersonMode(true);
        try {
            geoModel.tickModel();
            if (geoModel.processAnimationImpl(partialTick, true) == null) return null;
        } finally {
            ModelPreviewRenderer.setFirstPersonMode(previous);
        }
        AnimatedGeoModel model = geoModel.getCurrentModel();
        if (model == null) return null;
        SpecialPlayerRenderEvent event = new SpecialPlayerRenderEvent(player, capability, capability.getModelId());
        if (SpecialPlayerRenderEvent.post(event).isFalse()) return null;
        ResourceLocation override = event.getTextureLocation();
        ResourceLocation texture = override == null ? capability.getTextureLocation() : override;
        if (texture == null) return null;

        var hands = JavaModelRenderer.prepareHands(new PoseStack().last(), model.getGeoModel(), model.getMatrixData(),
                model.getAbsPivotData(), packedLight, OverlayTexture.NO_OVERLAY,
                override == null && capability.isModelReady() ? capability.getTextureIndex() : -1);
        frameSnapshot = new FrameSnapshot(texture, hands.left(), hands.right(), hands.background());
        return frameSnapshot;
    }

    private record FrameSnapshot(ResourceLocation texture, PreparedModelMesh left, PreparedModelMesh right,
            PreparedModelMesh background) {}
}
