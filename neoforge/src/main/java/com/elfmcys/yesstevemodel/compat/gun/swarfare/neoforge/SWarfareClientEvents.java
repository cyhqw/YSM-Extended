package com.elfmcys.yesstevemodel.compat.gun.swarfare.neoforge;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.renderer.RendererManager;
import com.elfmcys.yesstevemodel.client.renderer.FirstPersonRenderContext;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.neoforge.common.NeoForge;
import com.elfmcys.yesstevemodel.compat.gun.swarfare.SWarfareClientBridge;
import com.elfmcys.yesstevemodel.compat.motion.OptionalMotionApi;

public final class SWarfareClientEvents {
    private static boolean registered;
    private SWarfareClientEvents() { }

    public static synchronized void register() {
        if (registered || !SWarfareClientBridge.isLoaded()) return;
        Class<?> eventType = OptionalMotionApi.type("com.atsuishio.superbwarfare.api.event.RenderPlayerArmEvent");
        if (eventType == null || !Event.class.isAssignableFrom(eventType)) return;
        registerTyped(eventType.asSubclass(Event.class));
        registered = true;
    }
    private static <T extends Event> void registerTyped(Class<T> eventType) {
        NeoForge.EVENT_BUS.addListener(eventType, SWarfareClientEvents::renderArm);
    }
    private static void renderArm(Event event) {
        if (GeneralConfig.DISABLE_SELF_MODEL.get() || GeneralConfig.DISABLE_SELF_HANDS.get()) return;
        if (!(event instanceof ICancellableEvent cancel) || cancel.isCanceled()) return;
        if (!(OptionalMotionApi.call(event, "getLocalPlayer") instanceof LocalPlayer player)
                || !(OptionalMotionApi.call(event, "getArm") instanceof HumanoidArm arm)
                || !(OptionalMotionApi.call(event, "getStack") instanceof PoseStack poses)
                || !(OptionalMotionApi.call(event, "getCurrentBuffer") instanceof SubmitNodeCollector nodes)) return;
        // The old immediate-buffer ABI is not a Vulkan draw target. Leave it uncanceled.
        FirstPersonRenderContext.Pass pass = FirstPersonRenderContext.current();
        if (pass == null || pass.player() != player || pass.nodes() != nodes) return;
        PlayerCapability capability = PlayerCapability.get(player).filter(PlayerCapability::isModelActive).orElse(null);
        if (capability == null) return;
        ModelAssembly assembly = capability.getModelAssembly();
        if (assembly == null || assembly.getAnimationBundle() == null || assembly.getAnimationBundle().getArmModel() == null) return;
        var armModel = assembly.getAnimationBundle().getArmModel();
        if (arm == HumanoidArm.LEFT ? !armModel.hasCustomLeftHand : !armModel.hasCustomRightHand) return;
        Object bone = OptionalMotionApi.call(event, "getBone");
        if (bone == null) return;
        float x = (float) OptionalMotionApi.number(OptionalMotionApi.call(bone, "getPivotX"));
        float y = (float) OptionalMotionApi.number(OptionalMotionApi.call(bone, "getPivotY"));
        float z = (float) OptionalMotionApi.number(OptionalMotionApi.call(bone, "getPivotZ"));
        poses.pushPose();
        try {
            poses.translate(arm == HumanoidArm.LEFT ? -0.3375 : 0.3375, 0.1875, 0);
            if (OptionalMotionApi.truth(OptionalMotionApi.call(event, "isUseOldHandRender"))) {
                poses.translate((x - 1) / 16, (y - 2) / 16, z / 16);
            } else {
                poses.translate(x / 16, (y + 7) / 16, z / 16);
                poses.mulPose(Axis.YP.rotationDegrees(180));
                poses.mulPose(Axis.ZP.rotationDegrees(180));
            }
            int light = (int) OptionalMotionApi.number(OptionalMotionApi.call(event, "getPackedLightIn"));
            if (RendererManager.getHandRenderer().renderHandItem(assembly, capability, arm, poses, light, pass)) {
                cancel.setCanceled(true);
            }
        } finally {
            poses.popPose();
        }
    }
}
