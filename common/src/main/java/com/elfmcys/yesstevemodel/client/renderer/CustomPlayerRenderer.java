package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.renderer.effect.ModelSwitchEffectRenderer;
import com.elfmcys.yesstevemodel.client.renderer.effect.ModelSwitchEffectSnapshot;
import com.elfmcys.yesstevemodel.client.renderer.effect.ModelSwitchEffectTimeline;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.client.entity.PlayerPreviewEntity;
import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.client.renderer.layer.CustomPlayerArmorLayer;
import com.elfmcys.yesstevemodel.client.renderer.layer.CustomPlayerElytraLayer;
import com.elfmcys.yesstevemodel.client.renderer.layer.CustomPlayerItemInHandLayer;
import com.elfmcys.yesstevemodel.client.renderer.layer.CustomPlayerParrotLayer;
import com.elfmcys.yesstevemodel.event.api.SpecialPlayerRenderEvent;
import com.elfmcys.yesstevemodel.geckolib3.geo.GeoReplacedEntityRenderer;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.Team;
import org.jetbrains.annotations.NotNull;

public class CustomPlayerRenderer extends GeoReplacedEntityRenderer<Player, CustomPlayerEntity> {

    private ResourceLocation currentTexture;

    public CustomPlayerRenderer(EntityRendererProvider.Context context) {
        super(context);
        addLayerRenderer(new CustomPlayerItemInHandLayer(context.getItemInHandRenderer()));
        addLayerRenderer(new CustomPlayerElytraLayer(context));
        addLayerRenderer(new CustomPlayerParrotLayer(context));
        addLayerRenderer(new CustomPlayerArmorLayer(context));
    }

    public void render(Player player, float entityYaw, float partialTick, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
        PlayerCapability capability;
        if ((capability = PlayerCapability.get(player).orElse(null)) == null) {
            return;
        }
        capability.tickModel();
        SpecialPlayerRenderEvent renderEvent = new SpecialPlayerRenderEvent(player, capability, capability.getModelId());
        if (SpecialPlayerRenderEvent.post(renderEvent).isFalse()) return;
        ResourceLocation previous = currentTexture;
        currentTexture = renderEvent.getTextureLocation();
        try {
            renderEntityWithTexture(capability, currentTexture, entityYaw, partialTick, poseStack, bufferSource, packedLight);
        } finally {
            currentTexture = previous;
        }
    }

    @Override
    protected void renderWorldEffects(CustomPlayerEntity animatable, float partialTick, PoseStack poses,
                                      MultiBufferSource buffers) {
        if (!(animatable instanceof PlayerCapability capability)) return;
        if (GeneralConfig.DISABLE_MODEL_SWITCH_EFFECT.get()) {
            capability.clearSwitchEffect();
            return;
        }
        Player player = capability.getEntity();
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
        float radius = height * 0.32f * Math.abs(capability.getHeightScale()) * player.getScale();
        height *= Math.abs(capability.getWidthScale()) * player.getScale();
        if (!Float.isFinite(height) || !Float.isFinite(radius)) return;
        var snapshot = new ModelSwitchEffectSnapshot(age, active.seed(),
                Math.clamp(height, 0.6f, 16.0f), Math.clamp(radius, 0.2f, 6.0f));
        ModelSwitchEffectRenderer.submit(snapshot, poses, buffers, entityRenderDispatcher.cameraOrientation());
    }

    @Override
    public boolean shouldShowName(Player entity) {
        Minecraft minecraft;
        LocalPlayer localPlayer;
        double dDistanceToSqr = this.entityRenderDispatcher.distanceToSqr(entity);
        float nameRenderDistance = entity.isDiscrete() ? 32.0f : 64.0f;
        if (dDistanceToSqr >= nameRenderDistance * nameRenderDistance || (localPlayer = (minecraft = Minecraft.getInstance()).player) == null) {
            return false;
        }
        boolean isVisible = !entity.isInvisibleTo(localPlayer);
        if (entity != localPlayer) {
            Team team = entity.getTeam();
            Team team2 = localPlayer.getTeam();
            if (team != null) {
                switch (team.getNameTagVisibility()) {
                    case ALWAYS:
                        return isVisible;
                    case NEVER:
                        return false;
                    case HIDE_FOR_OTHER_TEAMS:
                        return team2 == null ? isVisible : team.isAlliedTo(team2) && (team.canSeeFriendlyInvisibles() || isVisible);
                    case HIDE_FOR_OWN_TEAM:
                        return team2 == null ? isVisible : !team.isAlliedTo(team2) && isVisible;
                    default:
                        throw new IncompatibleClassChangeError();
                }
            }
        }
        return Minecraft.renderNames() && entity != minecraft.getCameraEntity() && isVisible && !entity.isVehicle();
    }

    @NotNull
    public ResourceLocation getTextureLocation(Player player) {
        return currentTexture == null ? PlayerCapability.get(player).map(PlayerCapability::getTextureLocation)
                .orElse(MissingTextureAtlasSprite.getLocation()) : currentTexture;
    }

    public void renderNameTag(Player player, Component component, PoseStack poseStack, MultiBufferSource multiBufferSource, int i, float partialTick) {
        Scoreboard scoreboard;
        Objective displayObjective;
        if (PlayerPreviewEntity.isPreviewPlayer(player)) {
            return;
        }
        double dDistanceToSqr = this.entityRenderDispatcher.distanceToSqr(player);
        poseStack.pushPose();
        if (dDistanceToSqr < 100.0d && (displayObjective = (scoreboard = player.getScoreboard()).getDisplayObjective(net.minecraft.world.scores.DisplaySlot.BELOW_NAME)) != null) {
            var score = scoreboard.getPlayerScoreInfo(player, displayObjective);
            Component value = net.minecraft.world.scores.ReadOnlyScoreInfo.safeFormatValue(score,
                    displayObjective.numberFormatOrDefault(net.minecraft.network.chat.numbers.StyledFormat.NO_STYLE));
            super.renderNameTag(player, Component.empty().append(value).append(" ").append(displayObjective.getDisplayName()), poseStack, multiBufferSource, i, partialTick);
            poseStack.translate(0.0d, 0.25875d, 0.0d);
        }
        super.renderNameTag(player, component, poseStack, multiBufferSource, i, partialTick);
        poseStack.popPose();
    }
}
