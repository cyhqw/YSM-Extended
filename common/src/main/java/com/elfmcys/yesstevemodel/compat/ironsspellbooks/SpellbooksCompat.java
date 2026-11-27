package com.elfmcys.yesstevemodel.compat.ironsspellbooks;

import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.enums.PlayState;
import net.minecraft.world.entity.LivingEntity;
import com.elfmcys.yesstevemodel.compat.CompatPolicy;

public final class SpellbooksCompat {

    private SpellbooksCompat() {
    }

    public static boolean isLoaded() {
        return CompatPolicy.IRONS_SPELLBOOKS && SpellbooksClientBridge.isLoaded();
    }

    public static void registerBindings(CtrlBinding binding) {
        if (CompatPolicy.IRONS_SPELLBOOKS) SpellbooksClientBridge.registerBindings(binding);
    }

    public static PlayState resolvePlayState(AnimationEvent<LivingAnimatable<?>> event, LivingEntity entity) {
        return CompatPolicy.IRONS_SPELLBOOKS ? SpellbooksClientBridge.resolvePlayState(event, entity) : null;
    }
}
