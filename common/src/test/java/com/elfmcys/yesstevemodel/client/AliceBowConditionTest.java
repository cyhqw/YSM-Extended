package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.client.animation.molang.functions.ctrl.HandRenderFunction;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.MolangParser;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.binding.ContextBinding;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.context.AnimationContext;
import com.elfmcys.yesstevemodel.molang.runtime.ExpressionEvaluator;
import com.elfmcys.yesstevemodel.molang.runtime.binding.ValueConversions;
import com.elfmcys.yesstevemodel.util.ItemTagsConstants;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** The actual hold/use predicates from Alice's player.parallel_6, without private model assets. */
class AliceBowConditionTest {
    private static final String DRAW_WEAPON = "!(ctrl.tac_gun_id=='crh2ground:ztz100_tangdao')&&(ctrl.hold('mainhand', '#yes_steve_model:bows')||ctrl.hold('offhand', '#yes_steve_model:bows')||ctrl.hold('mainhand', '#yes_steve_model:crossbows')||ctrl.hold('offhand', '#yes_steve_model:crossbows'))";
    private static final String CHARGE_BOW = "ctrl.use('mainhand', '#yes_steve_model:bows')||ctrl.use('offhand', '#yes_steve_model:bows')";

    @BeforeAll
    static void bootstrapWithoutServerDataTags() {
        MinecraftTestBootstrap.initialize();
    }

    @ParameterizedTest
    @EnumSource(InteractionHand.class)
    void actualModelConditionsRecognizeHoldingAndUsingABowWithoutServerTags(InteractionHand hand) throws Exception {
        ItemStack bow = new ItemStack(Items.BOW);
        assertFalse(bow.is(ItemTagsConstants.BOWS), "Reproduce the absent server YSM tag that blocked the original expression");
        LivingEntity owner = mock(LivingEntity.class);
        EquipmentSlot heldSlot = hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND;
        when(owner.getItemBySlot(any())).thenAnswer(call -> call.getArgument(0) == heldSlot ? bow : ItemStack.EMPTY);
        ContextBinding ctrl = new ContextBinding();
        ctrl.function("hold", HandRenderFunction.createAlways());
        ctrl.function("use", HandRenderFunction.createWhenUsing());
        // Match both loaders' disabled-TACZ binding. String constValue currently stores an AST
        // object that IdentifierExpression.get cannot evaluate as a bound constant.
        ctrl.livingEntityVar("tac_gun_id", context -> "");
        MolangParser parser = new MolangParser(Map.of("ctrl", ctrl));
        var evaluator = ExpressionEvaluator.evaluator(new AnimationContext<>(owner, null, null, null));
        var draw = parser.parseExpressionUnsafe(DRAW_WEAPON, false);
        var charge = parser.parseExpressionUnsafe(CHARGE_BOW, false);

        assertTrue(ValueConversions.asBoolean(draw.evalUnsafe(evaluator)), "default must be able to enter the model's weapon-draw state");
        assertFalse(ValueConversions.asBoolean(charge.evalUnsafe(evaluator)), "Holding is distinct from drawing the bowstring");
        when(owner.isUsingItem()).thenReturn(true);
        when(owner.getUsedItemHand()).thenReturn(hand);
        assertTrue(ValueConversions.asBoolean(charge.evalUnsafe(evaluator)), "Using must enter the authored charging branch");
        when(owner.isUsingItem()).thenReturn(false);
        assertFalse(ValueConversions.asBoolean(charge.evalUnsafe(evaluator)), "Releasing must leave the use condition");
        assertTrue(ValueConversions.asBoolean(draw.evalUnsafe(evaluator)), "Releasing does not mean the bow was put away");
        assertFalse(bow.is(ItemTagsConstants.BOWS), "Model evaluation must not mutate gameplay tags");
    }
}
