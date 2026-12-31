package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.mojang.blaze3d.systems.DeviceInfo;
import com.mojang.blaze3d.systems.DeviceType;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.util.Util;
import oshi.SystemInfo;
import oshi.hardware.GlobalMemory;

import java.util.concurrent.CompletableFuture;

/** Optional pressure signal for retiring unused meshes. Hardware queries stay off the render thread. */
final class GpuMemoryPressure {
    private static final long SAMPLE_NANOS = 2_000_000_000L;
    private CompletableFuture<Double> pending;
    private long lastSample;
    private double availableFraction = 1.0;
    private GlobalMemory memory;
    private long dedicatedBytes;

    double availableFraction(long now, long meshBytes) {
        if (pending != null) {
            if (!pending.isDone()) return availableFraction;
            // An unavailable counter only affects this sample, never a draw.
            availableFraction = pending.isCompletedExceptionally() ? 1.0 : pending.resultNow();
            pending = null;
        }
        if (lastSample == 0 || now - lastSample >= SAMPLE_NANOS) {
            lastSample = now;
            DeviceInfo device = RenderSystem.getDevice().getDeviceInfo();
            pending = CompletableFuture.supplyAsync(() -> sample(device, meshBytes), Util.nonCriticalIoPool());
        }
        return availableFraction;
    }

    private double sample(DeviceInfo device, long meshBytes) {
        if (memory == null) {
            var hardware = new SystemInfo().getHardware();
            memory = hardware.getMemory();
            // An integrated GPU can use shared system memory beyond its dedicated reservation.
            if (device.type() != DeviceType.INTEGRATED && device.type() != DeviceType.CPU) {
                String name = device.name().split("/", 2)[0].strip();
                var matches = hardware.getGraphicsCards().stream()
                        .filter(candidate -> candidate.getName().equalsIgnoreCase(name)).toList();
                if (matches.size() == 1) dedicatedBytes = matches.getFirst().getVRam();
            }
        }
        long available = memory.getAvailable();
        long total = memory.getTotal();
        double systemFree = total > 0 && available >= 0 ? Math.min(1.0, (double) available / total) : 1.0;
        // The OSHI version bundled with 26.2 exposes capacity only. Count our resident vertex buffers.
        if (dedicatedBytes <= 0) return systemFree;
        return Math.clamp(1.0 - (double) meshBytes / dedicatedBytes, 0.0, systemFree);
    }
}
