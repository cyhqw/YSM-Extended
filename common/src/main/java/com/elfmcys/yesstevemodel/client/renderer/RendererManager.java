package com.elfmcys.yesstevemodel.client.renderer;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import com.elfmcys.yesstevemodel.compat.sbackpack.SBackpackCompat;
import com.elfmcys.yesstevemodel.compat.touhoulittlemaid.MaidRendering;
import com.elfmcys.yesstevemodel.geckolib3.geo.GpuSkinRenderer;
import org.jetbrains.annotations.Nullable;

public final class RendererManager {
    private static EntityRendererProvider.Context context;
    private static CustomPlayerRenderer playerRenderer;
    private static ProjectileRenderer projectileRenderer;
    private static HandItemRenderer handRenderer;
    private static VehicleRenderer vehicleRenderer;

    private RendererManager() {}

    public static void register() {
        // EntityRenderDispatcher reload supplies its freshly constructed native context.
    }

    public static void setContext(EntityRendererProvider.Context next) {
        context = next;
        playerRenderer = null;
        projectileRenderer = null;
        handRenderer = null;
        vehicleRenderer = null;
        GpuSkinRenderer.reload();
        MaidRendering.resetRenderer();
    }

    public static EntityRendererProvider.Context getContext() {
        if (context == null) throw new IllegalStateException("Entity renderer resources have not been loaded");
        return context;
    }

    public static void retainLevel(@Nullable ClientLevel level) {
        if (handRenderer != null) handRenderer.retainLevel(level);
    }

    private static void initRenderers() {
        EntityRendererProvider.Context resources = getContext();
        playerRenderer = new CustomPlayerRenderer(resources);
        projectileRenderer = new ProjectileRenderer(resources);
        handRenderer = new HandItemRenderer();
        vehicleRenderer = new VehicleRenderer(resources);
        SBackpackCompat.setupRenderLayers();
    }

    public static CustomPlayerRenderer getPlayerRenderer() {
        if (playerRenderer == null) initRenderers();
        return playerRenderer;
    }

    public static ProjectileRenderer getProjectileRenderer() {
        if (projectileRenderer == null) initRenderers();
        return projectileRenderer;
    }

    public static HandItemRenderer getHandRenderer() {
        if (handRenderer == null) initRenderers();
        return handRenderer;
    }

    public static VehicleRenderer getVehicleRenderer() {
        if (vehicleRenderer == null) initRenderers();
        return vehicleRenderer;
    }
}
