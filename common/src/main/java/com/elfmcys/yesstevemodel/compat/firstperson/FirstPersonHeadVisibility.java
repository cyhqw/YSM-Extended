package com.elfmcys.yesstevemodel.compat.firstperson;

import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.processor.IBone;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.util.CameraUtil;
import net.minecraft.client.Minecraft;
import com.elfmcys.yesstevemodel.compat.iris.IrisCompat;
import com.elfmcys.yesstevemodel.compat.realcamera.RealCameraCompat;
import com.elfmcys.yesstevemodel.compat.realcamera.RealCameraCapture;

/** A draw-local override for first-person player body rendering. */
public final class FirstPersonHeadVisibility implements AutoCloseable {
    private static final FirstPersonHeadVisibility UNCHANGED = new FirstPersonHeadVisibility(null);

    private final IBone head;
    private final boolean hidden;
    private final boolean childrenHidden;

    private FirstPersonHeadVisibility(IBone head) {
        this.head = head;
        this.hidden = head != null && head.isHidden();
        this.childrenHidden = head != null && head.childBonesAreHiddenToo();
        if (head != null) head.setHidden(true, true);
    }

    public static boolean shouldHide(AnimatableEntity<?> animatable) {
        // Hand models and preview copies have their own visibility rules.
        if (!(animatable instanceof CustomPlayerEntity playerModel) || !playerModel.isLocalPlayerModel()
                || CameraUtil.isThirdPersonModel(animatable) || ModelPreviewRenderer.isExtraPlayer()
                || ModelPreviewRenderer.isPreview()) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (animatable.getEntity() != minecraft.player || animatable.getEntity() != minecraft.getCameraEntity()
                || IrisCompat.isRenderingShadowPass()) {
            return false;
        }
        // Real Camera collects the complete mesh for UV binding and applies its own
        // depth/texture/UV clipping. Removing the head here would break that process.
        if (RealCameraCapture.isCapturing(animatable.getEntity()) || RealCameraCompat.isActive()) return false;

        // Other body-view mods need not expose FirstPersonAPI. AnimationEvent's
        // first-person flag also describes async/world evaluation, so do not use it here.
        return !com.elfmcys.yesstevemodel.client.wheel.WheelCamera.showingBody() && (minecraft.options.getCameraType().isFirstPerson() || FirstPersonCompat.isFirstPersonActive());
    }

    public static FirstPersonHeadVisibility hide(AnimatableEntity<?> animatable, AnimatedGeoModel model,
                                                 Object captureSource) {
        return hide(animatable, model, RealCameraCompat.isVertexCapture(captureSource));
    }

    public static FirstPersonHeadVisibility hide(AnimatableEntity<?> animatable, AnimatedGeoModel model) {
        return hide(animatable, model, false);
    }

    public static FirstPersonHeadVisibility hide(AnimatableEntity<?> animatable, AnimatedGeoModel model,
                                                 boolean vertexCapture) {
        if (model == null || vertexCapture || !shouldHide(animatable)) return UNCHANGED;
        IBone head = model.allHeadBone();
        if (head == null && !model.headBones().isEmpty()) {
            // headBones is a root-to-locator chain: hiding its ancestors could hide the body.
            head = model.headBones().get(model.headBones().size() - 1);
        }
        return head == null ? UNCHANGED : new FirstPersonHeadVisibility(head);
    }

    @Override
    public void close() {
        if (head != null) head.setHidden(hidden, childrenHidden);
    }
}
