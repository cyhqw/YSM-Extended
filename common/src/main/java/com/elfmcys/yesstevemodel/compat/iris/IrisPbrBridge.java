package com.elfmcys.yesstevemodel.compat.iris;

import com.elfmcys.yesstevemodel.YesSteveModel;
import com.elfmcys.yesstevemodel.client.texture.OuterFileTexture;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.server.packs.resources.ResourceManager;
import com.elfmcys.yesstevemodel.compat.oculus.ShadersTextureType;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Map;

/** Optional Iris 1.21.1 PBR loader extension. No texture units or pipeline state are changed here. */
public final class IrisPbrBridge {
    private static boolean attempted;
    private static boolean registered;
    private static Object textureManager;
    private static Method deleteHolder;
    private static boolean reportedInvalidationFailure;

    private IrisPbrBridge() {}

    /** Called before the base texture is uploaded, before Iris can cache its PBR holder. */
    public static synchronized boolean ensureRegistered() {
        RenderSystem.assertOnRenderThreadOrInit();
        if (attempted) return registered;
        attempted = true;
        if (!IrisCompat.isLoaded()) return false;
        try {
            Class<?> registry = Class.forName("net.irisshaders.iris.pbr.loader.PBRTextureLoaderRegistry");
            Class<?> loader = Class.forName("net.irisshaders.iris.pbr.loader.PBRTextureLoader");
            Class<?> consumer = Class.forName("net.irisshaders.iris.pbr.loader.PBRTextureLoader$PBRTextureConsumer");
            Class<?> manager = Class.forName("net.irisshaders.iris.pbr.texture.PBRTextureManager");
            textureManager = manager.getField("INSTANCE").get(null);
            deleteHolder = manager.getMethod("onDeleteTexture", int.class);
            Object adapter = createLoader(loader, consumer);
            registry.getMethod("register", Class.class, loader)
                    .invoke(registry.getField("INSTANCE").get(null), OuterFileTexture.class, adapter);
            registered = true;
        } catch (ReflectiveOperationException | LinkageError | IllegalArgumentException exception) {
            // Internal Iris extension: a changed API must leave ordinary textures usable.
            YesSteveModel.LOGGER.warn("[YSM] Iris PBR extension is unavailable; using base textures", exception);
        }
        return registered;
    }

    /** Must run on the render thread, before replacing/reuploading the base's PBR sources. */
    public static void invalidate(int baseTextureId) {
        RenderSystem.assertOnRenderThreadOrInit();
        if (baseTextureId < 0 || (!registered && !ensureRegistered())) return;
        try {
            deleteHolder.invoke(textureManager, baseTextureId);
        } catch (ReflectiveOperationException | LinkageError exception) {
            if (!reportedInvalidationFailure) {
                reportedInvalidationFailure = true;
                YesSteveModel.LOGGER.warn("[YSM] Could not invalidate Iris PBR holder; reload shaders to refresh the material", exception);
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
        // Iris owns and releases accepted textures on pack reload/base deletion. Never hand it
        // the model's reusable source object; every holder gets an independently uploaded copy.
        OuterFileTexture normalCopy = null;
        OuterFileTexture specularCopy = null;
        Map<ShadersTextureType, ? extends AbstractTexture> sources = base.getSuffixTextures();
        try {
            normalCopy = copy(sources, ShadersTextureType.NORMAL);
            specularCopy = copy(sources, ShadersTextureType.SPECULAR);
            if (normalCopy != null) normal.invoke(consumer, normalCopy);
            if (specularCopy != null) specular.invoke(consumer, specularCopy);
        } catch (ReflectiveOperationException | RuntimeException exception) {
            // Iris discards the entire consumer when the loader throws; even an already
            // accepted normal texture would otherwise leak if specular acceptance failed.
            if (normalCopy != null) normalCopy.releaseId();
            if (specularCopy != null) specularCopy.releaseId();
            throw exception;
        }
    }

    private static OuterFileTexture copy(Map<ShadersTextureType, ? extends AbstractTexture> sources, ShadersTextureType type) {
        AbstractTexture suffix = sources.get(type);
        return suffix instanceof OuterFileTexture source ? source.loadPbrCopy() : null;
    }
}
