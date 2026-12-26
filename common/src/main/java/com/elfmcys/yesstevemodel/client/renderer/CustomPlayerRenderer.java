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
        double gameTicks = (double) player.level().getGameTime() + partialTick;
        var active = capability.activeSwitchEffect(gameTicks);
        if (active == null) return;
        float age = (float) (gameTicks - active.startTick()) / ModelSwitchEffectTimeline.TICKS_PER_SECOND;
        if (age <= 0.0f) return;

        // Size the stroke from the model's rest pivots, independent of the animated silhouette.
        var model = capability.getCurrentModel();
        float height = 1.8f;
        if (model != null && model.viewLocatorBone() != null) {
            height = model.viewLocatorBone().getPivotY() * 1.15f / 16.0f;
        } else if (model != null && !model.headBones().isEmpty()) {
            height = model.headBones().getLast().getPivotY() * 1.32f / 16.0f;
        }
        if (!Float.isFinite(height) || height <= 0.0f) height = 1.8f;
        // Match IGeoRenderer.renderEarly's vertical and horizontal axes.
        float radius = height * 0.32f * Math.abs(capability.getHeightScale()) * state.scale;
        height *= Math.abs(capability.getWidthScale()) * state.scale;
        if (!Float.isFinite(height) || !Float.isFinite(radius)) return;
        state.switchEffect = new ModelSwitchEffectSnapshot(age, active.seed(),
                Math.clamp(height, 0.6f, 16.0f), Math.clamp(radius, 0.2f, 6.0f));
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
