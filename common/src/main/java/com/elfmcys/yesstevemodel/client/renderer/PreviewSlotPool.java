package com.elfmcys.yesstevemodel.client.renderer;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** A prepared GUI picture keeps its own texture until the GUI has drawn it. */
public final class PreviewSlotPool<T> implements AutoCloseable {
    private final List<T> slots = new ArrayList<>();
    private final Supplier<T> factory;
    private final Consumer<T> closer;
    private int used;

    public PreviewSlotPool(Supplier<T> factory, Consumer<T> closer) {
        this.factory = factory;
        this.closer = closer;
    }

    public void beginFrame() {
        used = 0;
    }

    public T acquire() {
        if (used == slots.size()) slots.add(factory.get());
        return slots.get(used++);
    }

    public void finishFrame() {
        while (slots.size() > used) closer.accept(slots.removeLast());
    }

    @Override
    public void close() {
        while (!slots.isEmpty()) closer.accept(slots.removeLast());
        used = 0;
    }
}
