package com.elfmcys.yesstevemodel.client.entity;

import com.elfmcys.yesstevemodel.client.event.ClientTickEvent;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.animation.AnimationTracker;
import com.elfmcys.yesstevemodel.client.animation.molang.PhysicsManager;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.util.StringPool;
import com.elfmcys.yesstevemodel.geckolib3.model.provider.data.EntityModelData;
import com.elfmcys.yesstevemodel.util.log.ILogger;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Consumer;

public final class PlayerPreviewEntity extends CustomPlayerEntity implements IPreviewAnimatable {

    private final AnimationTracker animationStateMachine;
    private final boolean allowDeferredMolang;

    private boolean customAnimationActive;

    public PlayerPreviewEntity() {
        this(false);
    }

    private PlayerPreviewEntity(boolean allowDeferredMolang) {
        super(new DummyPlayer(), false, false);
        this.allowDeferredMolang = allowDeferredMolang;
        this.animationStateMachine = new AnimationTracker();
    }

    public static PlayerPreviewEntity forCard() {
        return new PlayerPreviewEntity(true);
    }

    @Override
    protected boolean allowsDeferredMolang() {
        return this.allowDeferredMolang;
    }

    @Override
    public void resetModel() {
        this.animationStateMachine.setQueuedAnimation(StringPool.EMPTY);
        this.animationStateMachine.setCurrentAnimation(StringPool.EMPTY);
        this.animationStateMachine.setPreviousAnimation(StringPool.EMPTY);
        this.customAnimationActive = false;
        super.resetModel();
    }

    @Override
    @NotNull
    public AnimationTracker getAnimationStateMachine() {
        return this.animationStateMachine;
    }

    @Override
    public PhysicsManager getPhysicsManager() {
        return this.physicsManager;
    }

    @Override
    public void setCustomAnimationActive(boolean active) {
        this.customAnimationActive = active;
    }

    @Override
    public boolean isDebugMode() {
        return true;
    }

    @Override
    public boolean shouldRenderOverlay() {
        return this.customAnimationActive;
    }

    @Override
    public int getRefreshRate() {
        return ClientTickEvent.getRefreshRate();
    }

    @Override
    public boolean hasCustomTexture() {
        return true;
    }

    @Override
    @Nullable
    public AnimationEvent<?> processAnimationImpl(float partialTick, boolean isFirstPerson,
                                                 @Nullable Consumer<EntityModelData> overrides) {
        if (!preparePreviewLevel()) {
            return null;
        }
        tickModel();
        return super.processAnimationImpl(partialTick, isFirstPerson, overrides);
    }

    /** Refresh the dummy world before vanilla render-state extraction or animation reads it. */
    public boolean preparePreviewLevel() {
        return !(this.entity instanceof DummyPlayer dummy) || dummy.ensureLevel();
    }

    public static boolean isPreviewPlayer(Player player) {
        return player instanceof DummyPlayer;
    }

    @Override
    public boolean shouldSkipAnimation(AnimationEvent<?> event) {
        return true;
    }

    @Override
    public ILogger getLogger() {
        return null;
    }

    @Override
    @NotNull
    public LivingAnimatable<Player>.TexturedModelWrapper buildRenderShape(ModelAssembly modelAssembly, boolean isActive) {
        return new TexturedModelWrapper(modelAssembly, isActive, false, true, 300);
    }

    private static class DummyPlayer extends AbstractClientPlayer {
        public DummyPlayer() {
            super(Minecraft.getInstance().level, createGameProfile());
            // Client-side construction leaves the entity ID unassigned in 26.2.
            setId(PreviewEntityIds.next());
        }

        private static GameProfile createGameProfile() {
            UUID uuidRandomUUID = UUID.randomUUID();
            return new GameProfile(uuidRandomUUID, "ysm_" + uuidRandomUUID.toString().replace('-', '_'));
        }

        public boolean isSpectator() {
            return false;
        }

        public boolean isCreative() {
            return false;
        }

        public boolean ensureLevel() {
            ClientLevel clientLevel = Minecraft.getInstance().level;
            if (clientLevel != null) {
                setLevel(clientLevel);
                return true;
            }
            return false;
        }
    }
}
