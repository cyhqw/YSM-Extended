package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.client.animation.molang.YSMBinding;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.Vector3v;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.MolangParser;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.context.AnimationContext;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.molang.runtime.ExpressionEvaluator;
import com.elfmcys.yesstevemodel.util.accessors.ProjectileStateAccessor;
import net.minecraft.core.registries.BuiltInRegistries;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import com.elfmcys.yesstevemodel.compat.curios.CuriosCompat;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

/**
 * Regression for the two parallel1 scale gates found in the user's local Alice arrow.
 * Uses the production launch capture, YSMBinding, Molang parser and keyframe vector evaluator.
 * Geometry, texture data and the private model file are not test resources.
 * This verifies effect-group selection, not the complete rendered projectile effect.
 */
class ProjectileLaunchMolangTest {
    private static Vector3v bowScale;
    private static Vector3v crossbowScale;

    @BeforeAll
    static void parseTheActualArrowGroupExpressions() throws Exception {
        MinecraftTestBootstrap.initialize();
        // The port defers Curios. Common JUnit execution has no Architectury transformer;
        // supply only that empty registration boundary, retaining the actual shoot_item_id binding.
        try (MockedStatic<CuriosCompat> ignored = mockStatic(CuriosCompat.class)) {
            MolangParser parser = new MolangParser(Map.of("ysm", YSMBinding.INSTANCE.initialize()));
            bowScale = scale(parser, "ysm.shoot_item_id=='minecraft:bow'");
            crossbowScale = scale(parser, "ysm.shoot_item_id=='minecraft:crossbow'");
        }
    }

    @Test
    void offhandBowEnablesItsArrowEffectGroupAfterTheUseActionHasEnded() {
        LivingEntity owner = owner(new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.BOW));
        assertCapturedScales(owner, "minecraft:bow", 1, 0);
    }

    @Test
    void mainHandBowSelectsTheSameArrowEffectsAsTheOffhandBow() {
        LivingEntity owner = owner(new ItemStack(Items.BOW), ItemStack.EMPTY);
        assertCapturedScales(owner, "minecraft:bow", 1, 0);
    }

    @Test
    void crossbowSelectsItsOwnArrowEffectsWithoutEnablingTheBowGroup() {
        LivingEntity owner = owner(ItemStack.EMPTY, new ItemStack(Items.CROSSBOW));
        assertCapturedScales(owner, "minecraft:crossbow", 0, 1);
    }

    @Test
    void formerMainHandOnlyCaptureDisablesBothGroupsForASwordAndOffhandBow() {
        LivingEntity owner = owner(new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.BOW));
        AbstractArrow arrow = arrow();
        String formerItemId = BuiltInRegistries.ITEM.getKey(owner.getMainHandItem().getItem()).toString();
        when(((ProjectileStateAccessor) arrow).getOwnerItemId()).thenReturn(formerItemId);

        assertScales(arrow, 0, 0);
    }

    private static void assertCapturedScales(LivingEntity owner, String itemId, float bow, float crossbow) {
        AbstractArrow arrow = arrow();
        ProjectileLaunchItem launch = new ProjectileLaunchItem();
        launch.capture(arrow, owner);
        assertEquals(itemId, launch.itemId());
        when(((ProjectileStateAccessor) arrow).getOwnerItemId()).thenAnswer(ignored -> launch.itemId());
        assertScales(arrow, bow, crossbow);

        // An equipment refresh after firing must not change the arrow's group selection.
        when(owner.getMainHandItem()).thenReturn(new ItemStack(Items.STICK));
        when(owner.getOffhandItem()).thenReturn(ItemStack.EMPTY);
        launch.capture(arrow, owner);
        assertScales(arrow, bow, crossbow);
    }

    private static void assertScales(AbstractArrow arrow, float bow, float crossbow) {
        var evaluator = ExpressionEvaluator.evaluator(new AnimationContext<>(arrow, null, null, null));
        assertEquals(new Vector3f(bow), bowScale.eval(evaluator), "Aris-guanpao-z scale (bow effect group)");
        assertEquals(new Vector3f(crossbow), crossbowScale.eval(evaluator), "Aris-gun-z scale (crossbow effect group)");
    }

    private static Vector3v scale(MolangParser parser, String expression) throws Exception {
        IValue value = parser.parseExpressionUnsafe(expression, false);
        return new Vector3v(value, value, value);
    }

    private static AbstractArrow arrow() {
        return mock(AbstractArrow.class, withSettings().extraInterfaces(ProjectileStateAccessor.class));
    }

    private static LivingEntity owner(ItemStack mainHand, ItemStack offhand) {
        LivingEntity owner = mock(LivingEntity.class);
        when(owner.getMainHandItem()).thenReturn(mainHand);
        when(owner.getOffhandItem()).thenReturn(offhand);
        when(owner.getUseItem()).thenReturn(ItemStack.EMPTY);
        return owner;
    }
}
