package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.client.entity.PlayerPreviewEntity;
import com.elfmcys.yesstevemodel.client.renderer.layer.*;
import com.elfmcys.yesstevemodel.client.renderer.state.YsmLivingRenderState;
import com.elfmcys.yesstevemodel.event.api.SpecialPlayerRenderEvent;
import com.elfmcys.yesstevemodel.geckolib3.geo.GeoReplacedEntityRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.Team;

public class CustomPlayerRenderer extends GeoReplacedEntityRenderer<Player, CustomPlayerEntity> {
    public CustomPlayerRenderer(EntityRendererProvider.Context context) {
        super(context);
        addLayerRenderer(new CustomPlayerItemInHandLayer(context.getItemModelResolver()));
        addLayerRenderer(new CustomPlayerElytraLayer(context));
        addLayerRenderer(new CustomPlayerParrotLayer(context));
        addLayerRenderer(new CustomPlayerArmorLayer(context));
    }

    @Override
    protected CustomPlayerEntity getAnimatable(Player player) {
        return PlayerCapability.get(player).orElse(null);
    }

    @Override
    public void extractRenderState(Player player, YsmLivingRenderState state, float partialTick) {
        PlayerCapability capability = PlayerCapability.get(player).orElse(null);
        if (capability == null) {
            super.extractRenderState(player, state, partialTick);
            return;
        }
        capability.tickModel();
        SpecialPlayerRenderEvent event = new SpecialPlayerRenderEvent(player, capability, capability.getModelId());
        if (SpecialPlayerRenderEvent.post(event).isFalse()) {
            // The dispatcher still finalizes and submits entity decorations for cancelled states.
            extractBaseState(player, state, partialTick);
            state.cancelled = true;
            state.displayFireAnimation = false;
            return;
        }
        extractAnimatable(capability, state, partialTick, event.getTextureLocation());
    }

    @Override
    protected boolean shouldShowName(Player entity, double distanceSq) {
        var client = Minecraft.getInstance();
        var localPlayer = client.player;
        double distance = entity.isDiscrete() ? 32 : 64;
        if (PlayerPreviewEntity.isPreviewPlayer(entity) || distanceSq >= distance * distance || localPlayer == null) return false;
        boolean visible = !entity.isInvisibleTo(localPlayer);
        if (entity != localPlayer) {
            Team team = entity.getTeam();
            Team localTeam = localPlayer.getTeam();
            if (team != null) return switch (team.getNameTagVisibility()) {
                case ALWAYS -> visible;
                case NEVER -> false;
                case HIDE_FOR_OTHER_TEAMS -> localTeam == null ? visible : team.isAlliedTo(localTeam) && (team.canSeeFriendlyInvisibles() || visible);
                case HIDE_FOR_OWN_TEAM -> localTeam == null ? visible : !team.isAlliedTo(localTeam) && visible;
            };
        }
        return !client.gui.hud.isHidden() && entity != client.getCameraEntity() && visible && !entity.isVehicle();
    }
}
