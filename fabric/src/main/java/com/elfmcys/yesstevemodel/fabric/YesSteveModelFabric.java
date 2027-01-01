package com.elfmcys.yesstevemodel.fabric;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.config.ConfigCorrector;
import com.elfmcys.yesstevemodel.event.ServerTrackingHooks;
import fuzs.forgeconfigapiport.fabric.api.neoforge.v4.NeoForgeModConfigEvents;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;

public final class YesSteveModelFabric implements ModInitializer {
    @Override public void onInitialize() {
        NeoForgeModConfigEvents.loading(YesSteveModel.MOD_ID).register(ConfigCorrector::onConfigLoaded);
        NeoForgeModConfigEvents.reloading(YesSteveModel.MOD_ID).register(ConfigCorrector::onConfigLoaded);
        YesSteveModel.init();
        EntityTrackingEvents.START_TRACKING.register(ServerTrackingHooks::onStartTracking);
    }
}
