package com.elfmcys.yesstevemodel.client.renderer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** A prepared GUI picture keeps its own texture until the GUI has drawn it. */
public final class PreviewSlotPool<T> implements AutoCloseable {
    private record Slot<T>(T renderer, int width, int height) {}
    private final List<Slot<T>> slots = new ArrayList<>();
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
        return acquire(0, 0);
    }

    public T acquire(int width, int height) {
        // Different pages and HUD overlays can change their submission order between frames.
        // Never move a slot already referenced by a blit in this frame.
        for (int i = used; i < slots.size(); i++) {
            Slot<T> slot = slots.get(i);
            if (slot.width() != width || slot.height() != height) continue;
            if (i != used) Collections.swap(slots, used, i);
            used++;
            return slot.renderer();
        }
        if (used == slots.size()) slots.add(new Slot<>(factory.get(), width, height));
        else slots.set(used, new Slot<>(slots.get(used).renderer(), width, height));
        return slots.get(used++).renderer();
    }

    public void finishFrame() {
        while (slots.size() > used) closer.accept(slots.removeLast().renderer());
    }

    @Override
    public void close() {
        used = 0;
        finishFrame();
    }
}
