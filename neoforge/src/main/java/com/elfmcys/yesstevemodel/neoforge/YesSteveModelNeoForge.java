package com.elfmcys.yesstevemodel.neoforge;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.config.ConfigCorrector;
import com.elfmcys.yesstevemodel.event.ServerTrackingHooks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.minecraft.server.level.ServerPlayer;
import com.elfmcys.yesstevemodel.api.network.neoforge.YSMChannelImpl;

@Mod(YesSteveModel.MOD_ID)
public final class YesSteveModelNeoForge {
    private static ModContainer modContainer;

    public YesSteveModelNeoForge(IEventBus modBus, ModContainer container) {
        modContainer = container;
        modBus.addListener(ModConfigEvent.Loading.class, event -> ConfigCorrector.onConfigLoaded(event.getConfig()));
        modBus.addListener(ModConfigEvent.Reloading.class, event -> ConfigCorrector.onConfigLoaded(event.getConfig()));
        modBus.addListener(YSMChannelImpl::registerPayloadHandlers);
        NeoForge.EVENT_BUS.addListener(YesSteveModelNeoForge::startTracking);
        YesSteveModel.init();
        if (FMLEnvironment.dist == Dist.CLIENT) {
            YesSteveModelNeoForgeClient.register(modBus);
        }
    }

    private static void startTracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ServerTrackingHooks.onStartTracking(event.getTarget(), player);
        }
    }

    public static ModContainer container() { return modContainer; }
}
