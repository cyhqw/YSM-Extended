package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.client.event.ReplacePlayerRenderEvent;
import com.elfmcys.yesstevemodel.client.renderer.CustomProjectileRenderer;
import com.elfmcys.yesstevemodel.client.renderer.CustomVehicleRenderer;
import com.elfmcys.yesstevemodel.client.renderer.RendererManager;
import com.elfmcys.yesstevemodel.client.renderer.VanillaPlayerRendererAccess;
import com.elfmcys.yesstevemodel.client.renderer.state.YsmRenderState;
import com.elfmcys.yesstevemodel.compat.touhoulittlemaid.MaidRendering;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin implements VanillaPlayerRendererAccess {
    @Shadow private Map<PlayerModelType, AvatarRenderer<AbstractClientPlayer>> playerRenderers;

    @Override
    public AvatarRenderer<AbstractClientPlayer> ysm$getVanillaPlayerRenderer(AbstractClientPlayer player) {
        return playerRenderers.getOrDefault(player.getSkin().model(), playerRenderers.get(PlayerModelType.WIDE));
    }

    @ModifyArg(method = "onResourceManagerReload", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/EntityRenderers;createEntityRenderers(Lnet/minecraft/client/renderer/entity/EntityRendererProvider$Context;)Ljava/util/Map;"), index = 0)
    private EntityRendererProvider.Context ysm$captureReloadContext(EntityRendererProvider.Context context) {
        RendererManager.setContext(context);
        return context;
    }

    @Inject(method = "getRenderer(Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/client/renderer/entity/EntityRenderer;",
            at = @At("HEAD"), cancellable = true)
    private void ysm$selectRenderer(Entity entity, CallbackInfoReturnable<EntityRenderer<?, ?>> callback) {
        if (!RenderSystem.isOnRenderThread()) return;
        if (entity instanceof Player player && ReplacePlayerRenderEvent.shouldReplace(player)) {
            callback.setReturnValue(RendererManager.getPlayerRenderer());
            return;
        }
        EntityRenderer<?, ?> maid = MaidRendering.replacement(entity);
        if (maid != null) {
            callback.setReturnValue(maid);
        } else if (entity instanceof Projectile projectile && !GeneralConfig.DISABLE_PROJECTILE_MODEL.get()
                && CustomProjectileRenderer.shouldReplace(projectile)) {
            callback.setReturnValue(RendererManager.getProjectileRenderer());
        } else if (!GeneralConfig.DISABLE_VEHICLE_MODEL.get() && CustomVehicleRenderer.shouldReplace(entity)) {
            callback.setReturnValue(RendererManager.getVehicleRenderer());
        }
    }

    @Inject(method = "getRenderer(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;)Lnet/minecraft/client/renderer/entity/EntityRenderer;",
            at = @At("HEAD"), cancellable = true)
    private void ysm$routeExtractedState(EntityRenderState state, CallbackInfoReturnable<EntityRenderer<?, ?>> callback) {
        if (state instanceof YsmRenderState ysm) callback.setReturnValue(ysm.ysmRenderer());
    }
}
