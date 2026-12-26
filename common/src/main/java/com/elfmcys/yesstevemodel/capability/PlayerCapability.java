package com.elfmcys.yesstevemodel.capability;

import com.elfmcys.yesstevemodel.client.animation.molang.struct.RoamingStruct;
import com.elfmcys.yesstevemodel.client.animation.molang.struct.RoamingSyncBatch;
import com.elfmcys.yesstevemodel.client.ClientOnlySelection;
import com.elfmcys.yesstevemodel.client.ClientOnlyMode;
import com.elfmcys.yesstevemodel.client.ClientModelSettings;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.network.message.C2SCompleteFeedbackPacket;
import com.elfmcys.yesstevemodel.network.message.FeedbackData;
import it.unimi.dsi.fastutil.objects.Object2FloatArrayMap;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import com.elfmcys.yesstevemodel.compat.firstperson.FirstPersonCompat;
import com.elfmcys.yesstevemodel.client.entity.PlayerEntityFrameState;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.client.renderer.effect.ModelSwitchEffectState;
import com.elfmcys.yesstevemodel.client.renderer.effect.ModelSwitchEffectTimeline;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.util.StringPool;
import com.elfmcys.yesstevemodel.geckolib3.core.processor.IBone;
import com.elfmcys.yesstevemodel.molang.runtime.Int2FloatOpenHashMapStruct;
import com.elfmcys.yesstevemodel.molang.runtime.Struct;
import dev.architectury.injectables.annotations.ExpectPlatform;
import it.unimi.dsi.fastutil.ints.Int2FloatMap;
import it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectArrayFIFOQueue;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.LinkedHashMap;
import java.util.Map;

@Environment(EnvType.CLIENT)
public final class PlayerCapability extends CustomPlayerEntity {

    @ExpectPlatform
    public static Optional<PlayerCapability> get(Player player) {
        throw new AssertionError();
    }

    @ExpectPlatform
    public static Optional<PlayerCapability> get(Entity entity) {
        throw new AssertionError();
    }

    private final Int2ReferenceOpenHashMap<MolangVarHolder> molangVarsMap;

    private int currentModelHashId;

    private Struct serverVarContainer;

    private String profileContext;

    private final ModelSwitchEffectState modelSwitchEffect = new ModelSwitchEffectState();

    public PlayerCapability(Player player) {
        super(player, player instanceof LocalPlayer, true);
        this.molangVarsMap = new Int2ReferenceOpenHashMap<>(8);
    }

    @Override
    public PlayerEntityFrameState createPositionTracker(Player player) {
        return new PlayerEntityFrameState(player, player instanceof LocalPlayer);
    }

    @Override
    public PlayerEntityFrameState getPositionTracker() {
        return (PlayerEntityFrameState) super.getPositionTracker();
    }

    @Nullable
    public Struct getServerVarContainer() {
        return this.serverVarContainer;
    }

    @Override
    public void onModelLoaded(ModelAssembly context) {
        super.onModelLoaded(context);
        this.currentModelHashId = getModelAssembly().getModelData().getHashId();
        if (isLocalPlayerModel() && profileContext == null && ClientModelSettings.isEnabled()) {
            profileContext = ClientOnlySelection.contextKey();
        }
        if (isLocalPlayerModel() && ClientOnlyMode.isActive()) {
            if (profileContext != null && profileContext.equals(ClientOnlySelection.contextKey())) {
                // Distinct model IDs can contain identical files and share a runtime content hash.
                this.molangVarsMap.remove(this.currentModelHashId);
            }
            updateMolangVars(this.currentModelHashId, loadRoamingSettings());
        }
    }

    @Override
    public void clearModel() {
        this.currentModelHashId = 0;
        super.clearModel();
    }

