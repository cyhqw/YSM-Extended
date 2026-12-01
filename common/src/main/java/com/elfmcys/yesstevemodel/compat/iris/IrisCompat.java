package com.elfmcys.yesstevemodel.compat.iris;

import com.elfmcys.yesstevemodel.YesSteveModel;
import dev.architectury.platform.Platform;

/** Optional Iris API access shared by Fabric and NeoForge, without a hard Iris dependency. */
public final class IrisCompat {
    private static final IrisShaderBridge API = Platform.isModLoaded("iris") ? findApi() : null;

    private IrisCompat() {
    }

    public static boolean isLoaded() {
        return API != null;
    }

    public static boolean isShaderPackInUse() {
        // Cache only method lookup, never the current shader pack or render pass.
        return API != null && API.isShaderPackInUse();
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
