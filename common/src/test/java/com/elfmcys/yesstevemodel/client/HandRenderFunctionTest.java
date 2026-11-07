package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.client.animation.molang.functions.ctrl.HandRenderFunction;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.MolangParser;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.binding.ContextBinding;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.context.AnimationContext;
import com.elfmcys.yesstevemodel.molang.runtime.ExpressionEvaluator;
import com.elfmcys.yesstevemodel.molang.runtime.binding.ValueConversions;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.mockito.MockedStatic;
import com.elfmcys.yesstevemodel.compat.slashblade.SlashBladeCompat;
import com.elfmcys.yesstevemodel.compat.touhoulittlemaid.TouhouLittleMaidCompat;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class HandRenderFunctionTest {
    private MockedStatic<SlashBladeCompat> slashBlade;
    private MockedStatic<TouhouLittleMaidCompat> maid;

    @BeforeEach
    void optionalLoaderBoundaries() {
        slashBlade = mockStatic(SlashBladeCompat.class);
        maid = mockStatic(TouhouLittleMaidCompat.class);
    }

    @AfterEach
    void closeOptionalLoaderBoundaries() {
        maid.close();
        slashBlade.close();
    }

    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @ParameterizedTest
    @EnumSource(InteractionHand.class)
    void useAndSwingOnlyMatchTheHandPerformingTheAction(InteractionHand activeHand) throws Exception {
        LivingEntity owner = mock(LivingEntity.class);
        when(owner.getItemBySlot(any())).thenReturn(new ItemStack(Items.BOW));
        when(owner.isUsingItem()).thenReturn(true);
        when(owner.getUsedItemHand()).thenReturn(activeHand);
        owner.swinging = true;
        owner.swingingArm = activeHand;
        ContextBinding ctrl = new ContextBinding();
        ctrl.function("hold", HandRenderFunction.createAlways());
        ctrl.function("use", HandRenderFunction.createWhenUsing());
        ctrl.function("swing", HandRenderFunction.createWhenSwinging());
        MolangParser parser = new MolangParser(Map.of("ctrl", ctrl));
        var evaluator = ExpressionEvaluator.evaluator(new AnimationContext<>(owner, null, null, null));

        for (String selector : new String[]{"$minecraft:bow", "#yes_steve_model:bows", ":bow"}) {
            for (InteractionHand hand : InteractionHand.values()) {
                String arguments = "('" + (hand == InteractionHand.MAIN_HAND ? "mainhand" : "offhand") + "', '" + selector + "')";
                assertTrue(ValueConversions.asBoolean(parser.parseExpressionUnsafe("ctrl.hold" + arguments, false).evalUnsafe(evaluator)));
                for (String action : new String[]{"use", "swing"}) {
                    var expression = parser.parseExpressionUnsafe("ctrl." + action + arguments, false);
                    assertEquals(hand == activeHand, ValueConversions.asBoolean(expression.evalUnsafe(evaluator)), action + arguments);
                    when(owner.isSleeping()).thenReturn(true);
                    assertFalse(ValueConversions.asBoolean(expression.evalUnsafe(evaluator)), "Sleeping must suppress " + action);
                    when(owner.isSleeping()).thenReturn(false);
                }
            }
        }
        when(owner.isUsingItem()).thenReturn(false);
        owner.swinging = false;
        for (String hand : new String[]{"mainhand", "offhand"}) {
            for (String action : new String[]{"use", "swing"}) {
                assertFalse(ValueConversions.asBoolean(parser.parseExpressionUnsafe("ctrl." + action + "('" + hand + "', ':bow')", false).evalUnsafe(evaluator)));
            }
        }
    }
}
