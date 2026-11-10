package com.elfmcys.yesstevemodel.client.model.processor;

import com.elfmcys.yesstevemodel.client.entity.GeoEntity;
import com.elfmcys.yesstevemodel.client.model.ModelResourceBundle;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Ordered animation processors shared by model-loading workers. */
public final class AnimationProcessorRegistry<T extends GeoEntity<?>, M> {
    private final List<ModelProcessor<T, M>> entries = new ArrayList<>();
    private boolean initialized;

    public synchronized ModelProcessor<T, M> register(ModelProcessor<T, M> processor) {
        if (processor == null) {
            throw new IllegalArgumentException("Animation processor must not be null");
        }
        entries.add(processor);
        return processor;
    }

    public synchronized void initializeOnce(Runnable registration) {
        if (initialized) {
            return;
        }
        int originalSize = entries.size();
        try {
            registration.run();
            initialized = true;
        } finally {
            // A failed initialization must be retryable without duplicating its entries.
            if (!initialized) {
                entries.subList(originalSize, entries.size()).clear();
            }
        }
    }

    public Consumer<T> buildAll(M model, ModelResourceBundle resources) {
        List<ModelProcessor<T, M>> snapshot;
        synchronized (this) {
            snapshot = List.copyOf(entries);
        }
        // Process outside the registry monitor; later registrations belong to later builds.
        List<ControllerFactory<T>> factories = snapshot.stream()
                .map(processor -> processor.process(model, resources))
                .filter(Objects::nonNull)
                .toList();
        return entity -> {
            Objects.requireNonNull(entity);
            factories.forEach(factory -> factory.create(entity, entity::addAnimationController));
        };
    }
}
