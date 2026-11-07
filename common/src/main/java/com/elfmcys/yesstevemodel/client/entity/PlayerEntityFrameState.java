package com.elfmcys.yesstevemodel.client.entity;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import com.elfmcys.yesstevemodel.network.message.S2CSyncPlayerStatePacket;
import it.unimi.dsi.fastutil.objects.Object2ByteOpenHashMap;

/** Uses local observations until the optional server supplies remote-player animation inputs. */
public class PlayerEntityFrameState extends LivingEntityFrameState<Player> {
    private final boolean isLocalPlayer;
    private int syncedFlags;
    private boolean flying;
    private int experienceLevel, health, maxHealth, foodLevel;
    private float strafeInput, verticalInput, forwardInput;
    private boolean shieldBlocking;
    private final Object2ByteOpenHashMap<MobEffect> effectAmplifiers = new Object2ByteOpenHashMap<>();

    public boolean isLocalPlayer() { return this.isLocalPlayer; }
    private static float headYawDelta;
    private static float lastYRot;

    public PlayerEntityFrameState(Player player, boolean isLocalPlayer) {
        super(player);
        this.isLocalPlayer = isLocalPlayer;
    }

    @Override
    public void reset() {
        super.reset();
        syncedFlags = 0;
        effectAmplifiers.clear();
        if (isLocalPlayer) {
            headYawDelta = 0;
            lastYRot = entity.getYRot();
        }
    }

    public void applySyncMessage(S2CSyncPlayerStatePacket message) {
        if (message.isFullSync()) {
            syncedFlags = 0;
            effectAmplifiers.clear();
        }
        syncedFlags |= message.flags;
        if ((message.flags & 2) != 0) flying = message.isFlying;
        if ((message.flags & 4) != 0) effectAmplifiers.putAll(message.effectAmplifiers);
        if ((message.flags & 8) != 0) experienceLevel = message.experienceLevel;
        if ((message.flags & 16) != 0) foodLevel = message.foodLevel;
        if ((message.flags & 32) != 0) health = message.health;
        if ((message.flags & 64) != 0) maxHealth = message.maxHealth;
        if ((message.flags & 128) != 0) strafeInput = message.strafeInput / 127.0f;
        if ((message.flags & 256) != 0) verticalInput = message.verticalInput / 127.0f;
        if ((message.flags & 512) != 0) forwardInput = message.forwardInput / 127.0f;
        if ((message.flags & 1024) != 0) shieldBlocking = message.shieldBlockCooldown;
    }

    private boolean hasRemoteValue(int flag) { return !isLocalPlayer && (syncedFlags & flag) != 0; }

    public boolean isFlying() { return hasRemoteValue(2) ? flying : entity.getAbilities().flying; }
    public int getExperienceLevel() { return hasRemoteValue(8) ? experienceLevel : entity.experienceLevel; }
    public int getHealth() { return hasRemoteValue(32) ? health : Mth.ceil(entity.getHealth()); }
    public int getMaxHealth() { return hasRemoteValue(64) ? maxHealth : Mth.ceil(entity.getMaxHealth()); }
    public int getFoodLevel() { return hasRemoteValue(16) ? foodLevel : entity.getFoodData().getFoodLevel(); }
    public float getStrafeInput() { return hasRemoteValue(128) ? strafeInput : entity.xxa; }
    public float getVerticalInput() { return hasRemoteValue(256) ? verticalInput : entity.yya; }
    public float getForwardInput() { return hasRemoteValue(512) ? forwardInput : entity.zza; }
    public boolean isShieldBlocking() {
        return (hasRemoteValue(1024) && shieldBlocking)
                || com.elfmcys.yesstevemodel.client.event.ShieldBlockCooldownEvent.isOnCooldown(entity);
    }

    public byte getEffectAmplifier(MobEffect effectType) {
        if (hasRemoteValue(4)) return effectAmplifiers.getByte(effectType);
        MobEffectInstance effect = entity.getEffect(BuiltInRegistries.MOB_EFFECT.wrapAsHolder(effectType));
        return effect == null ? 0 : (byte) (effect.getAmplifier() + 1);
    }

    @Override
    public void onTickUpdate(int currentTick, int previousTick) {
        if (isLocalPlayer) {
            float yaw = entity.getYRot();
            headYawDelta = previousTick > 0 && currentTick > previousTick
                    ? Mth.wrapDegrees(yaw - lastYRot) * 20.0f / (currentTick - previousTick) : 0;
            lastYRot = yaw;
        }
        super.onTickUpdate(currentTick, previousTick);
    }

    public static float getHeadYawDelta() { return headYawDelta; }
}
