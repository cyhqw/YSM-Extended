package com.elfmcys.yesstevemodel.client.model.processor;

import com.elfmcys.yesstevemodel.client.model.ModelResourceBundle;
import com.elfmcys.yesstevemodel.geckolib3.core.controller.IAnimationController;
import com.elfmcys.yesstevemodel.client.entity.GeoEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.Animation;
import com.elfmcys.yesstevemodel.client.model.AnimationDataProvider;
import it.unimi.dsi.fastutil.objects.Object2ReferenceMap;
import it.unimi.dsi.fastutil.objects.Object2ReferenceMaps;
import it.unimi.dsi.fastutil.objects.Object2ReferenceRBTreeMap;
import org.apache.commons.lang3.function.TriFunction;

public class ParallelProcessor<T extends GeoEntity<?>, TModel> implements ModelProcessor<T, TModel> {

    private final ControllerSlot slot;

    private final String slotName;

    private final boolean allowExtraSlots;

    private final AnimationDataProvider<TModel> animationDataProvider;

    private final TriFunction<String, T, String, IAnimationController<T>> controllerFactory;

    public ParallelProcessor(String prefix, String slotName, boolean allowExtraSlots, AnimationDataProvider<TModel> animationDataProvider, TriFunction<String, T, String, IAnimationController<T>> controllerFactory) {
        this.slot = ControllerSlot.of(prefix, slotName);
        this.slotName = slotName;
        this.allowExtraSlots = allowExtraSlots;
        this.animationDataProvider = animationDataProvider;
        this.controllerFactory = controllerFactory;
    }

    @Override
    public ControllerFactory<T> process(TModel modelData, ModelResourceBundle resourceBundle) {
        Object2ReferenceRBTreeMap<String, String> matchedSlots = new Object2ReferenceRBTreeMap<>();
        Object2ReferenceMaps.fastForEach(this.animationDataProvider.getAnimationEntries(modelData, resourceBundle), entry -> {
            if (ControllerSlot.matches(entry.getKey(), slot.name(), false, allowExtraSlots)) {
                matchedSlots.put(entry.getKey(), null);
            }
        });
        Object2ReferenceMap<String, Animation> animations = this.animationDataProvider.getAnimations(modelData, resourceBundle);
        Object2ReferenceMaps.fastForEach(resourceBundle.getEvents(), event -> {
            if (ControllerSlot.matches(event.getKey(), slot.event(), false, allowExtraSlots)) {
                String controllerName = slot.fromEvent(event.getKey());
                String suffix = controllerName.substring(slot.name().length() + 1);
                String animationName = slotName + suffix;
                matchedSlots.put(controllerName, suffix.length() == 1 && ControllerSlot.isNumbered(suffix.charAt(0))
                        && animations.containsKey(animationName) ? animationName : null);
            }
        });
        Object2ReferenceMaps.fastForEach(animations, animEntry -> {
            String name = animEntry.getKey();
            if (name.length() == slotName.length() + 1 && name.startsWith(slotName)
                    && ControllerSlot.isNumbered(name.charAt(slotName.length())) && !animEntry.getValue().isEmpty()) {
                matchedSlots.put(slot.name() + '_' + name.charAt(slotName.length()), name);
            }
        });
        return (entity, consumer) -> {
            Object2ReferenceMaps.fastForEach(matchedSlots, entry -> {
                consumer.accept(this.controllerFactory.apply(entry.getKey(), entity, entry.getValue()));
            });
        };
    }
}
