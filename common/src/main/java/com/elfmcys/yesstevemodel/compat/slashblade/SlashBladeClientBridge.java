package com.elfmcys.yesstevemodel.compat.slashblade;

import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.ILoopType;
import com.elfmcys.yesstevemodel.geckolib3.core.enums.PlayState;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.util.ItemTagsConstants;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.compat.motion.OptionalMotionApi;

import java.util.Optional;

public final class SlashBladeClientBridge {
    private static final String STATE_ACCESS = "mods.flammpfeil.slashblade.capability.slashblade.BladeStateAccess";
    private static final String FABRIC_STATE_ACCESS = "mods.flammpfeil.slashblade.capability.slashblade.CapabilitySlashBlade";
    private static final Class<?>[] ITEM_PARAMETER = {ItemStack.class};
    private SlashBladeClientBridge() { }

    public static boolean isLoaded() {
        return OptionalMotionApi.loaded("slashblade", STATE_ACCESS) || OptionalMotionApi.loaded("slashblade", FABRIC_STATE_ACCESS);
    }
    public static boolean hasNewApi() { return isLoaded(); }
    public static boolean isSlashBladeItem(ItemStack stack) {
        return !stack.isEmpty() && isLoaded() && (OptionalMotionApi.instance("mods.flammpfeil.slashblade.item.ItemSlashBlade", stack.getItem())
                || stack.is(ItemTagsConstants.SLASHBLADE));
    }
    public static Object state(ItemStack stack) {
        if (!isSlashBladeItem(stack)) return null;
        Object result = OptionalMotionApi.type(STATE_ACCESS) != null
                ? OptionalMotionApi.callStatic(STATE_ACCESS, "of", ITEM_PARAMETER, stack)
                : OptionalMotionApi.callStatic(FABRIC_STATE_ACCESS, "getBladeState", ITEM_PARAMETER, stack);
        return result instanceof Optional<?> optional ? optional.orElse(null) : null;
    }
    public static String getComboAnimName(AnimationEvent<? extends LivingAnimatable<?>> event) {
        return comboName(event.getAnimatable().getEntity());
    }
    static String normalizeName(String name, boolean onGround) {
        if (name.equals("slashblade:combo_a4_ex")) return "slashblade:combo_a4ex";
        if (!onGround && name.equals("slashblade:judgement_cut")) return "slashblade:judgement_cut_slash_air";
        if (!onGround && name.equals("slashblade:judgement_cut_slash_just2")) return "slashblade:judgement_cut_slash_air_just2";
        return name;
    }
    private static String comboName(LivingEntity entity) {
        Object state = state(entity.getMainHandItem());
        Object sequence = OptionalMotionApi.call(state, "getComboSeq");
        if (!(sequence instanceof ResourceLocation id)) return "";
        Object registry = OptionalMotionApi.staticField("mods.flammpfeil.slashblade.registry.ComboStateRegistry", "REGISTRY");
        if (registry == null) registry = OptionalMotionApi.staticField("mods.flammpfeil.slashblade.registry.ComboStateRegistry", "COMBO_STATE");
        if (!(registry instanceof Registry<?> combos)) return "";
        Object combo = combos.get(id);
        if (combo == null) return "";
        double timeout = OptionalMotionApi.number(OptionalMotionApi.call(combo, "getTimeoutMS"));
        if (id.toString().equals("slashblade:standby")) timeout -= 553;
        double elapsed = (entity.level().getGameTime() - OptionalMotionApi.number(OptionalMotionApi.call(state, "getLastActionTime"))) * 50;
        return elapsed < 0 || elapsed > timeout ? "" : normalizeName(id.toString(), entity.onGround());
    }
    public static PlayState handleSlashBladeAnim(LivingEntity entity, AnimationEvent<? extends LivingAnimatable<?>> event,
                                                String animation, ILoopType loopType) {
        if (!isSlashBladeItem(entity.getMainHandItem())) return null;
        String special = "slashblade:" + animation;
        event.getController().setAnimation(event.getAnimatable().getAnimation(special) == null ? animation : special, loopType);
        return PlayState.CONTINUE;
    }
    public static void registerControllerFunctions(CtrlBinding binding) {
        binding.livingEntityVar("slashblade_animation", ctx -> comboName(ctx.entity()));
    }
}
