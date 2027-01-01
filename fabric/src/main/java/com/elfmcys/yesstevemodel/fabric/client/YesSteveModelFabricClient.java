package com.elfmcys.yesstevemodel.fabric.client;

import com.elfmcys.yesstevemodel.capability.fabric.ClientStateStore;
import com.elfmcys.yesstevemodel.client.command.ClientCommands;
import com.elfmcys.yesstevemodel.client.renderer.AnimationDebugOverlay;
import com.elfmcys.yesstevemodel.client.renderer.CustomEntityTranslucentRenderType;
import com.elfmcys.yesstevemodel.client.renderer.ExtraPlayerOverlay;
import com.elfmcys.yesstevemodel.client.renderer.ModelSyncStateOverlay;
import com.elfmcys.yesstevemodel.geckolib3.geo.GpuSkinRenderer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Minecraft;
import com.elfmcys.yesstevemodel.api.client.HudOverlay;

import java.io.IOException;

public final class YesSteveModelFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        CoreShaderRegistrationCallback.EVENT.register(context -> {
            context.register(CustomEntityTranslucentRenderType.OPAQUE_SHADER, DefaultVertexFormat.NEW_ENTITY,
                    CustomEntityTranslucentRenderType::setOpaqueShader);
            context.register(CustomEntityTranslucentRenderType.TRANSPARENT_SHADER, DefaultVertexFormat.NEW_ENTITY,
                    CustomEntityTranslucentRenderType::setTransparentShader);
            try {
                context.register(GpuSkinRenderer.SHADER_LOCATION, DefaultVertexFormat.NEW_ENTITY, GpuSkinRenderer::setShader);
            } catch (IOException | RuntimeException error) {
                GpuSkinRenderer.shaderFailed(error);
            }
        });
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> ClientCommands.register(
                dispatcher,
                (source, message) -> source.sendFeedback(message),
                (source, message) -> source.sendError(message)
        ));
        HudOverlay debugOverlay = AnimationDebugOverlay.createOverlay();
        HudOverlay loadingOverlay = new ExtraPlayerOverlay();
        HudOverlay syncOverlay = new ModelSyncStateOverlay();
        HudRenderCallback.EVENT.register((graphics, deltaTracker) -> {
            Minecraft mc = Minecraft.getInstance();
            int width = mc.getWindow().getGuiScaledWidth();
            int height = mc.getWindow().getGuiScaledHeight();
            float partialTick = deltaTracker.getGameTimeDeltaPartialTick(false);
            debugOverlay.render(graphics, mc.font, partialTick, width, height);
            loadingOverlay.render(graphics, mc.font, partialTick, width, height);
            syncOverlay.render(graphics, mc.font, partialTick, width, height);
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> ClientStateStore.retainLevel(client.level));
    }
}
