package com.elfmcys.yesstevemodel.compat.simplehats;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.compat.equipment.AttachmentModel;
import com.elfmcys.yesstevemodel.compat.equipment.EquipmentReflection;
import com.elfmcys.yesstevemodel.compat.equipment.VisibleEquipment;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;

public final class SimpleHatsIntegration {
    private static final Class<?> HAT = EquipmentReflection.optionalClass("fonnymunkey.simplehats.common.item.HatItem");
    private static final Api API = Api.find();

    private SimpleHatsIntegration() {
    }

    public static boolean isLoaded() {
        return HAT != null && VisibleEquipment.isLoaded();
    }

    public static ItemStack getHatItem(LivingEntity entity) {
        return isLoaded() ? VisibleEquipment.find(entity, null, stack -> HAT.isInstance(stack.getItem())) : ItemStack.EMPTY;
    }

    public static Object createLayer() {
        if (API == null) return null;
        try {
            AttachmentModel model = new AttachmentModel();
            return API.constructor.newInstance(new RenderLayerParent<Player, AttachmentModel>() {
                @Override public AttachmentModel getModel() { return model; }
                @Override public ResourceLocation getTextureLocation(Player entity) { return MissingTextureAtlasSprite.getLocation(); }
            });
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            EquipmentReflection.report("Simple Hats renderer creation", error);
            return null;
        }
    }

    /** Pose is already at the head locator. Official layer retains dye, config, and particle behavior. */
    public static boolean render(Object layer, ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light, Player player,
                                 float swing, float amount, float partialTick, float age, float yaw, float pitch) {
        if (API == null || layer == null) return false;
        pose.pushPose();
        try {
            Minecraft minecraft = Minecraft.getInstance();
            if (player == minecraft.getCameraEntity() && minecraft.options.getCameraType().isFirstPerson()
                    && (boolean) API.hideFirstPerson.invoke(null)) return true;
            pose.mulPose(Axis.ZP.rotationDegrees(180));
            // Supply the already visibility-filtered stack, rather than letting the layer reselect a CAR-hidden hat.
            API.render.invoke(layer, stack, pose, buffers, light, player, swing, amount, partialTick, age, yaw, pitch);
            return true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            EquipmentReflection.report("Simple Hats renderer", error);
            return false;
        } finally {
            pose.popPose();
        }
    }

    private record Api(Constructor<?> constructor, Method render, Method hideFirstPerson) {
        static Api find() {
            if (HAT == null) return null;
            Class<?> layer = EquipmentReflection.optionalClass("fonnymunkey.simplehats.client.hat.HatLayer");
            if (layer == null) return null;
            try {
                // This mod-owned overload retains its name in both published 0.4 Fabric and NeoForge JARs.
                Method render = layer.getDeclaredMethod("render", ItemStack.class, PoseStack.class,
                        MultiBufferSource.class, int.class, LivingEntity.class, float.class, float.class, float.class,
                        float.class, float.class, float.class);
                render.setAccessible(true);
                return new Api(layer.getConstructor(RenderLayerParent.class), render,
                        Class.forName("fonnymunkey.simplehats.common.init.SimpleHatsConfigAbstract").getMethod("forceFirstPersonNoRender"));
            } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                EquipmentReflection.report("Simple Hats 0.4 renderer API", error);
                return null;
            }
        }
    }
}
