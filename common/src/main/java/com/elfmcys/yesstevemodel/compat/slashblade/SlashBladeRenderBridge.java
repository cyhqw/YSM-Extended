package com.elfmcys.yesstevemodel.compat.slashblade;

import com.elfmcys.yesstevemodel.geckolib3.core.processor.IBone;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.util.RenderUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.compat.motion.OptionalMotionApi;

import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;

public final class SlashBladeRenderBridge {
    private static final String RENDER = "mods.flammpfeil.slashblade.client.renderer.util.BladeRenderState";
    private static final String MANAGER = "mods.flammpfeil.slashblade.client.renderer.model.BladeModelManager";
    private static final Class<?>[] RESOURCE_PARAMETER = {ResourceLocation.class};
    private static final Class<?>[] RENDER_PARAMETERS = {
            ItemStack.class,
            OptionalMotionApi.type("mods.flammpfeil.slashblade.client.renderer.model.obj.WavefrontObject"),
            String.class, ResourceLocation.class, PoseStack.class, MultiBufferSource.class, int.class
    };
    private static final ResourceLocation MODEL = ResourceLocation.parse("slashblade:model/blade.obj");
    private static final ResourceLocation TEXTURE = ResourceLocation.parse("slashblade:model/blade.png");
    private SlashBladeRenderBridge() { }

    public static boolean render(LivingEntity entity, AnimatedGeoModel model, PoseStack poses, MultiBufferSource buffers,
                                  int light, ItemStack stack, float partialTick, boolean offhand) {
        Object state = SlashBladeClientBridge.state(stack);
        if (state == null || OptionalMotionApi.type(RENDER) == null) return false;
        Object blade = OptionalMotionApi.call(OptionalMotionApi.callStatic(MANAGER, "getInstance"), "getModel",
                RESOURCE_PARAMETER, resource(OptionalMotionApi.call(state, "getModel"), MODEL));
        if (blade == null) return false;
        ResourceLocation texture = resource(OptionalMotionApi.call(state, "getTexture"), TEXTURE);
        String bladePart = OptionalMotionApi.truth(OptionalMotionApi.call(state, "isBroken")) ? "blade_damaged" : "blade";
        if (!OptionalMotionApi.supportsStatic(RENDER, "renderOverrided", RENDER_PARAMETERS)
                || !OptionalMotionApi.supportsStatic(RENDER, "renderOverridedLuminous", RENDER_PARAMETERS)) return false;
        boolean success;
        if (!offhand && !model.bladeBones().isEmpty() && !model.sheathBones().isEmpty() && !model.leftWaistBones().isEmpty()) {
            success = renderAt(model.leftWaistBones(), poses, () -> {
                waistTransform(poses, 0.025, -0.6);
                return part(stack, blade, bladePart, texture, poses, buffers, light)
                        & part(stack, blade, "sheath", texture, poses, buffers, light);
            });
            success &= renderAt(model.bladeBones(), poses, () -> {
                poses.translate(0, 0.035, 0);
                poses.scale(0.01f, 0.01f, 0.01f);
                poses.mulPose(Axis.YP.rotationDegrees(-90));
                poses.mulPose(Axis.XP.rotationDegrees(180));
                return part(stack, blade, bladePart, texture, poses, buffers, light);
            });
            success &= renderAt(model.sheathBones(), poses, () -> {
                waistTransform(poses, 0.025, -0.6);
                return part(stack, blade, "sheath", texture, poses, buffers, light);
            });
        } else {
            poses.pushPose();
            try {
                List<IBone> waist = offhand ? model.rightWaistBones() : model.leftWaistBones();
                if (waist.isEmpty()) {
                    poses.translate(offhand ? 0.25 : -0.25, 1.25, 0);
                    poses.mulPose(Axis.XP.rotationDegrees(offhand ? 5 : 20));
                } else if (RenderUtils.prepMatrixForLocator(poses, waist)) {
                    return true;
                }
                waistTransform(poses, 0, -0.7);
                success = part(stack, blade, "sheath", texture, poses, buffers, light);
                if (!offhand && entity != null) {
                    double elapsed = entity.level().getGameTime() - OptionalMotionApi.number(OptionalMotionApi.call(state, "getLastActionTime"));
                    if (elapsed >= 0 && elapsed < 5) {
                        poses.translate(0, 0, -71.42857142857143);
                        poses.mulPose(Axis.YP.rotationDegrees(60 + ((float) elapsed + partialTick) * 48));
                        poses.mulPose(Axis.XP.rotationDegrees(90));
                    }
                }
                success &= part(stack, blade, bladePart, texture, poses, buffers, light);
            } finally {
                poses.popPose();
            }
        }
        return success;
    }

    private static boolean renderAt(List<IBone> bones, PoseStack poses, BooleanSupplier draw) {
        poses.pushPose();
        try {
            return RenderUtils.prepMatrixForLocator(poses, bones) || draw.getAsBoolean();
        } finally {
            poses.popPose();
        }
    }
    private static void waistTransform(PoseStack poses, double y, double z) {
        poses.translate(0, y, z);
        poses.scale(0.01f, 0.01f, 0.01f);
        poses.mulPose(Axis.YP.rotationDegrees(-90));
        poses.mulPose(Axis.ZP.rotationDegrees(180));
    }
    private static ResourceLocation resource(Object result, ResourceLocation fallback) {
        return result instanceof Optional<?> optional && optional.orElse(null) instanceof ResourceLocation id ? id : fallback;
    }
    private static boolean part(ItemStack stack, Object model, String part, ResourceLocation texture, PoseStack poses,
                             MultiBufferSource buffers, int light) {
        return OptionalMotionApi.callStaticSucceeded(RENDER, "renderOverrided", RENDER_PARAMETERS, stack, model, part, texture, poses, buffers, light)
                & OptionalMotionApi.callStaticSucceeded(RENDER, "renderOverridedLuminous", RENDER_PARAMETERS, stack, model, part + "_luminous", texture, poses, buffers, light);
    }
    public static void renderOnEntity(LivingEntity entity, AnimatedGeoModel model, PoseStack poses,
                                      MultiBufferSource buffers, int light, ItemStack stack, float partialTick) {
        render(entity, model, poses, buffers, light, stack, partialTick, false);
    }
    public static void renderRightWaist(AnimatedGeoModel model, PoseStack poses, MultiBufferSource buffers, int light, ItemStack stack) {
        render(null, model, poses, buffers, light, stack, 0, true);
    }
}
