package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.Util;
import org.lwjgl.opengl.GL;
import oshi.SystemInfo;
import oshi.hardware.GlobalMemory;

import java.util.concurrent.CompletableFuture;

import static org.lwjgl.opengl.GL11.glGetInteger;
import static org.lwjgl.opengl.NVXGPUMemoryInfo.GL_GPU_MEMORY_INFO_CURRENT_AVAILABLE_VIDMEM_NVX;
import static org.lwjgl.opengl.NVXGPUMemoryInfo.GL_GPU_MEMORY_INFO_TOTAL_AVAILABLE_MEMORY_NVX;

/** Samples memory pressure for idle mesh eviction without waiting for OS counters during a draw. */
final class GpuMemoryPressure {
    private static final long SAMPLE_NANOS = 2_000_000_000L;
    private CompletableFuture<Double> pending;
    private GlobalMemory memory;
    private long lastSample;
    private double systemFree = 1.0;
    private double gpuFree = 1.0;

    double availableFraction(long now) {
        if (pending != null && pending.isDone()) {
            systemFree = pending.isCompletedExceptionally() ? 1.0 : pending.resultNow();
            pending = null;
        }
        if (lastSample == 0 || now - lastSample >= SAMPLE_NANOS) {
            lastSample = now;
            gpuFree = sampleGpu();
            if (pending == null) {
                pending = CompletableFuture.supplyAsync(this::sampleSystem, Util.nonCriticalIoPool());
            }
        }
        return Math.min(systemFree, gpuFree);
    }

    private double sampleSystem() {
        if (memory == null) memory = new SystemInfo().getHardware().getMemory();
        return fraction(memory.getAvailable(), memory.getTotal());
    }

    private static double sampleGpu() {
        if (!RenderSystem.isOnRenderThread() || !GL.getCapabilities().GL_NVX_gpu_memory_info) return 1.0;
        return fraction(glGetInteger(GL_GPU_MEMORY_INFO_CURRENT_AVAILABLE_VIDMEM_NVX),
                glGetInteger(GL_GPU_MEMORY_INFO_TOTAL_AVAILABLE_MEMORY_NVX));
    }

    private static double fraction(long available, long total) {
        return total > 0 && available >= 0 ? Math.min(1.0, (double) available / total) : 1.0;
    }
}
