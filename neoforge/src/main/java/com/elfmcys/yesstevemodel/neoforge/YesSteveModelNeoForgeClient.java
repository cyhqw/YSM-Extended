package com.elfmcys.yesstevemodel.neoforge;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.capability.neoforge.ClientStateStore;
import com.elfmcys.yesstevemodel.client.command.ClientCommands;
import com.elfmcys.yesstevemodel.client.event.RenderFirstPlayerBackground;
import com.elfmcys.yesstevemodel.client.event.ReplacePlayerHandRenderEvent;
import com.elfmcys.yesstevemodel.client.event.ReplacePlayerRenderEvent;
import com.elfmcys.yesstevemodel.client.renderer.AnimationDebugOverlay;
import com.elfmcys.yesstevemodel.client.renderer.CustomEntityTranslucentRenderType;
import com.elfmcys.yesstevemodel.client.renderer.ExtraPlayerOverlay;
import com.elfmcys.yesstevemodel.client.renderer.ModelSyncStateOverlay;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderArmEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.common.NeoForge;
import com.elfmcys.yesstevemodel.api.client.HudOverlay;

import java.io.IOException;
import java.io.UncheckedIOException;

/** Client registration kept separate from the dedicated-server entrypoint. */
public final class YesSteveModelNeoForgeClient {
    private YesSteveModelNeoForgeClient() {}

    public static void register(IEventBus modBus) {
        modBus.addListener(YesSteveModelNeoForgeClient::registerGuiLayers);
        modBus.addListener(YesSteveModelNeoForgeClient::registerShaders);
        NeoForge.EVENT_BUS.addListener(YesSteveModelNeoForgeClient::registerClientCommands);
        NeoForge.EVENT_BUS.addListener(YesSteveModelNeoForgeClient::clientTick);
        NeoForge.EVENT_BUS.addListener(YesSteveModelNeoForgeClient::renderPlayer);
        NeoForge.EVENT_BUS.addListener(YesSteveModelNeoForgeClient::renderArm);
        NeoForge.EVENT_BUS.addListener(YesSteveModelNeoForgeClient::renderHand);
        NeoForge.EVENT_BUS.addListener(YesSteveModelNeoForgeClient::renderLevel);
        com.elfmcys.yesstevemodel.compat.gun.tacz.neoforge.TacCompatImpl.init();
        com.elfmcys.yesstevemodel.compat.gun.swarfare.neoforge.SWarfareClientEvents.register();
    }

    private static void registerShaders(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), CustomEntityTranslucentRenderType.OPAQUE_SHADER,
                    DefaultVertexFormat.NEW_ENTITY), CustomEntityTranslucentRenderType::setOpaqueShader);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), CustomEntityTranslucentRenderType.TRANSPARENT_SHADER,
                    DefaultVertexFormat.NEW_ENTITY), CustomEntityTranslucentRenderType::setTransparentShader);
        } catch (IOException error) {
            throw new UncheckedIOException("Could not load YSM model alpha shaders", error);
        }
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

    private static void renderPlayer(RenderPlayerEvent.Pre event) {
        if (ReplacePlayerRenderEvent.onRenderPlayerPre(event.getEntity(), event.getPartialTick(), event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight())) event.setCanceled(true);
    }

    private static void renderArm(RenderArmEvent event) {
        if (ReplacePlayerHandRenderEvent.onRenderArm(event.getPlayer(), event.getArm(), event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight())) event.setCanceled(true);
    }

    private static void renderHand(RenderHandEvent event) {
        RenderFirstPlayerBackground.onRenderHand(event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight(), event.getPartialTick());
    }

    private static void renderLevel(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS) RenderFirstPlayerBackground.resetFrame();
    }

    private static void registerGuiLayers(RegisterGuiLayersEvent event) {
        registerOverlay(event, "ysm_debug_info", AnimationDebugOverlay.createOverlay());
        registerOverlay(event, "ysm_extra_player", new ExtraPlayerOverlay());
        registerOverlay(event, "ysm_loading_state", new ModelSyncStateOverlay());
    }

    private static void registerOverlay(RegisterGuiLayersEvent event, String name, HudOverlay overlay) {
        event.registerAbove(VanillaGuiLayers.DEBUG_OVERLAY, ResourceLocation.fromNamespaceAndPath(YesSteveModel.MOD_ID, name), (graphics, deltaTracker) -> {
            Minecraft mc = Minecraft.getInstance();
            overlay.render(graphics, mc.font, deltaTracker.getGameTimeDeltaPartialTick(false), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        });
    }
}
