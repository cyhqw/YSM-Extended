package com.elfmcys.yesstevemodel.compat.touhoulittlemaid;

import com.elfmcys.yesstevemodel.client.animation.IAnimationPredicate;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.ILoopType;
import com.elfmcys.yesstevemodel.geckolib3.core.enums.PlayState;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;

import static com.elfmcys.yesstevemodel.compat.reflect.OptionalClientAccess.*;

/** The original maid motion priorities, evaluated against read-only 1.21.1 entity state. */
final class MaidClientPredicates {
    static final String[] GAME_STATES = {"game_win", "game_lost", "beg"};
    static final String[] RENDER_STATES = {"statue", "garage_kit"};

    private MaidClientPredicates() {
    }

    static PlayState main(AnimationEvent<MaidClientModel> event) {
        LivingEntity entity = event.getAnimatable().getEntity();
        Object renderState = field(entity, "renderState");
        if (renderState instanceof Enum<?> value && !value.name().equals("ENTITY")) return PlayState.STOP;
        if (entity.isPassenger()) return PlayState.STOP;
        String name = movement(entity, event.getLimbSwingAmount());
        ILoopType loop = name.equals("death") || name.equals("attacked") ? ILoopType.EDefaultLoopTypes.PLAY_ONCE : ILoopType.EDefaultLoopTypes.LOOP;
        PlayState slash = com.elfmcys.yesstevemodel.compat.slashblade.SlashBladeCompat.handleSlashBladeAnim(entity, event, name, loop);
        if (slash != null) return slash;
        PlayState gun = com.elfmcys.yesstevemodel.compat.gun.tacz.TacCompat.handleTaczAnimState(entity, event, name, loop);
        return gun != null ? gun : IAnimationPredicate.playAnimationWithLoop(event, name, loop);
    }

    static String movement(LivingEntity entity, float amount) {
        if (entity.isDeadOrDying()) return "death";
        if (entity.getPose() == Pose.SLEEPING) return "sleep";
        if (entity.isSwimming()) return "swim";
        if (entity.onClimbable()) {
            double vertical = entity.getY() - entity.yo;
            return vertical > 0 ? "ladder_up" : vertical < 0 ? "ladder_down" : "ladder_stillness";
        }
        if (bool(call(entity, "isMaidInSittingPose"))) return "sit";
        if (entity.isInWater() && !entity.onGround()) return "swim_stand";
        if (entity.hurtTime > 0) return "attacked";
        if (!entity.onGround() && !entity.isInWater()) return "jump";
        if (entity.onGround() && entity.isSprinting()) return "run";
        if (entity.onGround() && amount > 0.05f) return "walk";
        return "idle";
    }

    static PlayState game(AnimationEvent<MaidClientModel> event) {
        LivingEntity entity = event.getAnimatable().getEntity();
        if (MaidClient.isSit(entity.getVehicle())) {
            Object record = call(entity, "getGameRecordManager");
            if (bool(call(record, "isWin"))) return IAnimationPredicate.playLoopAnimation(event, "game_win");
            if (bool(call(record, "isLost"))) return IAnimationPredicate.playLoopAnimation(event, "game_lost");
        }
        return bool(call(entity, "isBegging")) ? IAnimationPredicate.playLoopAnimation(event, "beg") : PlayState.STOP;
    }

    static PlayState status(AnimationEvent<MaidClientModel> event) {
        Object state = field(event.getAnimatable().getEntity(), "renderState");
        if (state instanceof Enum<?> value) {
            if (value.name().equals("STATUE")) return IAnimationPredicate.playLoopAnimation(event, "statue");
            if (value.name().equals("GARAGE_KIT")) return IAnimationPredicate.playLoopAnimation(event, "garage_kit");
        }
        return PlayState.STOP;
    }

    static PlayState roulette(AnimationEvent<MaidClientModel> event) {
        MaidClientModel model = event.getAnimatable();
        String animation = model.localAnimation();
        if (animation.isEmpty() && bool(field(model.getEntity(), "rouletteAnimPlaying"))) {
            animation = text(field(model.getEntity(), "rouletteAnim"));
        }
        if (model.changedRoulette(animation)) event.getController().stopTransition();
        // Never clear TLM's rouletteAnimDirty or mutate any synchronized field.
        return animation.isEmpty() ? PlayState.STOP : IAnimationPredicate.predicate(event, animation);
    }
}
