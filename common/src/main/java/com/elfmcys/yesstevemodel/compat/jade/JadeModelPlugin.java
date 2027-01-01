package com.elfmcys.yesstevemodel.compat.jade;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.capability.VehicleCapability;
import com.elfmcys.yesstevemodel.client.entity.GeoEntity;
import com.elfmcys.yesstevemodel.util.FileTypeUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import snownee.jade.api.*;
import snownee.jade.api.config.IPluginConfig;

/** All tooltip data comes from local render state; no server provider or packet is registered. */
@WailaPlugin
public final class JadeModelPlugin implements IWailaPlugin {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(YesSteveModel.MOD_ID, "model_info");

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerEntityComponent(new ModelInfo(), Entity.class);
        registration.markAsClientFeature(ID);
    }

    private static final class ModelInfo implements IEntityComponentProvider {
        @Override
        public void appendTooltip(ITooltip tooltip, EntityAccessor accessor, IPluginConfig config) {
            Entity entity = accessor.getEntity();
            if (entity instanceof Player player) {
                PlayerCapability.get(player).filter(PlayerCapability::isModelActive).ifPresent(model -> append(tooltip, model));
            } else {
                VehicleCapability.find(entity).filter(VehicleCapability::isModelInitialized)
                        .filter(VehicleCapability::isModelReady).ifPresent(model -> append(tooltip, model));
            }
        }

        private static void append(ITooltip tooltip, GeoEntity<?> model) {
            if (!model.isModelReady()) return;
            tooltip.add(Component.translatable("top.yes_steve_model.model_info.id")
                    .append(model.getModelAssembly().getDisplayName(FileTypeUtil.getNameWithoutArchiveExtension(model.getModelId()))), ID);
        }

        @Override
        public ResourceLocation getUid() { return ID; }
    }
}
