package com.elfmcys.yesstevemodel;

import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.config.ServerConfig;
import com.elfmcys.yesstevemodel.network.NetworkHandler;
import com.elfmcys.yesstevemodel.event.YsmEventBootstrap;
import com.elfmcys.yesstevemodel.util.obfuscate.Keep;
import dev.architectury.platform.Platform;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.neoforged.fml.config.ModConfig;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.elfmcys.yesstevemodel.api.PlatformAPI;
import com.elfmcys.yesstevemodel.api.config.ConfigRegistration;

import java.io.File;
import java.io.IOException;

/**
 * TODO:
 * 默认模型应该就在模组架加载的时候就预加载了
 * 其它模型统统都是进入世界后加载
 */
public class YesSteveModel {
    public static final String MOD_ID = "yes_steve_model";
    public static final Logger LOGGER = LogManager.getLogger(MOD_ID);

    private YesSteveModel() {
    }

    public static void init() {
        LOGGER.info("Initializing YesSteveModel, platform: " + PlatformAPI.getPlatformName());
        initConfig();
        com.elfmcys.yesstevemodel.model.cache.DecompressionBudget.setLimitsSupplier(() -> {
            long modelMiB = PlatformAPI.isServer()
                    ? ServerConfig.MODEL_DECOMPRESSION_LIMIT_MIB.get()
                    : GeneralConfig.MODEL_DECOMPRESSION_LIMIT_MIB.get();
            return new com.elfmcys.yesstevemodel.model.cache.DecompressionBudget.Limits(
                    modelMiB * 1024 * 1024, Math.min(1024L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 3));
        });
        NetworkHandler.init();
        YsmEventBootstrap.register();
    }

    private static void initConfig() {
        File oldConfig = Platform.getConfigFolder().resolve("yes_steve_model-common.toml").toFile();
        if (oldConfig.isFile()) {
            File file2 = Platform.getConfigFolder().resolve("yes_steve_model-client.toml").toFile();
            if (!file2.isFile()) {
                oldConfig.renameTo(file2);
            }
        }
        if (!PlatformAPI.isServer()) {
            ConfigRegistration.register(MOD_ID, ModConfig.Type.CLIENT, GeneralConfig.buildSpec());
        }
        ConfigRegistration.register(MOD_ID, ModConfig.Type.SERVER, ServerConfig.buildSpec());
    }

    /** @deprecated Compatibility entry point. The Java implementation is always available. */
    @Deprecated
    @Keep
    public static boolean isAvailable() {
        return true;
    }

    public static boolean isOnAndroid() {
        return System.getenv("MOD_ANDROID_RUNTIME") != null;
    }

    @Environment(EnvType.CLIENT)
    public static void sendUnavailableMessage() {
        LocalPlayer localPlayer = Minecraft.getInstance().player;
        if (localPlayer != null) {
            localPlayer.sendSystemMessage(getUnavailableComponent());
        }
    }

    public static Component getUnavailableComponent() {
        return Component.empty();
    }

    public static String getErrorMessage() {
        return null;
    }
}
