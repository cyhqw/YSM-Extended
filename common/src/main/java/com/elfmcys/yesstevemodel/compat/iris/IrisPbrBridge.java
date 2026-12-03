package com.elfmcys.yesstevemodel.compat.iris;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.elfmcys.yesstevemodel.client.texture.ShadersTextureType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.server.packs.resources.ResourceManager;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Map;

/** Iris 1.11.4's texture loader uses native textures, but its material cache is OpenGL-only. */
public final class IrisPbrBridge {
    private static boolean attempted;
    private static boolean registered;
    private static boolean reportedBackend;
    private static boolean reportedInvalidationFailure;
    private static Object textureManager;
    private static Method deleteHolder;
    private static Method textureId;

    private IrisPbrBridge() {}

    /** Register before a base texture is exposed to Iris' texture tracker. */
    public static synchronized boolean ensureRegistered() {
        RenderSystem.assertOnRenderThread();
        if (!IrisCompat.isLoaded()) return false;
        if (!supportsBackend()) {
            if (!reportedBackend) {
                reportedBackend = true;
                YesSteveModel.LOGGER.warn("[YSM] Iris 1.11.4 PBR requires OpenGL; its GPU texture ID adapter "
                        + "does not support Vulkan. YSM base textures remain enabled");
            }
            return false;
        }
        if (attempted) return registered;
        attempted = true;
        try {
            Class<?> registry = Class.forName("net.irisshaders.iris.pbr.loader.PBRTextureLoaderRegistry");
            Class<?> loader = Class.forName("net.irisshaders.iris.pbr.loader.PBRTextureLoader");
            Class<?> consumer = Class.forName("net.irisshaders.iris.pbr.loader.PBRTextureLoader$PBRTextureConsumer");
            Class<?> manager = Class.forName("net.irisshaders.iris.pbr.texture.PBRTextureManager");
            Class<?> textureApi = Class.forName("net.irisshaders.iris.mixinterface.GpuTextureInterface");
            textureManager = manager.getField("INSTANCE").get(null);
            deleteHolder = manager.getMethod("onDeleteTexture", int.class);
            textureId = textureApi.getMethod("iris$getGlId");
            Object adapter = createLoader(loader, consumer);
            registry.getMethod("register", Class.class, loader)
                    .invoke(registry.getField("INSTANCE").get(null), OuterFileTexture.class, adapter);
            registered = true;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException exception) {
            YesSteveModel.LOGGER.warn("[YSM] Iris PBR loader API is unavailable; using base textures", exception);
        }
        return registered;
    }

    static boolean supportsBackend() {
        var device = RenderSystem.tryGetDevice();
        return device != null && "OpenGL".equals(device.getDeviceInfo().backendName());
    }

    public static void onTextureUploaded(AbstractTexture texture) {
        if (!registered || !supportsBackend()) return;
        // Iris tracks AbstractTexture.getTexture(), while native RenderSetup only asks for its view.
        texture.getTexture();
    }

    /** The caller passes the owned GPU texture, never an ID from a different backend. */
    public static void invalidate(GpuTexture baseTexture) {
        if (baseTexture == null) return;
        RenderSystem.assertOnRenderThread();
        if (!registered || !supportsBackend()) return;
        try {
            deleteHolder.invoke(textureManager, (int) textureId.invoke(baseTexture));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException exception) {
            if (!reportedInvalidationFailure) {
                reportedInvalidationFailure = true;
                YesSteveModel.LOGGER.warn("[YSM] Could not invalidate Iris PBR material; reload shaders to refresh it", exception);
            }
        }
    }

    static Object createLoader(Class<?> loader, Class<?> consumer) throws NoSuchMethodException {
        loader.getMethod("load", AbstractTexture.class, ResourceManager.class, consumer);
        Method normal = consumer.getMethod("acceptNormalTexture", AbstractTexture.class);
        Method specular = consumer.getMethod("acceptSpecularTexture", AbstractTexture.class);
        return Proxy.newProxyInstance(loader.getClassLoader(), new Class<?>[]{loader}, (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "toString" -> "YSM Iris PBR texture loader";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> null;
                };
            }
            if (method.getName().equals("load") && args != null && args.length == 3
                    && args[0] instanceof OuterFileTexture texture) {
                supply(texture, args[2], normal, specular);
                return null;
            }
            throw new UnsupportedOperationException("Unsupported Iris PBR loader method: " + method);
        });
    }

    private static void supply(OuterFileTexture base, Object consumer, Method normal, Method specular)
            throws ReflectiveOperationException {
        // Iris closes its accepted textures on reload; the reusable model sources remain ours.
        OuterFileTexture normalCopy = null;
        OuterFileTexture specularCopy = null;
        Map<ShadersTextureType, ? extends AbstractTexture> sources = base.getSuffixTextures();
        try {
            normalCopy = copy(sources, ShadersTextureType.NORMAL);
            specularCopy = copy(sources, ShadersTextureType.SPECULAR);
            if (normalCopy != null) normal.invoke(consumer, normalCopy);
            if (specularCopy != null) specular.invoke(consumer, specularCopy);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            if (normalCopy != null) normalCopy.close();
            if (specularCopy != null) specularCopy.close();
            throw exception;
        }
    }

    private static OuterFileTexture copy(Map<ShadersTextureType, ? extends AbstractTexture> sources, ShadersTextureType type) {
        AbstractTexture suffix = sources.get(type);
        return suffix instanceof OuterFileTexture source ? source.loadPbrCopy() : null;
    }
}
