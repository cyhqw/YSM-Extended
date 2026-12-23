package com.elfmcys.yesstevemodel.client.renderer.effect;

import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Per-player model-switch state. It is deliberately independent of rendering and Minecraft types
 * so the initial-load and replacement rules can be unit tested.
 */
public final class ModelSwitchEffectState {
    private String baselineModelId;
    private boolean suppressNextActivation;
    private Active active;
    private boolean serverModelAssigned;
    private String initialServerModelId;

    /** Called before a server assignment is applied. Only the first assignment establishes sync state. */
    public void noteServerModelAssignment(String modelId) {
        if (!serverModelAssigned) {
            serverModelAssigned = true;
            initialServerModelId = modelId;
            if (!Objects.equals(modelId, baselineModelId)) {
                suppressNextActivation();
            }
        } else if (!Objects.equals(modelId, initialServerModelId)) {
            cancelSuppressedActivation();
        }
    }

    /**
     * Marks an initial server assignment. The next ready model becomes the baseline without
     * playing an effect, even if the built-in fallback was shown before the sync arrived.
     */
    public void suppressNextActivation() {
        this.suppressNextActivation = true;
    }

    /** A later server assignment proves that a pending suppression belonged to the initial sync. */
    public void cancelSuppressedActivation() {
        this.suppressNextActivation = false;
    }

    /**
     * Reports the activation of an actually requested, ready model (not the loading fallback).
     * The first model and unchanged model IDs never play; a different ID replaces any active effect.
     */
    public boolean observeReadyModel(String modelId, long gameTick, long seed) {
        if (modelId == null || modelId.isBlank()) return false;
        if (baselineModelId == null || suppressNextActivation) {
            baselineModelId = modelId;
            suppressNextActivation = false;
            return false;
        }
        if (baselineModelId.equals(modelId)) return false;
        baselineModelId = modelId;
        active = new Active(gameTick + 1L, seed);
        return true;
    }

    /** Returns the active effect while it is inside its 1.5 second window, clearing it once expired. */
    @Nullable
    public Active activeAt(float gameTicks) {
        if (active == null) return null;
        float ageTicks = gameTicks - active.startTick();
        if (ageTicks >= ModelSwitchEffectTimeline.TOTAL_DURATION * ModelSwitchEffectTimeline.TICKS_PER_SECOND) {
            active = null;
            return null;
        }
        return ageTicks < 0.0f ? null : active;
    }

    public void clearActive() {
        active = null;
    }

    /** Called when the owning player's server state or capability is replaced. */
    public void reset() {
        baselineModelId = null;
        suppressNextActivation = false;
        active = null;
        serverModelAssigned = false;
        initialServerModelId = null;
    }

    /**
     * Clears the displayed-model baseline and effect before the model is initialized again,
     * without re-arming the one-time initial server-sync suppression.
     */
    public void resetForModelReinit() {
        baselineModelId = null;
        suppressNextActivation = false;
        active = null;
    }

    /** Carries the one-time server-sync bookkeeping across a player capability clone. */
    public void copyServerAssignmentFrom(ModelSwitchEffectState source) {
        serverModelAssigned = source.serverModelAssigned;
        initialServerModelId = source.initialServerModelId;
    }

    @Nullable
    public String baselineModelId() {
        return baselineModelId;
    }

    public boolean isSuppressed() {
        return suppressNextActivation;
    }

    public record Active(long startTick, long seed) {}
}
