package com.elfmcys.yesstevemodel.compat.iris;

import com.elfmcys.yesstevemodel.YesSteveModel;

import java.lang.reflect.Method;

/** Reflection is confined to Iris' stable, Minecraft-independent API v0. */
final class IrisShaderBridge {
    private final Object instance;
    private final Method shaderPackInUse;
    private final Method renderingShadowPass;
    private boolean reportedPackFailure;
    private boolean reportedShadowFailure;

    IrisShaderBridge(Class<?> api) throws ReflectiveOperationException {
        instance = api.getMethod("getInstance").invoke(null);
        shaderPackInUse = api.getMethod("isShaderPackInUse");
        renderingShadowPass = api.getMethod("isRenderingShadowPass");
    }

    boolean isShaderPackInUse(boolean fallback) {
        try {
            return Boolean.TRUE.equals(shaderPackInUse.invoke(instance));
        } catch (ReflectiveOperationException | LinkageError exception) {
            if (!reportedPackFailure) {
                reportedPackFailure = true;
                YesSteveModel.LOGGER.warn("[YSM] Failed to query Iris shader pack state", exception);
            }
            return fallback;
        }
    }

    boolean isRenderingShadowPass() {
        if (!isShaderPackInUse(false)) return false;
        try {
            return Boolean.TRUE.equals(renderingShadowPass.invoke(instance));
        } catch (ReflectiveOperationException | LinkageError exception) {
            if (!reportedShadowFailure) {
                reportedShadowFailure = true;
                YesSteveModel.LOGGER.warn("[YSM] Failed to query Iris shadow pass state", exception);
            }
            return false;
        }
    }
}
