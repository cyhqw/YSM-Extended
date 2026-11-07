package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.entity.PlayerGeoEntity;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.compat.iris.IrisCompat;
import com.elfmcys.yesstevemodel.event.api.SpecialPlayerRenderEvent;
import com.elfmcys.yesstevemodel.geckolib3.geo.LayerTypeConstants;
import com.elfmcys.yesstevemodel.geckolib3.geo.JavaModelRenderer;
import com.elfmcys.yesstevemodel.geckolib3.geo.PreparedModelMesh;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public class HandItemRenderer {

    private PlayerGeoEntity geoModel;
    private long lastFrame = Long.MIN_VALUE;
    private Level frameLevel;
    private LocalPlayer framePlayer;
    private PlayerCapability frameCapability;
    private ModelAssembly frameAssembly;
    private FrameSnapshot frameSnapshot;
    private boolean shaderBackgroundSubmitted;

    public boolean renderHandItem(ModelAssembly assembly, PlayerCapability capability,
            HumanoidArm arm, PoseStack poseStack, int packedLight, FirstPersonRenderContext.Pass pass) {
        FrameSnapshot snapshot = snapshot(pass.player(), assembly, capability, packedLight,
                pass.partialTick(), pass.frame());
        if (snapshot == null) return false;
        PreparedModelMesh mesh = arm == HumanoidArm.LEFT ? snapshot.left() : snapshot.right();
        if (mesh == null || mesh.isEmpty()) return false;
        poseStack.pushPose();
        try {
            poseStack.translate(arm == HumanoidArm.LEFT ? 0.25 : -0.25, 1.8, 0.0);
            poseStack.scale(-1.0f, -1.0f, 1.0f);
            submit(snapshot, mesh, poseStack, pass);
            return true;
        } finally {
            poseStack.popPose();
        }
    }

    public boolean renderBackground(ModelAssembly assembly, PlayerCapability capability,
            PoseStack poseStack, int packedLight, FirstPersonRenderContext.Pass pass) {
        FrameSnapshot snapshot = snapshot(pass.player(), assembly, capability, packedLight,
                pass.partialTick(), pass.frame());
        if (snapshot == null || snapshot.background() == null || snapshot.background().isEmpty()) return false;
        boolean shaderPack = IrisCompat.isShaderPackInUse();
        // Iris submits solid and translucent hands separately; the shared background belongs to the first pass.
        if (shaderPack && shaderBackgroundSubmitted) return false;
        submit(snapshot, snapshot.background(), poseStack, pass);
        if (shaderPack) shaderBackgroundSubmitted = true;
        return true;
    }

    private static void submit(FrameSnapshot snapshot, PreparedModelMesh mesh, PoseStack poses,
            FirstPersonRenderContext.Pass pass) {
        JavaModelRenderer.submitPreparedMesh(pass.nodes().order(0), poses, pass.projection(), mesh,
                CustomEntityTranslucentRenderType.get(snapshot.texture()), false, 0);
    }

    protected PlayerGeoEntity createGeoEntity(LocalPlayer player, PlayerCapability capability) {
        return new PlayerGeoEntity(player, capability);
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
    FrameSnapshot snapshot(LocalPlayer player, ModelAssembly assembly, PlayerCapability capability,
            int packedLight, float partialTick, long frame) {
        Level level = player.level();
        if (frameLevel != level) clearFrameState();
        if (lastFrame == frame && framePlayer == player && frameCapability == capability
                && frameAssembly == assembly) return frameSnapshot;
        lastFrame = frame;
        frameLevel = level;
        framePlayer = player;
        frameCapability = capability;
        frameAssembly = assembly;
        frameSnapshot = null;
        shaderBackgroundSubmitted = false;
        if (geoModel == null || geoModel.getEntity() != player || geoModel.getPlayerCapability() != capability) {
            geoModel = createGeoEntity(player, capability);
        }
        geoModel.tickModel();
        if (geoModel.processAnimationImpl(partialTick, true) == null) return null;
        AnimatedGeoModel model = geoModel.getCurrentModel();
        if (model == null) return null;
        SpecialPlayerRenderEvent event = new SpecialPlayerRenderEvent(player, capability, capability.getModelId());
        if (SpecialPlayerRenderEvent.post(event).isFalse()) return null;
        Identifier texture = event.getTextureLocation() == null ? capability.getTextureLocation() : event.getTextureLocation();
        if (texture == null) return null;

        // Freeze every part together: a second hand/pass must not read reused animation arrays.
        float[] matrices = model.getMatrixData().clone();
        float[] pivots = model.getAbsPivotData().clone();
        var mesh = model.getGeoModel();
        PoseStack identity = new PoseStack();
        PreparedModelMesh left = mesh.hasCustomLeftHand ? prepare(identity, model, matrices, pivots,
                LayerTypeConstants.TYPE_LEFT, packedLight) : null;
        PreparedModelMesh right = mesh.hasCustomRightHand ? prepare(identity, model, matrices, pivots,
                LayerTypeConstants.TYPE_RIGHT, packedLight) : null;
        PreparedModelMesh background = mesh.hasCustomLimbs ? prepare(identity, model, matrices, pivots, 3, packedLight) : null;
        // Tracked pivots feed the next animation update, but are never read by deferred draws.
        System.arraycopy(pivots, 0, model.getAbsPivotData(), 0, pivots.length);
        frameSnapshot = new FrameSnapshot(texture, left, right, background);
        return frameSnapshot;
    }

    private static PreparedModelMesh prepare(PoseStack identity, AnimatedGeoModel model,
            float[] matrices, float[] pivots, int mask, int light) {
        return JavaModelRenderer.prepareMesh(identity.last(), model.getGeoModel(), matrices, pivots,
                mask, light, OverlayTexture.NO_OVERLAY, 1, 1, 1, 1);
    }

    record FrameSnapshot(Identifier texture, PreparedModelMesh left, PreparedModelMesh right,
            PreparedModelMesh background) {}
}
