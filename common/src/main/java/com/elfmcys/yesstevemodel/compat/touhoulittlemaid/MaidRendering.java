package com.elfmcys.yesstevemodel.compat.touhoulittlemaid;

import com.elfmcys.yesstevemodel.client.ClientModelManager;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import com.elfmcys.yesstevemodel.compat.equipment.EquipmentReflection;

import java.util.Optional;

import static com.elfmcys.yesstevemodel.compat.reflect.OptionalClientAccess.call;
import static com.elfmcys.yesstevemodel.compat.reflect.OptionalClientAccess.text;

/** Dispatches only after the maid's synchronized model and texture have become locally renderable. */
public final class MaidRendering {
    private static com.elfmcys.yesstevemodel.geckolib3.geo.GeoReplacedEntityRenderer<LivingEntity, MaidClientModel> renderer;

    private MaidRendering() {
    }

    public static Optional<MaidClientModel> model(Entity entity) {
        if (!(entity instanceof LivingEntity living) || entity.level() == null || !entity.level().isClientSide()
                || !MaidClient.isYsmMaid(entity)) return Optional.empty();
        String id = text(call(entity, "getYsmModelId"));
        String texture = text(call(entity, "getYsmModelTexture"));
        if (id.isBlank()) return Optional.empty();
        // Rendering explicitly requests the model; catalog queries remain side-effect free.
        ClientModelManager.requestUsedModel(id, false, null);
        Optional<ModelAssembly> assembly = ClientModelManager.getModelContext(id);
        if (assembly.isEmpty()) return Optional.empty();
        if (texture.isBlank()) texture = assembly.get().getAnimationBundle().getDefaultTextureName();
        if (!assembly.get().getAnimationBundle().getTextures().containsKey(texture)) return Optional.empty();
        try {
            Optional<MaidClientModel> model = MaidCapabilityBridge.get(living).filter(MaidClientModel.class::isInstance).map(MaidClientModel.class::cast);
            if (model.isEmpty()) return Optional.empty();
            MaidClientModel state = model.get();
            if (!id.equals(state.getModelId()) || !texture.equals(state.currentTextureName)
                    || assembly.get() != state.getModelAssembly()) state.initModelWithTexture(id, texture);
            else state.tickModel();
            return state.isModelReady() ? model : Optional.empty();
        } catch (RuntimeException | LinkageError error) {
            EquipmentReflection.report("Touhou Little Maid local model", error);
            return Optional.empty();
        }
    }

    public static EntityRenderer<?> replacement(Entity entity) {
        if (model(entity).isEmpty()) return null;
        return renderer();
    }

    public static com.elfmcys.yesstevemodel.geckolib3.geo.GeoReplacedEntityRenderer<LivingEntity, MaidClientModel> renderer() {
        if (renderer == null) {
            Minecraft client = Minecraft.getInstance();
            EntityRenderDispatcher dispatcher = client.getEntityRenderDispatcher();
            var context = new EntityRendererProvider.Context(dispatcher, client.getItemRenderer(),
                    client.getBlockRenderer(), dispatcher.getItemInHandRenderer(), client.getResourceManager(),
                    client.getEntityModels(), client.font);
            renderer = new MaidClientRenderer(context);
        }
        return renderer;
    }

    public static void resetRenderer() {
        renderer = null;
    }
}
