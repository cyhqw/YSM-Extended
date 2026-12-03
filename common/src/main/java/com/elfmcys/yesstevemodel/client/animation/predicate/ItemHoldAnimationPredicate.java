package com.elfmcys.yesstevemodel.client.animation.predicate;

import com.elfmcys.yesstevemodel.client.renderer.state.PreviewContext;

import com.elfmcys.yesstevemodel.client.animation.IAnimationPredicate;
import com.elfmcys.yesstevemodel.client.animation.condition.ConditionManager;
import com.elfmcys.yesstevemodel.compat.ironsspellbooks.SpellbooksCompat;
import com.elfmcys.yesstevemodel.compat.slashblade.SlashBladeCompat;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.Animation;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.ILoopType;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.enums.PlayState;
import com.elfmcys.yesstevemodel.client.entity.IPreviewAnimatable;
import com.elfmcys.yesstevemodel.molang.runtime.ExpressionEvaluator;
import com.elfmcys.yesstevemodel.client.animation.condition.ConditionSwing;
import net.minecraft.world.InteractionHand;
import com.elfmcys.yesstevemodel.util.accessors.LivingEntitySwingAccess;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import org.apache.commons.lang3.StringUtils;

public class ItemHoldAnimationPredicate implements IAnimationPredicate<LivingAnimatable<?>> {
    private InteractionHand swingHand;
    private Item swingItem;

    @Override
    public PlayState predicate(AnimationEvent<LivingAnimatable<?>> event, ExpressionEvaluator<?> evaluator) {
        LivingEntity livingEntity = event.getAnimatable().getEntity();
        if (livingEntity == null || (event.getAnimatable() instanceof IPreviewAnimatable)) {
            this.swingHand = null;
            return PlayState.STOP;
        }
        // A swing must not keep overriding the arm or item locator after its item is replaced.
        if (this.swingHand != null && PreviewContext.itemInHand(livingEntity, this.swingHand).getItem() != this.swingItem) {
            event.getController().clearAnimation();
            this.swingHand = null;
        }
        PlayState playState = SpellbooksCompat.resolvePlayState(event, livingEntity);
        if (playState != null) {
            this.swingHand = null;
            return playState;
        }
        int i = event.getAnimatable().getModelAssembly().getModelData().getFormatVersion();
        if (!PreviewContext.isSleeping(livingEntity) && SlashBladeCompat.isSlashBladeItem(PreviewContext.itemInHand(livingEntity, InteractionHand.MAIN_HAND))) {
            this.swingHand = null;
            if (event.getController().isPlaying()) {
                event.getController().stopTransition();
            }
            String str = SlashBladeCompat.getComboAnimName(event);
            if (StringUtils.isNoneBlank(str)) {
                if (event.getAnimatable().getAnimation(str) != null) {
                    return IAnimationPredicate.playAnimationWithValid(event, str, ILoopType.EDefaultLoopTypes.PLAY_ONCE, i);
                }
                return PlayState.CONTINUE;
            }
        }
        if (livingEntity.isSwinging() && !PreviewContext.isSleeping(livingEntity)) {
            this.swingHand = livingEntity.getCurrentSwing().hand();
            this.swingItem = PreviewContext.itemInHand(livingEntity, this.swingHand).getItem();
            if (((LivingEntitySwingAccess) livingEntity).ysm$getSwingTicks() == 0 && event.getAnimatable().getPositionTracker().markProcessed(1)) {
                event.getController().stopTransition();
            }
            ConditionManager conditionManager = event.getAnimatable().getModelConfig();
            ConditionSwing conditionSwing = this.swingHand == InteractionHand.MAIN_HAND ? conditionManager.getSwingMainhand() : conditionManager.getSwingOffhand();
            if (conditionSwing != null) {
                String str2 = conditionSwing.doTest(livingEntity, this.swingHand);
                if (StringUtils.isNoneBlank(str2)) {
                    return playSwingAnimation(event, str2, i);
                }
            }
            return playSwingAnimation(event, this.swingHand == InteractionHand.MAIN_HAND ? "swing_hand" : "swing_offhand", i);
        }
        return PlayState.CONTINUE;
    }

    private PlayState playSwingAnimation(AnimationEvent<LivingAnimatable<?>> event, String name, int version) {
        Animation animation = event.getAnimatable().getAnimation(name);
        // Standalone swings release their last pose; hold/use and scripted controllers keep their loop policy.
        if (animation != null && animation.loop == ILoopType.EDefaultLoopTypes.HOLD_ON_LAST_FRAME) {
            return IAnimationPredicate.playAnimationWithLoop(event, name, ILoopType.EDefaultLoopTypes.PLAY_ONCE);
        }
        return IAnimationPredicate.playAnimationWithValid(event, name, ILoopType.EDefaultLoopTypes.PLAY_ONCE, version);
    }
}
