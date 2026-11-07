package com.elfmcys.yesstevemodel.compat.slashblade.neoforge;

import com.elfmcys.yesstevemodel.compat.slashblade.SlashBladeClientBridge;

import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.ILoopType;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.enums.PlayState;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

public final class SlashBladeCompatImpl {

    private SlashBladeCompatImpl() {
    }


    public static boolean isLoaded() {
        return SlashBladeClientBridge.isLoaded();
    }


    public static boolean isSlashBladeItem(ItemStack itemStack) {
        return SlashBladeClientBridge.isSlashBladeItem(itemStack);
    }


    public static String getComboAnimName(AnimationEvent<? extends LivingAnimatable<?>> event) {
        return SlashBladeClientBridge.getComboAnimName(event);
    }


    public static PlayState handleSlashBladeAnim(LivingEntity livingEntity, AnimationEvent<? extends LivingAnimatable<?>> event, String str, ILoopType loopType) {
        return SlashBladeClientBridge.handleSlashBladeAnim(livingEntity, event, str, loopType);
    }


    public static void registerControllerFunctions(CtrlBinding ctrlBinding) {
        SlashBladeClientBridge.registerControllerFunctions(ctrlBinding);
    }


    public static boolean hasNewApi() {
        return SlashBladeClientBridge.hasNewApi();
    }
}

