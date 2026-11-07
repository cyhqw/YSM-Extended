package com.elfmcys.yesstevemodel.fabric.client;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.capability.fabric.ClientStateStore;
import com.elfmcys.yesstevemodel.client.command.ClientCommands;
import com.elfmcys.yesstevemodel.client.renderer.AnimationDebugOverlay;
import com.elfmcys.yesstevemodel.client.renderer.CustomEntityTranslucentRenderType;
import com.elfmcys.yesstevemodel.client.renderer.ExtraPlayerOverlay;
import com.elfmcys.yesstevemodel.client.renderer.ModelSyncStateOverlay;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import com.elfmcys.yesstevemodel.api.client.HudOverlay;

public final class YesSteveModelFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        CustomEntityTranslucentRenderType.registerPipelines();
        com.elfmcys.yesstevemodel.gpu.BlurShader.registerPipelines();
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> ClientCommands.register(
                dispatcher,
                (source, message) -> source.sendFeedback(message),
                (source, message) -> source.sendError(message)
        ));
        // The native debug overlay is extracted after all normal HUD layers in 26.2.
        Identifier debugLayer = registerOverlay(VanillaHudElements.DEMO_TIMER, "ysm_debug_info", AnimationDebugOverlay.createOverlay());
        Identifier extraLayer = registerOverlay(debugLayer, "ysm_extra_player", new ExtraPlayerOverlay());
        registerOverlay(extraLayer, "ysm_loading_state", new ModelSyncStateOverlay());
        ClientTickEvents.END_CLIENT_TICK.register(client -> ClientStateStore.retainLevel(client.level));
    }

    private static Identifier registerOverlay(Identifier after, String name, HudOverlay overlay) {
        Identifier id = Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, name);
        HudElementRegistry.attachElementAfter(after, id, (graphics, deltaTracker) -> {
            Minecraft mc = Minecraft.getInstance();
            overlay.render(graphics, mc.font, deltaTracker.getGameTimeDeltaPartialTick(false), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        });
        return id;
    }
}
