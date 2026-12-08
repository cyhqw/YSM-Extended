package com.elfmcys.yesstevemodel.client.entity;

import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.util.YSMThreadPool;
import it.unimi.dsi.fastutil.objects.ObjectListIterator;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.client.renderer.culling.Frustum;
import org.jetbrains.annotations.Nullable;

import java.lang.ref.WeakReference;

public class EntityRenderCache {

    private static final ReferenceArrayList<WeakReference<GeoEntity<?>>> weakRefs = new ReferenceArrayList<>(64);

    private static final ReferenceArrayList<GeoEntity<?>> strongRefs = new ReferenceArrayList<>(16);

    private static long frameIndex;
    private static boolean extracting;

    public static long frameIndex() {
        return frameIndex;
    }

    static boolean isExtracting() {
        return extracting;
    }

    public static void register(GeoEntity<?> entity) {
        weakRefs.add(new WeakReference<>(entity));
    }

    public static void tick(float partialTick) {
        tick(partialTick, null);
    }

    public static void tick(float partialTick, @Nullable Frustum frustum) {
        // Nested/restarted world passes must finish the previous submitted frame first.
        clear();
        frameIndex++;
        if (Minecraft.getInstance().player == null) {
            return;
        }
        extracting = true;
        ObjectListIterator<WeakReference<GeoEntity<?>>> it = weakRefs.iterator();
        while (it.hasNext()) {
            GeoEntity geoEntity = (GeoEntity) ((WeakReference<?>) it.next()).get();
            if (geoEntity == null) {
                it.remove();
            } else if (!geoEntity.isDebugMode()) {
                it.remove();
            } else {
                geoEntity.tickModel();
                if (geoEntity.supportsAsync() && geoEntity.isModelInitialized() && geoEntity.isModelReady()) {
                    geoEntity.updateFrameVisibility(frameIndex, frustum);
                    Entity entity = geoEntity.getEntity();
                    if (entity instanceof AbstractClientPlayer) {
                        if (entity instanceof LocalPlayer) {
                            if (!GeneralConfig.DISABLE_SELF_MODEL.get()) {
                                strongRefs.add(geoEntity);
                            }
                        } else if (!GeneralConfig.DISABLE_OTHER_MODEL.get()) {
                            strongRefs.add(geoEntity);
                        }
                    } else if (entity instanceof Projectile) {
                        if (!GeneralConfig.DISABLE_PROJECTILE_MODEL.get()) {
                            strongRefs.add(geoEntity);
                        }
                    } else if (!GeneralConfig.DISABLE_VEHICLE_MODEL.get()) {
                        strongRefs.add(geoEntity);
                    }
                }
            }
        }
        submitBatches(partialTick);
    }

    private static void submitBatches(float partialTick) {
        int size = strongRefs.size();
        if (size == 0) return;
        for (int index = 0; index < size; index++) {
            strongRefs.get(index).prepareAsyncUpdate();
        }
        int workers = Math.max(2, Runtime.getRuntime().availableProcessors() / 2);
        int batchCount = Math.min(workers, (size + 3) / 4);
        int batchSize = (size + batchCount - 1) / batchCount;
        for (int start = 0; start < size; start += batchSize) {
            int from = start;
            int to = Math.min(size, start + batchSize);
            Runnable batch = () -> {
                for (int index = from; index < to; index++) {
                    strongRefs.get(index).runAsyncUpdate(partialTick);
                }
            };
            try {
                YSMThreadPool.submit(batch);
            } catch (RuntimeException rejected) {
                // Every prepared completion must finish even if the executor rejects work.
                batch.run();
            }
        }
    }

    public static void clear() {
        extracting = false;
        ObjectListIterator<GeoEntity<?>> it = strongRefs.iterator();
        while (it.hasNext()) {
            try {
                it.next().finishWorldFrame();
            } catch (Throwable th) {
                th.printStackTrace();
            }
        }
        strongRefs.clear();
    }
}
