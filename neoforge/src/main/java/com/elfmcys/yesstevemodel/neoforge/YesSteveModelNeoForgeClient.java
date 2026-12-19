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
import net.neoforged.neoforge.client.event.RegisterHudLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaHudLayers;
import net.neoforged.neoforge.common.NeoForge;
import com.elfmcys.yesstevemodel.api.client.HudOverlay;

/** Client registration kept separate from the dedicated-server entrypoint. */
public final class YesSteveModelNeoForgeClient {
    private YesSteveModelNeoForgeClient() {}

    public static void register(IEventBus modBus) {
        CustomEntityTranslucentRenderType.registerPipelines();
        modBus.addListener(YesSteveModelNeoForgeClient::registerHudLayers);
        NeoForge.EVENT_BUS.addListener(YesSteveModelNeoForgeClient::registerClientCommands);
        NeoForge.EVENT_BUS.addListener(YesSteveModelNeoForgeClient::clientTick);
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

    private static void registerHudLayers(RegisterHudLayersEvent event) {
        // Keep the model overlays below the native debug overlay.
        Identifier debugLayer = registerOverlay(event, VanillaHudLayers.DEMO_OVERLAY, "ysm_debug_info", AnimationDebugOverlay.createOverlay());
        Identifier extraLayer = registerOverlay(event, debugLayer, "ysm_extra_player", new ExtraPlayerOverlay());
        registerOverlay(event, extraLayer, "ysm_loading_state", new ModelSyncStateOverlay());
    }

    private static Identifier registerOverlay(RegisterHudLayersEvent event, Identifier after, String name, HudOverlay overlay) {
        Identifier id = Identifier.fromNamespaceAndPath(YesSteveModel.MOD_ID, name);
        event.registerAbove(after, id, graphics -> {
            Minecraft mc = Minecraft.getInstance();
            overlay.render(graphics, mc.font, graphics.partialTicks(), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        });
        return id;
    }
}
