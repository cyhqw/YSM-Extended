package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.model.LocalModelRepository;
import com.elfmcys.yesstevemodel.client.wheel.WheelPreset;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.world.level.storage.LevelResource;

import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.util.Locale;
import java.util.List;
import java.util.Map;

/** Connection-scoped, local-only player preferences. */
@Environment(EnvType.CLIENT)
public final class ClientOnlySelection {
    private ClientOnlySelection() { }

    private static final class Holder {
        private static final ClientProfileStore STORE = new ClientProfileStore(LocalModelRepository.FOLDER);
    }

    public static void beginSession(Minecraft client) {
        String scope = null;
        if (client.getSingleplayerServer() != null) {
            scope = worldKey(client.getSingleplayerServer().getWorldPath(LevelResource.ROOT));
        } else if (client.getCurrentServer() != null) {
            scope = serverKey(client.getCurrentServer().ip);
        } else if (client.getConnection() != null
                && client.getConnection().getConnection().getRemoteAddress() instanceof InetSocketAddress address) {
            String host = address.getHostString();
            scope = serverKey((host.contains(":") ? "[" + host + "]" : host) + ":" + address.getPort());
        }
        Holder.STORE.open(scope);
    }

    static String worldKey(Path root) {
        return "world:" + root.toAbsolutePath().normalize();
    }

    static String serverKey(String address) {
        ServerAddress server = ServerAddress.parseString(address.trim());
        return "server:" + server.getHost().toLowerCase(Locale.ROOT) + ":" + server.getPort();
    }

    public static void endSession() { Holder.STORE.close(); }
    public static void tick() { Holder.STORE.tick(); }
    public static void flush() { Holder.STORE.flush(); }
    public static String contextKey() { return Holder.STORE.contextKey(); }
    public static List<WheelPreset> wheel(String model) { return Holder.STORE.wheel(model); }
    public static void saveWheel(String context, String model, List<WheelPreset> slots) {
        Holder.STORE.saveWheel(context, model, slots);
    }
    public static void save(String model, String texture) { Holder.STORE.saveSelection(model, texture); }
    public static String getModelId() { return Holder.STORE.getModelId(); }
    public static String getTextureId() { return Holder.STORE.getTextureId(); }
    public static boolean hasSelection() { return getModelId() != null && getTextureId() != null; }
    public static Map<String, Float> getModelSettings(String model) { return Holder.STORE.getModelSettings(model); }
    public static void saveModelSettings(String context, String model, Map<String, Float> values) {
        Holder.STORE.saveModelSettings(context, model, values);
    }
    public static boolean isForceDisabled() { return Holder.STORE.isForceDisabled(); }
    public static void setForceDisabled(boolean disabled) { Holder.STORE.setForceDisabled(disabled); }
    public static boolean isAnimationLocked() { return Holder.STORE.isAnimationLocked(); }
    public static void setAnimationLocked(boolean locked) { Holder.STORE.setAnimationLocked(locked); }
}
