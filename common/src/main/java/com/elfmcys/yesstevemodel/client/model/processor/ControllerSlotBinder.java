package com.elfmcys.yesstevemodel.client.model.processor;

import com.elfmcys.yesstevemodel.client.model.AnimationDataProvider;
import com.elfmcys.yesstevemodel.client.model.ModelResourceBundle;
import com.elfmcys.yesstevemodel.geckolib3.core.controller.IAnimationController;
import com.elfmcys.yesstevemodel.client.entity.GeoEntity;
import it.unimi.dsi.fastutil.objects.Object2ReferenceMaps;
import it.unimi.dsi.fastutil.objects.ObjectRBTreeSet;

import java.util.function.BiFunction;

public class ControllerSlotBinder<T extends GeoEntity<?>, TModel> implements ModelProcessor<T, TModel> {

    private final ControllerSlot slot;

    private final AnimationDataProvider<TModel> animationDataProvider;

    private final BiFunction<String, T, IAnimationController<T>> controllerFactory;

    public ControllerSlotBinder(String prefix, String slotName, AnimationDataProvider<TModel> animationDataProvider, BiFunction<String, T, IAnimationController<T>> controllerFactory) {
        this.slot = ControllerSlot.of(prefix, slotName);
        this.animationDataProvider = animationDataProvider;
        this.controllerFactory = controllerFactory;
    }

    @Override
    public ControllerFactory<T> process(TModel modelData, ModelResourceBundle resourceBundle) {
        ObjectRBTreeSet<String> controllerNames = new ObjectRBTreeSet<>();
        Object2ReferenceMaps.fastForEach(this.animationDataProvider.getAnimationEntries(modelData, resourceBundle), entry -> {
            if (ControllerSlot.matches(entry.getKey(), slot.name(), true, true)) {
                controllerNames.add(entry.getKey());
            }
        });
        Object2ReferenceMaps.fastForEach(resourceBundle.getEvents(), entry -> {
            if (ControllerSlot.matches(entry.getKey(), slot.event(), true, true)) {
                controllerNames.add(slot.fromEvent(entry.getKey()));
            }
        });
        return (entity, consumer) -> {
            for (String controllerName : controllerNames) {
                consumer.accept(this.controllerFactory.apply(controllerName, entity));
            }
        };
    }
}
