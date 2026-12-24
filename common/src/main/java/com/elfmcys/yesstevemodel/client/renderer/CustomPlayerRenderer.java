package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.client.entity.PlayerPreviewEntity;
import com.elfmcys.yesstevemodel.client.renderer.layer.*;
import com.elfmcys.yesstevemodel.client.renderer.effect.ModelSwitchEffectRenderer;
import com.elfmcys.yesstevemodel.client.renderer.effect.ModelSwitchEffectSnapshot;
import com.elfmcys.yesstevemodel.client.renderer.effect.ModelSwitchEffectTimeline;
import com.elfmcys.yesstevemodel.client.renderer.state.YsmLivingRenderState;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.event.api.SpecialPlayerRenderEvent;
import com.elfmcys.yesstevemodel.geckolib3.geo.PreparedModelMesh;
import com.elfmcys.yesstevemodel.geckolib3.geo.GeoReplacedEntityRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.state.level.CameraRenderState;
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
        attachSwitchEffect(player, capability, state, partialTick);
    }

    @Override
    protected void prepareEntityEffects(CustomPlayerEntity animatable, YsmLivingRenderState state, float partialTick) {
        if (!(animatable instanceof PlayerCapability capability)) return;
        if (GeneralConfig.DISABLE_MODEL_SWITCH_EFFECT != null && GeneralConfig.DISABLE_MODEL_SWITCH_EFFECT.get()) return;
        Player player = animatable.getEntity();
        if (state.cancelled || !state.fireRenderEvents || state.disableCulling
                || state.isInvisible || state.isInvisibleToPlayer || player.isSpectator()) {
            return;
        }
        float gameTicks = player.level().getGameTime() + partialTick;
        var active = capability.activeSwitchEffect(gameTicks);
        if (active == null) return;
        float ageSeconds = (gameTicks - active.startTick()) / ModelSwitchEffectTimeline.TICKS_PER_SECOND;
        state.switchWhiteFlash = ModelSwitchEffectTimeline.whiteFlash(ageSeconds);
    }

    @Override
    protected float getWhiteOverlayProgress(YsmLivingRenderState state) {
        return Math.max(super.getWhiteOverlayProgress(state), state.switchWhiteFlash);
    }

    private static void attachSwitchEffect(Player player, PlayerCapability capability,
                                           YsmLivingRenderState state, float partialTick) {
        if (GeneralConfig.DISABLE_MODEL_SWITCH_EFFECT != null && GeneralConfig.DISABLE_MODEL_SWITCH_EFFECT.get()) {
            capability.clearSwitchEffect();
            return;
        }
        if (state.cancelled || state.mesh == null || state.mesh.isEmpty()
                || !state.fireRenderEvents || state.disableCulling
                || state.isInvisible || state.isInvisibleToPlayer || player.isSpectator()) {
            return;
        }
        float gameTicks = player.level().getGameTime() + partialTick;
        var active = capability.activeSwitchEffect(gameTicks);
        if (active == null) return;
        float ageSeconds = (gameTicks - active.startTick()) / ModelSwitchEffectTimeline.TICKS_PER_SECOND;
        if (!(ageSeconds > 0.0f) || ageSeconds >= ModelSwitchEffectTimeline.TOTAL_DURATION) return;
        PreparedModelMesh.Bounds bounds = state.mesh.bounds();
        float centerX, centerZ, bottomY, topY, radius;
        if (bounds.isValid() && Float.isFinite(bounds.height()) && bounds.height() > 1.0e-4f
                && Float.isFinite(bounds.horizontalRadius())
                && Float.isFinite(bounds.centerX()) && Float.isFinite(bounds.centerZ())) {
            centerX = bounds.centerX();
            centerZ = bounds.centerZ();
            bottomY = bounds.minY();
            topY = bounds.maxY();
            radius = bounds.horizontalRadius();
        } else {
            float fallbackHeight = state.boundingBoxHeight * state.scale;
            if (!Float.isFinite(fallbackHeight) || fallbackHeight <= 0.0f) fallbackHeight = 1.8f;
            float fallbackWidth = state.boundingBoxWidth * state.scale;
            if (!Float.isFinite(fallbackWidth) || fallbackWidth <= 0.0f) fallbackWidth = 0.6f;
            centerX = 0.0f;
            centerZ = 0.0f;
            bottomY = 0.0f;
            topY = Math.max(0.8f, fallbackHeight);
            radius = Math.max(0.3f, fallbackWidth * 0.5f);
        }
        float height = Math.clamp(topY - bottomY + 0.16f, 0.6f, 16.0f);
        radius = Math.clamp(radius + 0.15f, 0.30f, 6.0f);
        state.switchEffect = new ModelSwitchEffectSnapshot(ageSeconds, active.seed(),
                centerX, bottomY - 0.03f, centerZ, height, radius);
    }

    @Override
    protected void submitWorldEffects(YsmLivingRenderState state, PoseStack pose,
                                      SubmitNodeCollector nodes, CameraRenderState camera) {
        if (state.switchEffect != null) {
            ModelSwitchEffectRenderer.submit(state.switchEffect, pose, nodes, camera);
        }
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
