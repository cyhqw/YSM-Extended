package com.elfmcys.yesstevemodel.compat.touhoulittlemaid;

import com.elfmcys.yesstevemodel.client.animation.IAnimationPredicate;
import com.elfmcys.yesstevemodel.client.animation.molang.TLMBinding;
import com.elfmcys.yesstevemodel.client.entity.IPreviewAnimatable;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.geckolib3.core.enums.PlayState;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import java.util.Locale;
import java.util.function.Function;
import static com.elfmcys.yesstevemodel.compat.reflect.OptionalClientAccess.*;

/** Touhou Little Maid 1.5.3: read synchronized client state without installing any server hooks. */
public final class MaidClient {
    private static final String ROOT = "com.github.tartaricacid.touhoulittlemaid.";
    public static final String MAID = ROOT + "entity.passive.EntityMaid";
    private static final String CHAIR = ROOT + "entity.item.EntityChair";
    private static final String SIT = ROOT + "entity.item.EntitySit";
    private MaidClient() {}
    public static boolean isLoaded() { return type(MAID) != null; }
    public static boolean isMaid(Entity entity) { return instance(MAID, entity); }
    public static boolean isYsmMaid(Entity entity) { return isMaid(entity) && bool(call(entity, "isYsmModel")); }
    public static boolean isChair(Entity entity) { return instance(CHAIR, entity); }
    public static boolean isSit(Entity entity) { return instance(SIT, entity); }
    public static boolean isGohei(Item item) { return instance(ROOT + "item.ItemHakureiGohei", item); }
    public static String chairModel(Entity entity) { return isChair(entity) ? text(call(entity, "getModelId")) : ""; }
    // This legacy-named hook suppresses hand poses while fishing; tlm.is_sitting is a separate state.
    public static boolean isFishing(LivingEntity entity) { return isMaid(entity) && bool(call(entity, "hasFishingHook")); }

    public static void register(TLMBinding binding) {
        bind(binding, "is_begging", maid -> bool(call(maid, "isBegging")), false);
        bind(binding, "is_sitting", maid -> bool(call(maid, "isMaidInSittingPose")), false);
        bind(binding, "has_backpack", maid -> bool(call(maid, "hasBackpack")), false);
        bind(binding, "favorability_point", maid -> number(call(maid, "getFavorability")), 0);
        bind(binding, "favorability_level", maid -> number(call(call(maid, "getFavorabilityManager"), "getLevel")), 0);
        bind(binding, "task_id", maid -> text(call(call(maid, "getTask"), "getUid")), "");
        bind(binding, "schedule", maid -> enumName(call(maid, "getSchedule")), "");
        bind(binding, "activity", maid -> call(maid, "getScheduleDetail") instanceof Activity activity ? activity.getName() : "", "");
        bind(binding, "gomoku_win_count", maid -> number(call(call(maid, "getGameRecordManager"), "getGomokuWinCount")), 0);
        bind(binding, "gomoku_rank", maid -> number(call(type(ROOT + "entity.ai.brain.MaidGomokuAI"), "getRank", new Class<?>[]{type(MAID)}, maid)), 1);
        bind(binding, "game_statue", MaidClient::gameState, "");
        bind(binding, "backpack_type", maid -> text(call(call(maid, "getMaidBackpackType"), "getId")), "");
        bind(binding, "is_entity", maid -> "entity".equals(enumName(field(maid, "renderState"))), false);
        bind(binding, "is_statue", maid -> "statue".equals(enumName(field(maid, "renderState"))), false);
        bind(binding, "is_garage_kit", maid -> "garage_kit".equals(enumName(field(maid, "renderState"))), false);
        bind(binding, "show_item", maid -> {
            Object stack = call(maid, "getBackpackShowItem");
            return stack instanceof ItemStack item && !item.isEmpty() ? BuiltInRegistries.ITEM.getKey(item.getItem()).toString() : "";
        }, "");
    }

    private static void bind(TLMBinding binding, String name, Function<LivingEntity, Object> getter, Object fallback) {
        binding.livingEntityVar(name, context -> isMaid(context.entity()) ? getter.apply(context.entity()) : fallback);
    }

    private static String enumName(Object value) {
        return value instanceof Enum<?> constant ? constant.name().toLowerCase(Locale.ROOT) : "";
    }

    private static String gameState(LivingEntity maid) {
        if (!isSit(maid.getVehicle())) return "";
        Object record = call(maid, "getGameRecordManager");
        return bool(call(record, "isWin")) ? "win" : bool(call(record, "isLost")) ? "lost" : "";
    }

    public static PlayState interaction(AnimationEvent<LivingAnimatable<?>> event, LivingEntity entity, Entity vehicle) {
        if (event.getAnimatable() instanceof IPreviewAnimatable) return null;
        String animation = null;
        if (isChair(vehicle)) animation = "chair";
        else if (instance(ROOT + "entity.item.EntityBroom", vehicle)) animation = "broom";
        else if (isSit(vehicle)) {
            String joy = text(call(vehicle, "getJoyType"));
            for (String kind : new String[]{"GOMOKU", "BOOKSHELF", "COMPUTER", "KEYBOARD", "ON_HOME_MEAL"}) {
                Object type = field(type(ROOT + "entity.favorability.Type"), kind);
                if (joy.equals(text(call(type, "getTypeName")))) {
                    animation = kind.equals("ON_HOME_MEAL") ? "picnic" : kind.toLowerCase(Locale.ROOT);
                    break;
                }
            }
        }
        return animation == null ? null : IAnimationPredicate.playLoopAnimation(event, animation);
    }
}
