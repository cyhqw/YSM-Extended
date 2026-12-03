package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.client.event.RenderFirstPlayerBackground;
import com.elfmcys.yesstevemodel.client.renderer.FirstPersonRenderContext;
import com.elfmcys.yesstevemodel.compat.iris.IrisCompat;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonHandsAndItemsRendererMixin {
    @Shadow @Final private Minecraft minecraft;

    // Wrap actual submissions: Iris redirects the vanilla caller and submits its own hand passes.
    @WrapMethod(method = "submitHandsWithItems")
    private void ysm$submitFirstPerson(float partialTick, PoseStack poses, SubmitNodeCollector nodes,
            PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState hands, Operation<Void> original) {
        LocalPlayer player = minecraft.player;
        var avatar = playerState.avatarRenderState;
        if (player == null || avatar == null || avatar.id != player.getId() || hands.handRenderSelection == null) {
            original.call(partialTick, poses, nodes, playerState, hands);
            return;
        }
        var gameRenderer = minecraft.gameRenderer;
        var gameRenderState = gameRenderer.gameRenderState();
        var camera = gameRenderState.levelRenderState.cameraRenderState;
        // Iris owns a different projection and may render before vanilla updates hudProjection.
        Matrix4f projection = IrisCompat.isShaderPackInUse() ? null
                : ((GameRendererAccessor) gameRenderer).ysm$getHudProjection()
                        .getMatrix(new Matrix4f()).mul(camera.viewRotationMatrix);
        try (var pass = FirstPersonRenderContext.open(player, partialTick, nodes, projection,
                gameRenderState.optionsRenderState.bobView && camera.entityRenderState.isPlayer,
                camera.entityRenderState.backwardsInterpolatedWalkDistance, camera.entityRenderState.bob)) {
            RenderFirstPlayerBackground.onRenderHand(poses, avatar.lightCoords, pass);
            original.call(partialTick, poses, nodes, playerState, hands);
        }
    }
}
