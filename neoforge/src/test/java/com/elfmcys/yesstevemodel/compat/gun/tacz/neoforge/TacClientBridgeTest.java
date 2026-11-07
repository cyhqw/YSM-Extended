package com.elfmcys.yesstevemodel.compat.gun.tacz.neoforge;

import com.elfmcys.yesstevemodel.client.animation.condition.ConditionManager;
import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.Animation;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.ILoopType;
import com.elfmcys.yesstevemodel.geckolib3.core.controller.PredicateBasedController;
import com.elfmcys.yesstevemodel.geckolib3.core.enums.PlayState;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.MolangParser;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.binding.ContextBinding;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.context.AnimationContext;
import com.elfmcys.yesstevemodel.molang.runtime.ExpressionEvaluator;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ReloadState;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.api.item.nbt.GunItemDataAccessor;
import com.tacz.guns.resource.index.CommonGunIndex;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.fml.ModList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import com.elfmcys.yesstevemodel.compat.gun.tacz.ConditionTAC;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.*;

class TacClientBridgeTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void componentGunIdSelectsCustomModelAndChangesWhenSwitchingGuns() throws Exception {
        Item item = gunItem();
        ItemStack first = gun(item, "tacz:ak47");
        ItemStack second = gun(item, "custom:laser");
        assertSame(first.getItem(), second.getItem());
        assertEquals(Identifier.parse("tacz:ak47"), TacClientBridge.getGunId(first));
        assertEquals(Identifier.parse("custom:laser"), TacClientBridge.getGunId(second));