    @Override
    public void setCurrentModel(AnimatedGeoModel model) {
        super.setCurrentModel(model);
        MolangVarHolder varHolder = this.molangVarsMap.get(this.currentModelHashId);
        if (varHolder != null && varHolder.currentVars != null) {
            if (isLocalPlayerModel()) {
                this.serverVarContainer = createRoamingStruct(this.currentModelHashId, varHolder.currentVars);
            } else {
                this.serverVarContainer = new Int2FloatOpenHashMapStruct(varHolder.currentVars);
            }
        } else {
            this.serverVarContainer = null;
        }
        if (ClientModelSettings.isEnabled() && isLocalPlayerModel() && profileContext != null && profileContext.equals(ClientOnlySelection.contextKey())) {
            if (ClientOnlyMode.isActive()) super.setForceDisabled(ClientOnlySelection.isForceDisabled());
            // Controller initialization clears ordinary v.* variables. Restore after that reset.
            ClientModelSettings.restore(this);
            if (serverVarContainer instanceof RoamingStruct roaming) {
                executeExpression(evaluator -> {
                    roaming.setChangeNotificationsEnabled(true);
                    return null;
                }, true, false, null);
            }
        }
        observeModelSwitch();
    }

    private void observeModelSwitch() {
        if (!this.entity.level().isClientSide() || !isRenderShapeReady()) return;
        var shape = getRenderShape();
        String modelId = getModelId();
        if (shape == null || modelId == null || modelId.isBlank()) return;
        // The built-in model can be a real selection; it is only a placeholder for any other ID.
        if (shape.isDefault && !"default".equals(modelId)) return;
        long gameTick = this.entity.level().getGameTime();
        long seed = ModelSwitchEffectTimeline.mix64((((long) this.entity.getId()) << 32)
                ^ gameTick ^ ((long) modelId.hashCode() << 1));
        this.modelSwitchEffect.observeReadyModel(modelId, gameTick, seed);
    }

    /** Called before a server assignment is applied. */
    public void noteServerModelAssignment(String modelId) {
        this.modelSwitchEffect.noteServerModelAssignment(modelId);
    }

    @Nullable
    public ModelSwitchEffectState.Active activeSwitchEffect(double gameTicks) {
        return this.modelSwitchEffect.activeAt(gameTicks);
    }

    public void clearSwitchEffect() {
        this.modelSwitchEffect.clearActive();
    }

    /** Binds a fresh player to the profile opened before the local model catalog is loaded. */
    public void loadClientProfile() {
        if (!isLocalPlayerModel()) return;
        profileContext = ClientOnlySelection.contextKey();
        if (ClientOnlyMode.isActive()) super.setForceDisabled(ClientOnlySelection.isForceDisabled());
        if (getModelAssembly() != null && ClientOnlyMode.isActive()) {
            this.molangVarsMap.clear();
            updateMolangVars(this.currentModelHashId, loadRoamingSettings());
        } else if (getModelAssembly() != null && NetworkHandler.isClientConnected()) {
            clearAnimationControllers();
        }
    }

    private Int2FloatOpenHashMap loadRoamingSettings() {
        Int2FloatOpenHashMap values = new Int2FloatOpenHashMap();
        if (profileContext != null && profileContext.equals(ClientOnlySelection.contextKey())) {
            ClientOnlySelection.getModelSettings(getModelId()).forEach((name, value) -> {
                if (name.startsWith("v.roaming.")) {
                    values.put(StringPool.computeIfAbsent(name.substring("v.roaming.".length())), value.floatValue());
                }
            });
        }
        return values;
    }

