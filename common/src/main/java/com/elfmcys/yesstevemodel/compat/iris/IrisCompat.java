package com.elfmcys.yesstevemodel.compat.iris;

import com.elfmcys.yesstevemodel.YesSteveModel;
import dev.architectury.platform.Platform;

/** Optional Iris API access shared by Fabric and NeoForge, without a hard Iris dependency. */
public final class IrisCompat {
    private static final boolean INSTALLED = Platform.isModLoaded("iris");
    private static final IrisShaderBridge API = INSTALLED ? findApi() : null;

    private IrisCompat() {
    }

    public static boolean isLoaded() {
        return API != null;
    }

    public static boolean isShaderPackInUse() {
        // Cache only method lookup, never the current shader pack or render pass.
        return API != null && API.isShaderPackInUse(false);
    }

    /** Custom pipelines require a confirmed inactive shader pack when Iris is present. */
    public static boolean allowsCustomPipelines() {
        return !INSTALLED || API != null && !API.isShaderPackInUse(true);
    }

    public static boolean isRenderingShadowPass() {
        return API != null && API.isRenderingShadowPass();
    }

    private static IrisShaderBridge findApi() {
        try {
            Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            return new IrisShaderBridge(api);
        } catch (ClassNotFoundException ignored) {
            return null;
        } catch (ReflectiveOperationException | LinkageError exception) {
            YesSteveModel.LOGGER.warn("[YSM] Failed to initialize optional Iris compatibility", exception);
            return null;
        }
    }

}