        LivingEntity entity = operator(first, false);
        CtrlBinding binding = newBinding();
        TacClientBridge.registerControllerFunctions(binding);
        MolangParser parser = new MolangParser(Map.of("ctrl", binding));
        assertTrue(evalBoolean(parser, entity, "ctrl.tac_hold_gun && ctrl.tac_gun_id == 'tacz:ak47'"));
        when(entity.getMainHandItem()).thenReturn(second);
        assertTrue(evalBoolean(parser, entity, "ctrl.tac_gun_id == 'custom:laser'"));
        assertFalse(evalBoolean(parser, entity, "ctrl.tac_gun_id == 'tacz:ak47'"));
        when(entity.getMainHandItem()).thenReturn(new ItemStack(Items.STICK));
        assertTrue(evalBoolean(parser, entity, "!ctrl.tac_hold_gun && ctrl.tac_gun_id == ''"));
        assertNull(TacClientBridge.getGunId(ItemStack.EMPTY));
    }

    @Test
    void variablesReadSyncedAndLocalStatesAndClearAfterUnequipping() throws Exception {
        LivingEntity entity = operator(gun(gunItem(), "tacz:ak47"), true);
        IGunOperator operator = (IGunOperator) entity;
        when(operator.getSynAimingProgress()).thenReturn(0.8f);
        when(operator.getSynShootCoolDown()).thenReturn(0L);
        when(((IClientPlayerGunOperator) entity).getClientShootCoolDown()).thenReturn(150L);
        when(operator.getSynMeleeCoolDown()).thenReturn(100L);
        when(operator.getSynDrawCoolDown()).thenReturn(100L);
        ReloadState reload = new ReloadState();
        reload.setStateType(ReloadState.StateType.EMPTY_RELOAD_FEEDING);
        reload.setCountDown(1000L);
        when(operator.getSynReloadState()).thenReturn(reload);
        CtrlBinding binding = newBinding();
        TacClientBridge.registerControllerFunctions(binding);
        MolangParser parser = new MolangParser(Map.of("ctrl", binding));
        assertTrue(evalBoolean(parser, entity, "ctrl.tac_is_fire && ctrl.tac_is_aim && ctrl.tac_is_reload && ctrl.tac_is_melee && ctrl.tac_is_draw"));
        assertTrue(evalBoolean(parser, entity, "ctrl.tac_fire_mode == 'AUTO'"));
        when(entity.getMainHandItem()).thenReturn(ItemStack.EMPTY);
        assertTrue(evalBoolean(parser, entity, "!ctrl.tac_is_fire && !ctrl.tac_is_aim && !ctrl.tac_is_reload && !ctrl.tac_is_melee && !ctrl.tac_is_draw"));
        assertTrue(evalBoolean(parser, entity, "ctrl.tac_fire_mode == ''"));
    }

    @Test
    void customGunAnimationWinsEvenBeforeTheGunIndexIsAvailable() {
        Fixture fixture = new Fixture("custom:laser");
        fixture.condition.addTest("tac:hold$custom:laser");
        fixture.clip("tac:hold$custom:laser");
        assertEquals(PlayState.CONTINUE, TacClientBridge.handleGunHoldAnimState(fixture.stack, fixture.event));
        verify(fixture.controller).setAnimation("tac:hold$custom:laser", ILoopType.EDefaultLoopTypes.LOOP);
        assertEquals("", fixture.condition.doTest(Identifier.parse("custom:other"), "tac:hold:"));
    }

    @Test
    void typeFallbackChoosesAimRunAndProneAnimations() {
        Fixture fixture = new Fixture("tacz:glock_17");
        CommonGunIndex index = mock(CommonGunIndex.class);
        when(index.getType()).thenReturn("pistol");
        try (var api = mockStatic(TimelessAPI.class)) {
            api.when(() -> TimelessAPI.getCommonGunIndex(Identifier.parse("tacz:glock_17"))).thenReturn(Optional.of(index));
            fixture.clip("tac:aim:pistol");
            when(((IGunOperator) fixture.entity).getSynAimingProgress()).thenReturn(1f);
            TacClientBridge.handleGunHoldAnimState(fixture.stack, fixture.event);
            verify(fixture.controller).setAnimation("tac:aim:pistol", ILoopType.EDefaultLoopTypes.LOOP);
            fixture.clip("tac:run:pistol");
            when(((IGunOperator) fixture.entity).getSynAimingProgress()).thenReturn(0f);
            when(fixture.entity.onGround()).thenReturn(true);
            when(fixture.entity.isSprinting()).thenReturn(true);
            TacClientBridge.handleGunHoldAnimState(fixture.stack, fixture.event);
            verify(fixture.controller).setAnimation("tac:run:pistol", ILoopType.EDefaultLoopTypes.LOOP);
            fixture.clip("tac:climbing:pistol");
            when(fixture.entity.getPose()).thenReturn(Pose.SWIMMING);
            TacClientBridge.handleGunHoldAnimState(fixture.stack, fixture.event);
            verify(fixture.controller).setAnimation("tac:climbing:pistol", ILoopType.EDefaultLoopTypes.LOOP);
        }
    }

    @Test
    void repeatFireRestartsTheCustomOneShot() {
        Fixture fixture = new Fixture("custom:laser");
        fixture.condition.addTest("tac:hold:fire$custom:laser");
        fixture.clip("tac:hold:fire$custom:laser");
        when(((IGunOperator) fixture.entity).getSynShootCoolDown()).thenReturn(150L);
        when(fixture.animatable.isExtraRenderFlag()).thenReturn(true);
        assertEquals(PlayState.CONTINUE, TacClientBridge.handleGunActionAnimState(fixture.stack, fixture.event));
        verify(fixture.controller).stopTransition();
        verify(fixture.animatable).setExtraRenderFlag(false);
        verify(fixture.controller).setAnimation("tac:hold:fire$custom:laser", ILoopType.EDefaultLoopTypes.PLAY_ONCE);
    }

    @Test
    void absentModPreservesNeutralBindingsAndVanillaFallback() throws Exception {
        ModList mods = mock(ModList.class);
        try (var modList = mockStatic(ModList.class)) {
            modList.when(ModList::get).thenReturn(mods);
            assertFalse(TacCompatImpl.isLoaded());
            assertNull(TacCompatImpl.getGunTexture(new ItemStack(Items.STICK)));
            assertNull(TacCompatImpl.handleGunHoldAnimState(ItemStack.EMPTY, null));
            assertNull(TacCompatImpl.handleGunActionAnimState(ItemStack.EMPTY, null));
            CtrlBinding binding = newBinding();
            TacCompatImpl.registerControllerFunctions(binding);
            MolangParser parser = new MolangParser(Map.of("ctrl", binding));
            assertTrue(evalBoolean(parser, mock(LivingEntity.class), "!ctrl.tac_hold_gun && ctrl.tac_gun_id == '' && ctrl.tac_gun_type == ''"));
        }
    }

    private static CtrlBinding newBinding() throws Exception {
        return mock(CtrlBinding.class, delegatesTo(new ContextBinding()));
    }

    private static boolean evalBoolean(MolangParser parser, LivingEntity entity, String expression) throws Exception {
        Object value = parser.parseExpressionUnsafe(expression, false).evalUnsafe(
                ExpressionEvaluator.evaluator(new AnimationContext<>(entity, null, null, null)));
        return value instanceof Boolean bool ? bool : ((Number) value).doubleValue() != 0;
    }

    private static Item gunItem() {
        Item item = mock(Item.class, withSettings().extraInterfaces(GunItemDataAccessor.class));
        GunItemDataAccessor gun = (GunItemDataAccessor) item;
        when(gun.getGunId(any(ItemStack.class))).thenCallRealMethod();
        when(gun.getFireMode(any(ItemStack.class))).thenCallRealMethod();
        return item;
    }

    private static ItemStack gun(Item item, String id) {
        // Keep a real ItemStack/component container and substitute only the unregistered test item.
        ItemStack stack = spy(new ItemStack(Items.STICK));
        doReturn(item).when(stack).getItem();
        CompoundTag data = new CompoundTag();
        data.putString("GunId", id);
        data.putString("GunFireMode", FireMode.AUTO.name());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        return stack;
    }

    private static LivingEntity operator(ItemStack stack, boolean local) {
        LivingEntity entity = mock(LivingEntity.class, withSettings().extraInterfaces(local
                ? new Class<?>[]{IGunOperator.class, IClientPlayerGunOperator.class} : new Class<?>[]{IGunOperator.class}));
        when(entity.getMainHandItem()).thenReturn(stack);
        when(entity.getPose()).thenReturn(Pose.STANDING);
        return entity;
    }

    @SuppressWarnings("unchecked")
    private static class Fixture {
        final ItemStack stack;
        final LivingEntity entity;
        final LivingAnimatable<LivingEntity> animatable = mock(LivingAnimatable.class);
        final PredicateBasedController<LivingAnimatable<LivingEntity>> controller = mock(PredicateBasedController.class);
        final AnimationEvent<LivingAnimatable<LivingEntity>> event = mock(AnimationEvent.class);
        final ConditionTAC condition = new ConditionTAC();

        Fixture(String id) {
            stack = gun(gunItem(), id);
            entity = operator(stack, false);
            ConditionManager config = mock(ConditionManager.class);
            when(config.getTAC()).thenReturn(condition);
            when(animatable.getModelConfig()).thenReturn(config);
            when(animatable.getEntity()).thenReturn(entity);
            when(event.getAnimatable()).thenReturn(animatable);
            when(event.getController()).thenReturn(controller);
        }

        void clip(String name) { when(animatable.getAnimation(name)).thenReturn(mock(Animation.class)); }
    }
}
