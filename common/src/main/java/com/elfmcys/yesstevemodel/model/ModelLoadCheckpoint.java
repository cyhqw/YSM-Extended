package com.elfmcys.yesstevemodel.model;

/** Cooperative stage boundaries; never interrupts a native decoder. */
public final class ModelLoadCheckpoint {
    private static final ThreadLocal<Runnable> CHECK = new ThreadLocal<>();
    private ModelLoadCheckpoint() {}
    public static void check() {
        Runnable check = CHECK.get();
        if (check != null) check.run();
    }
    static void install(Runnable check) { CHECK.set(check); }
    static void clear() { CHECK.remove(); }
}
