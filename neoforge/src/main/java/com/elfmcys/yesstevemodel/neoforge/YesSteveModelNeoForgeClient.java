package com.elfmcys.yesstevemodel.neoforge;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.capability.neoforge.ClientStateStore;
import com.elfmcys.yesstevemodel.client.command.ClientCommands;
import com.elfmcys.yesstevemodel.client.renderer.AnimationDebugOverlay;
import com.elfmcys.yesstevemodel.client.renderer.CustomEntityTranslucentRenderType;
import com.elfmcys.yesstevemodel.client.renderer.ExtraPlayerOverlay;
import com.elfmcys.yesstevemodel.client.renderer.ModelSyncStateOverlay;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import com.elfmcys.yesstevemodel.api.client.HudOverlay;

/** Client registration kept separate from the dedicated-server entrypoint. */
public final class YesSteveModelNeoForgeClient {
    private YesSteveModelNeoForgeClient() {}

    public static void register(IEventBus modBus) {
        CustomEntityTranslucentRenderType.registerPipelines();
        com.elfmcys.yesstevemodel.gpu.BlurShader.registerPipelines();
        modBus.addListener(YesSteveModelNeoForgeClient::registerGuiLayers);
        NeoForge.EVENT_BUS.addListener(YesSteveModelNeoForgeClient::registerClientCommands);
        NeoForge.EVENT_BUS.addListener(YesSteveModelNeoForgeClient::clientTick);
        com.elfmcys.yesstevemodel.compat.gun.tacz.neoforge.TacCompatImpl.init();
        com.elfmcys.yesstevemodel.compat.gun.swarfare.neoforge.SWarfareClientEvents.register();
    }

    private static void registerClientCommands(RegisterClientCommandsEvent event) {
        ClientCommands.register(
                event.getDispatcher(),
                (source, message) -> source.sendSuccess(() -> message, false),
                (source, message) -> source.sendFailure(message)
        );
    }

    private static void clientTick(ClientTickEvent.Post event) {
        ClientStateStore.retainLevel(Minecraft.getInstance().level);
    }

    private static void registerGuiLayers(RegisterGuiLayersEvent event) {
        // The native debug overlay is extracted after all normal HUD layers in 26.2.
        Identifier debugLayer = registerOverlay(event, VanillaGuiLayers.DEMO_OVERLAY, "ysm_debug_info", AnimationDebugOverlay.createOverlay());
        Identifier extraLayer = registerOverlay(event, debugLayer, "ysm_extra_player", new ExtraPlayerOverlay());
        registerOverlay(event, extraLayer, "ysm_loading_state", new ModelSyncStateOverlay());
    }

    private static Identifier registerOverlay(RegisterGuiLayersEvent event, Identifier after, String name, HudOverlay overlay) {
        Identifier id = Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, name);
        event.registerAbove(after, id, (graphics, deltaTracker) -> {
            Minecraft mc = Minecraft.getInstance();
            overlay.render(graphics, mc.font, deltaTracker.getGameTimeDeltaPartialTick(false), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        });
        return id;
    }
}
