package com.elfmcys.yesstevemodel.api.neoforge;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

public final class PlatformAPIImpl {
    private PlatformAPIImpl() {}
    public static boolean isServer() { return FMLEnvironment.getDist() == Dist.DEDICATED_SERVER; }
    public static String getPlatformName() { return "NeoForge"; }
}
