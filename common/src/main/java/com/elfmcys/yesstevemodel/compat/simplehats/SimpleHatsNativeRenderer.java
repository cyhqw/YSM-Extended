package com.elfmcys.yesstevemodel.compat.simplehats;

import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.client.renderer.state.ItemLayerSnapshot;
import com.elfmcys.yesstevemodel.client.renderer.state.LayerSnapshot;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.util.RenderUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.compat.equipment.EquipmentReflection;

import java.lang.reflect.Method;
import java.util.List;

/** Conditional adapter for the native MultiLoader-26.1.2 API; a 26.2 release ABI is not verified. */
public final class SimpleHatsNativeRenderer {
    private static final Api API = Api.find();

    private SimpleHatsNativeRenderer() { }

    public static boolean extract(AnimatedGeoModel model, LivingEntity entity, ItemStack stack, PoseStack pose,
                                  ItemModelResolver items, List<LayerSnapshot> output) {
        if (stack.isEmpty()) return true;
        boolean preview = ModelPreviewRenderer.isPreview() || ModelPreviewRenderer.isExtraPlayer();
        Minecraft minecraft = Minecraft.getInstance();
        boolean firstPerson = !preview && entity == minecraft.getCameraEntity()
                && minecraft.options.getCameraType().isFirstPerson();
        return extract(API, model, entity, stack, pose, items, output, firstPerson, preview);
    }

    static boolean extract(Api api, AnimatedGeoModel model, LivingEntity entity, ItemStack stack, PoseStack pose,
                           ItemModelResolver items, List<LayerSnapshot> output, boolean firstPerson, boolean preview) {
        if (api == null) {
            EquipmentReflection.reportItemFallback("Simple Hats");
            return false;
        }
        double yOffset;
        try {
            if (firstPerson && (boolean) api.hideFirstPerson.invoke(null)) return true;
            yOffset = (double) api.yOffset.invoke(null);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            EquipmentReflection.report("Simple Hats native config", error);
            EquipmentReflection.reportItemFallback("Simple Hats");
            return false;
        }
        pose.pushPose();
        try {
            if (RenderUtils.prepMatrixForLocator(pose, model.headBones())) return true;
            if (!entity.isInvisible()) {
                applyHatTransform(pose, entity, yOffset);
                ItemStackRenderState item = new ItemStackRenderState();
                // Keep the visibility-filtered stack; the mod's extractor would select equipment again.
                items.updateForLiving(item, stack, ItemDisplayContext.HEAD, entity);
                output.add(new ItemLayerSnapshot(pose.last().pose(), item));
            }
        } finally {
            pose.popPose();
        }
        if (!preview && api.particles != null) {
            try {
                api.particles.invoke(null, entity, stack);
            } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                EquipmentReflection.report("Simple Hats native particle hook", error);
            }
        }
        return true;
    }

    static void applyHatTransform(PoseStack pose, LivingEntity entity, double yOffset) {
        pose.mulPose(Axis.ZP.rotationDegrees(180));
        pose.scale(1.01f, 1.01f, 1.01f);
        pose.translate(0, -yOffset, 0);
        boolean villager = entity.getType() == EntityTypes.VILLAGER;
        boolean villagerShape = villager || entity.getType() == EntityTypes.ZOMBIE_VILLAGER;
        if (entity.isBaby() && !villager) {
            pose.translate(0, .03125f, 0);
            pose.scale(.7f, .7f, .7f);
            pose.translate(0, 1, 0);
        }
        // The YSM head locator already supplies the attachment model's head transform.
        pose.translate(0, -.25f, 0);
        pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.scale(.625f, -.625f, -.625f);
        if (villagerShape) pose.translate(0, .1875f, 0);
    }

    record Api(Method hideFirstPerson, Method yOffset, Method particles) {
        static Api find() {
            if (EquipmentReflection.optionalClass("fonnymunkey.simplehats.common.item.HatItem") == null) return null;
            try {
                // Verified source: SimpleHats 23279728ffa6 (MultiLoader-26.1.2), not a guessed 26.2 ABI.
                Class<?> layer = Class.forName("fonnymunkey.simplehats.client.hat.HatLayer");
                Class<?> state = Class.forName("fonnymunkey.simplehats.client.hat.HatRenderState");
                Class<?> config = Class.forName("fonnymunkey.simplehats.common.init.SimpleHatsConfigAbstract");
                Method extract = layer.getDeclaredMethod("extractRenderState", LivingEntity.class, state);
                Method hide = config.getMethod("forceFirstPersonNoRender");
                Method offset = config.getMethod("hatYOffset");
                if (extract.getReturnType() != void.class || hide.getReturnType() != boolean.class
                        || offset.getReturnType() != double.class
                        || state.getField("itemStackRenderState").getType() != ItemStackRenderState.class
                        || state.getField("hatStack").getType() != ItemStack.class) {
                    throw new NoSuchMethodException("Simple Hats native render-state contract differs");
                }
                Method particles = findParticles(layer);
                return new Api(hide, offset, particles);
            } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                EquipmentReflection.report("Simple Hats conditional native API", error);
                return null;
            }
        }

        private static Method findParticles(Class<?> layer) {
            try {
                Method particles = layer.getDeclaredMethod("spawnParticles", LivingEntity.class, ItemStack.class);
                particles.setAccessible(true);
                return particles;
            } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                EquipmentReflection.report("Simple Hats native particle hook", error);
                return null;
            }
        }
    }
}
