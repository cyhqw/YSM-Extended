package com.elfmcys.yesstevemodel.util;

import java.util.concurrent.*;

public final class YSMThreadPool {

    private static final ThreadPoolExecutor EXECUTOR = new ThreadPoolExecutor(Math.max(2, Runtime.getRuntime().availableProcessors() / 2), Math.max(2, Runtime.getRuntime().availableProcessors() / 2), 30, TimeUnit.SECONDS, new LinkedBlockingQueue(), runnable -> {
        Thread thread = new Thread(runnable, "YSM Worker");
        thread.setPriority(5);
        thread.setDaemon(true);
        return thread;
    });

    private static final ExecutorService SYNC_EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "YSM Sync");
        thread.setPriority(Thread.NORM_PRIORITY);
        thread.setDaemon(true);
        return thread;
    });

    private static final ScheduledExecutorService DOWNLOAD_TIMER = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "YSM Download Scheduler");
        thread.setDaemon(true);
        return thread;
    });

    private static final ExecutorService DOWNLOAD_IO = Executors.newFixedThreadPool(
            Math.max(2, Runtime.getRuntime().availableProcessors() - 1), runnable -> {
                Thread thread = new Thread(runnable, "YSM Download I/O");
                thread.setDaemon(true);
                return thread;
            });

    public static ModelDownloadScheduler downloads(java.util.function.IntSupplier concurrency,
                                                   java.util.function.LongSupplier bytesPerSecond) {
        return new ModelDownloadScheduler(DOWNLOAD_TIMER, DOWNLOAD_IO, concurrency, bytesPerSecond);
    }

    public static Future<?> submit(Runnable runnable) {
        return EXECUTOR.submit(runnable);
    }

    public static void execute(Runnable runnable) {
        EXECUTOR.execute(runnable);
    }

    public static <T> Future<T> submitCallable(Callable<T> callable) {
        return EXECUTOR.submit(callable);
    }

    public static Future<?> submitSync(Runnable runnable) {
        return SYNC_EXECUTOR.submit(runnable);
    }

}
