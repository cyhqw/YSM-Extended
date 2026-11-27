package com.elfmcys.yesstevemodel.compat.slashblade;

import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.ILoopType;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.enums.PlayState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.compat.CompatPolicy;

public final class SlashBladeCompat {

    private SlashBladeCompat() {
    }

    public static boolean isLoaded() {
        return CompatPolicy.SLASHBLADE && SlashBladeClientBridge.isLoaded();
    }

    public static boolean isSlashBladeItem(ItemStack itemStack) {
        return CompatPolicy.SLASHBLADE && SlashBladeClientBridge.isSlashBladeItem(itemStack);
    }

    public static String getComboAnimName(AnimationEvent<? extends LivingAnimatable<?>> event) {
        return CompatPolicy.SLASHBLADE ? SlashBladeClientBridge.getComboAnimName(event) : "";
    }

    public static PlayState handleSlashBladeAnim(LivingEntity livingEntity, AnimationEvent<? extends LivingAnimatable<?>> event, String str, ILoopType loopType) {
        return CompatPolicy.SLASHBLADE ? SlashBladeClientBridge.handleSlashBladeAnim(livingEntity, event, str, loopType) : null;
    }

    public static void registerControllerFunctions(CtrlBinding ctrlBinding) {
        if (CompatPolicy.SLASHBLADE) SlashBladeClientBridge.registerControllerFunctions(ctrlBinding);
    }

    public static boolean hasNewApi() {
        return CompatPolicy.SLASHBLADE && SlashBladeClientBridge.hasNewApi();
    }
}