    private RoamingStruct createRoamingStruct(int hash, Int2FloatOpenHashMap values) {
        String context = profileContext;
        String model = getModelId();
        if (context == null || !ClientModelSettings.isEnabled()) return new RoamingStruct(hash, values);
        if (!ClientOnlyMode.isActive() && context.equals(ClientOnlySelection.contextKey())) {
            // Bootstrap existing server settings once; later full syncs must not overwrite preferences.
            Map<String, Float> saved = new LinkedHashMap<>(ClientOnlySelection.getModelSettings(model));
            values.int2FloatEntrySet().forEach(entry -> {
                String name = StringPool.getString(entry.getIntKey());
                if (name != null && Float.isFinite(entry.getFloatValue())) {
                    saved.putIfAbsent("v.roaming." + name, entry.getFloatValue());
                }
            });
            ClientOnlySelection.saveModelSettings(context, model, saved);
        }
        // Animation evaluation may run off-thread; record individual changes without iterating live maps.
        RoamingStruct roaming = new RoamingStruct(hash, values, (name, value) ->
                ClientOnlySelection.saveModelSettings(context, model,
                        Map.of("v.roaming." + StringPool.getString(name), value)));
        // A quit between PLAYER_INIT and restore must never flush the model's defaults as preferences.
        roaming.setChangeNotificationsEnabled(false);
        return roaming;
    }

    @Override
    public void setForceDisabled(boolean disabled) {
        super.setForceDisabled(disabled);
        if (ClientOnlyMode.isActive() && isLocalPlayerModel() && profileContext != null && profileContext.equals(ClientOnlySelection.contextKey())) {
            ClientOnlySelection.setForceDisabled(disabled);
        }
    }

    @Override
    public void reset() {
        awaitAsyncResult();
        this.serverVarContainer = null;
        super.reset();
    }

    /** Discards provisional local roaming values before the server's first full state arrives. */
    public void resetServerState() {
        awaitAsyncResult();
        this.profileContext = isLocalPlayerModel() ? ClientOnlySelection.contextKey() : null;
        this.molangVarsMap.clear();
        this.serverVarContainer = null;
        this.modelSwitchEffect.resetForModelReinit();
        clearAnimationControllers();
    }

    @Override
    public void resetModel() {
        super.resetModel();
        this.modelSwitchEffect.reset();
    }

    @Override
    public void applyHeadTracking(AnimationEvent<? extends AnimatableEntity<Player>> event, boolean wasAnimEvaluated) {
        super.applyHeadTracking(event, wasAnimEvaluated);
        // Head visibility is scoped to the actual draw, after asynchronous animation evaluation.
        AnimatedGeoModel model2 = getCurrentModel();
        if (model2 != null && isLocalPlayerModel() && !event.isFirstPerson() && FirstPersonCompat.isLoaded()) {
            if (model2.viewLocatorBone() != null) {
                FirstPersonCompat.setCameraDistance(model2.viewLocatorBone().getPivotY() * getWidthScale());
            } else if (wasAnimEvaluated && !model2.headBones().isEmpty()) {
                IBone bone = model2.headBones().get(model2.headBones().size() - 1);
                FirstPersonCompat.setCameraDistance(bone == null ? 24.0f : bone.getPivotY() * getWidthScale());
            }
        }
    }

    public void updateMolangVars(int i, Int2FloatOpenHashMap int2FloatOpenHashMap) {
        MolangVarHolder varHolder = this.molangVarsMap.computeIfAbsent(i, i2 -> {
            return new MolangVarHolder();
        });
        if (isLocalPlayerModel()) {
            if (varHolder.currentVars == null || (!ClientOnlyMode.isActive() && NetworkHandler.isClientConnected())) {
                awaitAsyncResult();
                varHolder.currentVars = int2FloatOpenHashMap;
                varHolder.applyPendingDeltas();
                if (i == this.currentModelHashId) {
                    this.serverVarContainer = createRoamingStruct(i, int2FloatOpenHashMap);
                    clearAnimationControllers();
                    return;
                }
                return;
            }
            return;
        }
        varHolder.currentVars = int2FloatOpenHashMap;
        varHolder.applyPendingDeltas();
        if (i == this.currentModelHashId) {
            this.serverVarContainer = new Int2FloatOpenHashMapStruct(int2FloatOpenHashMap);
        }
    }

    public boolean hasMolangVars(int i) {
        return this.molangVarsMap.containsKey(i);
    }

    private void applyMolangDelta(int i, Int2FloatMap int2FloatMap) {
        if (i == this.currentModelHashId && this.entity.getVehicle() != null && this.entity.getVehicle().getFirstPassenger() == this.entity) {
            VehicleCapability.get(this.entity.getVehicle()).ifPresent(cap -> {
                cap.updateFloatMap(int2FloatMap);
            });
        }
    }

    public void enqueueMolangDelta(int i, Int2FloatMap int2FloatMap) {
        if (isLocalPlayerModel() && !ClientOnlyMode.isActive() && NetworkHandler.isClientConnected()
                && i == this.currentModelHashId && !int2FloatMap.isEmpty()) {
            ClientModelSettings.executeFromServer(this, evaluator -> {
                if (i == this.currentModelHashId && this.serverVarContainer instanceof RoamingStruct roaming) {
                    int2FloatMap.int2FloatEntrySet().forEach(entry -> roaming.putProperty(entry.getIntKey(), entry.getFloatValue()));
                }
                return null;
            });
        }
        if (!isLocalPlayerModel() && !int2FloatMap.isEmpty()) {
            MolangVarHolder varHolder = this.molangVarsMap.computeIfAbsent(i, i2 -> {
                return new MolangVarHolder();
            });
            if (varHolder.currentVars != null) {
                varHolder.currentVars.putAll(int2FloatMap);
            } else {
                varHolder.pendingDeltas.enqueue(int2FloatMap);
            }
            applyMolangDelta(i, int2FloatMap);
        }
    }

    public void tickAnimations() {
        if (isLocalPlayerModel() && this.currentModelHashId != 0) {
            Struct struct = this.serverVarContainer;
            if (struct instanceof RoamingStruct roamingStruct) {
                if (roamingStruct.hasPendingChanges()) {
                    RoamingSyncBatch syncBatch = roamingStruct.consumePendingBoneData();
                    applyMolangDelta(syncBatch.modelHashId(), syncBatch.changedVariables());
                    if (!ClientOnlyMode.isActive() && NetworkHandler.isClientConnected()) {
                        Object2FloatArrayMap<String> changed = new Object2FloatArrayMap<>();
                        syncBatch.changedVariables().int2FloatEntrySet().forEach(entry -> {
                            String name = StringPool.getString(entry.getIntKey());
                            if (name != null && !name.isEmpty() && name.length() <= RoamingStruct.MAX_VAR_NAME_LENGTH
                                    && Float.isFinite(entry.getFloatValue())) {
                                changed.put(name, entry.getFloatValue());
                            }
                        });
                        if (!changed.isEmpty()) NetworkHandler.sendToServer(new C2SCompleteFeedbackPacket(
                                new FeedbackData(syncBatch.modelHashId(), changed, null, this.entity.getId())));
                    }
                }
            }
        }
    }

    public void copyFrom(PlayerCapability playerCapability) {
        this.profileContext = playerCapability.profileContext;
        this.molangVarsMap.putAll(playerCapability.molangVarsMap);
        this.modelSwitchEffect.resetForModelReinit();
        this.modelSwitchEffect.copyServerAssignmentFrom(playerCapability.modelSwitchEffect);
        if (playerCapability.getModelAssembly() != null) {
            initModelWithTexture(playerCapability.getModelId(), playerCapability.currentTextureName);
        }
        setForceDisabled(playerCapability.isForceDisabled());
        playerCapability.molangVarsMap.clear();
        playerCapability.serverVarContainer = null;
    }

    @Override
    @NotNull
    public LivingAnimatable<Player>.TexturedModelWrapper buildRenderShape(ModelAssembly modelAssembly, boolean isActive) {
        return new TexturedModelWrapper(modelAssembly, isActive, true, true, 600);
    }

    private static class MolangVarHolder {

        public volatile Int2FloatOpenHashMap currentVars;

        public final ObjectArrayFIFOQueue<Int2FloatMap> pendingDeltas = new ObjectArrayFIFOQueue<>(4);

        private MolangVarHolder() {
        }

        public void applyPendingDeltas() {
            while (!this.pendingDeltas.isEmpty()) {
                this.currentVars.putAll(this.pendingDeltas.dequeue());
            }
        }
    }
}
