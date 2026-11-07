package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.client.animation.condition.ConditionHold;
import com.elfmcys.yesstevemodel.client.animation.condition.ConditionSwing;
import com.elfmcys.yesstevemodel.client.animation.condition.ConditionUse;
import com.elfmcys.yesstevemodel.client.animation.molang.YSMBinding;
import com.elfmcys.yesstevemodel.client.animation.molang.functions.ctrl.Armor;
import com.elfmcys.yesstevemodel.client.animation.molang.functions.ctrl.HandRenderFunction;
import com.elfmcys.yesstevemodel.client.entity.PlayerEntityFrameState;
import com.elfmcys.yesstevemodel.client.entity.EntityWalkDistanceAccess;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewContext;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewOptions;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.EntityFrameStateTracker;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.MolangParser;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.binding.ContextBinding;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.builtin.QueryBinding;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.context.AnimationContext;
import com.elfmcys.yesstevemodel.molang.runtime.ExpressionEvaluator;
import com.elfmcys.yesstevemodel.molang.runtime.binding.ValueConversions;
import net.minecraft.client.entity.ClientAvatarState;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.MoonPhase;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.MockedStatic;
import com.elfmcys.yesstevemodel.compat.cosmeticarmorreworked.CosmeticArmorHelper;
import com.elfmcys.yesstevemodel.compat.cosmeticarmorreworked.CosmeticArmorIntegration;
import com.elfmcys.yesstevemodel.compat.curios.CuriosCompat;
import com.elfmcys.yesstevemodel.compat.elytraslot.ElytraSlotIntegration;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PreviewMolangTest {
    private static MolangParser parser;

    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
        ContextBinding ctrl = new ContextBinding();
        ctrl.function("hold", HandRenderFunction.createAlways());
        ctrl.function("use", HandRenderFunction.createWhenUsing());
        ctrl.function("swing", HandRenderFunction.createWhenSwinging());
        ctrl.function("armor", Armor.create());
        try (MockedStatic<CuriosCompat> ignored = mockStatic(CuriosCompat.class)) {
            parser = new MolangParser(Map.of("ysm", YSMBinding.INSTANCE.initialize(),
                    "query", QueryBinding.INSTANCE, "ctrl", ctrl));
        }
    }

    @Test
    void poseQueriesUseThePreviewWhileRidingAndSwimmingKeepTheirLiveFlags() {
        LivingEntity entity = mock(LivingEntity.class);
        when(entity.getPose()).thenReturn(Pose.SLEEPING);
        when(entity.isSleeping()).thenReturn(true);
        when(entity.onGround()).thenReturn(true);
        when(entity.isPassenger()).thenReturn(true);
        when(entity.isSwimming()).thenReturn(true);
        when(entity.getUUID()).thenReturn(new UUID(0, 0));
        AnimationContext<LivingEntity> context = context(entity);
        assertPoseValues(context, 1, 0);

        PreviewContext.with(entity, new PreviewOptions(0, 0, 0, Pose.STANDING, false), () -> {
            assertPoseValues(context, 0, 0);
            assertValue(context, "ysm.is_passenger", 1);
            assertValue(context, "query.is_riding", 1);
            assertValue(context, "query.is_swimming", 1);
            PreviewContext.with(entity, new PreviewOptions(0, 0, 0, Pose.CROUCHING, false), () -> {
                assertPoseValues(context, 0, 1);
                return null;
            });
            assertPoseValues(context, 0, 0);
            return null;
        });
        PreviewContext.with(entity, PreviewOptions.livePose(), () -> {
            assertPoseValues(context, 1, 0);
            return null;
        });
        assertPoseValues(context, 1, 0);
    }

    @Test
    void orientationQueriesKeepBodyHeadAndEntityYawIndependent() {
        LivingEntity entity = mock(LivingEntity.class);
        when(entity.getViewXRot(anyFloat())).thenReturn(55f);
        when(entity.getViewYRot(anyFloat())).thenReturn(75f);
        when(entity.getXRot()).thenReturn(30f);
        when(entity.getYRot()).thenReturn(100f);
        when(entity.getDirection()).thenReturn(Direction.WEST);
        entity.xRotO = 10;
        entity.yRotO = 80;
        entity.yBodyRotO = 20;
        entity.yBodyRot = 40;
        AnimationContext<LivingEntity> context = context(entity);
        assertOrientation(context, 20, 30, 55, 75, Direction.WEST, 400);
        PreviewOptions options = new PreviewOptions(-40, -30, 8, Pose.STANDING, false,
                LightCoordsUtil.FULL_BRIGHT, 180);
        PreviewContext.with(entity, options, () -> {
            assertOrientation(context, 8, -40, 8, -30, Direction.NORTH, 0);
            return null;
        });
        PreviewContext.with(entity, PreviewOptions.livePose(), () -> {
            assertOrientation(context, 20, 30, 55, 75, Direction.WEST, 400);
            return null;
        });
    }

    @Test
    void localPlayerYawSpeedKeepsTheExistingFrameTrackerSemantics() {
        LocalPlayer entity = mock(LocalPlayer.class);
        try (MockedStatic<PlayerEntityFrameState> frames = mockStatic(PlayerEntityFrameState.class)) {
            frames.when(PlayerEntityFrameState::getHeadYawDelta).thenReturn(17f);
            PreviewContext.with(entity, new PreviewOptions(0, 0, 0, Pose.STANDING, false), () -> {
                assertValue(context(entity), "query.yaw_speed", 17);
                return null;
            });
        }
    }

    @Test
    void timeAndMoonQueriesUseTheNativeClockAndDimensionAttributes() {
        ClientLevel level = mock(ClientLevel.class);
        EnvironmentAttributeSystem attributes = mock(EnvironmentAttributeSystem.class);
        when(level.getOverworldClockTime()).thenReturn(36000L);
        when(level.environmentAttributes()).thenReturn(attributes);
        when(attributes.getDimensionValue(EnvironmentAttributes.MOON_PHASE)).thenReturn(MoonPhase.FIRST_QUARTER);
        AnimationContext<Object> context = new AnimationContext<>(null, null, event(), null) {
            @Override public ClientLevel level() { return level; }
        };
        assertValue(context, "query.time_stamp", 36000);
        assertValue(context, "query.time_of_day", 0.75f);
        assertValue(context, "query.moon_phase", 6);
    }

    @Test
    void horizontalWalkDistanceDoesNotBecomeTheClimbingStepDistance() {
        LivingEntity entity = mock(LivingEntity.class, withSettings().extraInterfaces(EntityWalkDistanceAccess.class));
        when(((EntityWalkDistanceAccess) entity).ysm$getWalkDistance()).thenReturn(7.5f);
        entity.moveDist = 12f;
        assertValue(context(entity), "query.modified_distance_moved", 7.5f);
        assertValue(context(entity), "query.walk_distance", 12f);
    }

    @Test
    void capeFlapUsesNativeInterpolatedAvatarWalkAndBob() {
        LocalPlayer entity = mock(LocalPlayer.class);
        ClientAvatarState state = new ClientAvatarState();
        state.addWalkDistance(1f);
        state.tick(Vec3.ZERO, Vec3.ZERO);
        state.addWalkDistance(1f);
        state.updateBob(0.1f);
        when(entity.avatarState()).thenReturn(state);
        when(entity.getPose()).thenReturn(Pose.STANDING);
        float flap = (6f + (float) Math.sin(9f) * 32f * 0.02f) / 108f;
        assertValue(context(entity), "query.cape_flap_amount", flap);
        PreviewContext.with(entity, new PreviewOptions(0, 0, 0, Pose.CROUCHING, false), () -> {
            assertValue(context(entity), "query.cape_flap_amount", flap + 25f / 108f);
            return null;
        });
    }

    @Test
    @SuppressWarnings("unchecked")
    void movementQueriesUseTheScopedViewYaw() {
        LivingEntity entity = mock(LivingEntity.class);
        AnimatableEntity<LivingEntity> geo = mock(AnimatableEntity.class);
        EntityFrameStateTracker<LivingEntity> tracker = mock(EntityFrameStateTracker.class);
        when(geo.getPositionTracker()).thenReturn(tracker);
        when(tracker.getPositionDelta()).thenReturn(new Vec3(0, 0, 1));
        AnimationContext<LivingEntity> context = new AnimationContext<>(entity, geo, event(), null);
        assertValue(context, "ysm.input_vertical", 1);
        assertValue(context, "ysm.input_horizontal", 0);
        PreviewContext.with(entity, new PreviewOptions(0, 90, 0, Pose.STANDING, false), () -> {
            assertValue(context, "ysm.input_vertical", 0);
            assertValue(context, "ysm.input_horizontal", -1);
            return null;
        });
        assertValue(context, "ysm.input_vertical", 1);
    }

    @ParameterizedTest
    @EnumSource(InteractionHand.class)
    void hiddenEquipmentChangesMolangAndAnimationConditionsWithoutClearingUseState(InteractionHand hand) {
        LivingEntity entity = mock(LivingEntity.class);
        ItemStack bow = new ItemStack(Items.BOW);
        when(entity.getItemBySlot(any())).thenReturn(ItemStack.EMPTY);
        when(entity.getItemBySlot(hand == InteractionHand.MAIN_HAND ? EquipmentSlot.MAINHAND : EquipmentSlot.OFFHAND)).thenReturn(bow);
        when(entity.getItemBySlot(EquipmentSlot.HEAD)).thenReturn(new ItemStack(Items.IRON_HELMET));
        when(entity.getItemInHand(hand)).thenReturn(bow);
        when(entity.isUsingItem()).thenReturn(true);
        when(entity.getUsedItemHand()).thenReturn(hand);
        when(entity.getUseItem()).thenReturn(bow);
        entity.swinging = true;
        entity.swingingArm = hand;
        AnimationContext<LivingEntity> context = context(entity);
        String slot = hand == InteractionHand.MAIN_HAND ? "mainhand" : "offhand";
        String holdName = "hold_" + slot + "$minecraft:bow";
        String useName = "use_" + slot + "$minecraft:bow";
        String swingName = (hand == InteractionHand.MAIN_HAND ? "swing" : "swing_offhand") + "$minecraft:bow";
        ConditionHold hold = new ConditionHold(hand);
        ConditionUse use = new ConditionUse(hand);
        ConditionSwing swing = new ConditionSwing(hand);
        hold.addTest(holdName);
        use.addTest(useName);
        swing.addTest(swingName);
        try (MockedStatic<CosmeticArmorHelper> armor = mockStatic(CosmeticArmorHelper.class)) {
            armor.when(() -> CosmeticArmorHelper.getArmorItem(any(), any()))
                    .thenAnswer(call -> CosmeticArmorIntegration.getArmorItem(call.getArgument(0), call.getArgument(1)));
            assertEquipmentValues(context, slot, 1);
            assertEquals(holdName, hold.doTest(entity, hand));
            assertEquals(useName, use.doTest(entity, hand));
            assertEquals(swingName, swing.doTest(entity, hand));
            PreviewContext.with(entity, new PreviewOptions(0, 0, 0, Pose.STANDING, true), () -> {
                assertEquipmentValues(context, slot, 0);
                assertValue(context, "ctrl.hold('" + slot + "', 'empty')", 1);
                assertValue(context, "ctrl.armor('head', 'empty')", 1);
                assertValue(context, "query.is_using_item", 1);
                assertEquals("hold_" + slot + ":empty", hold.doTest(entity, hand));
                assertEquals("", use.doTest(entity, hand));
                assertEquals("", swing.doTest(entity, hand));
                assertSame(bow, entity.getUseItem());
                assertSame(bow, entity.getItemInHand(hand));
                return null;
            });
            assertEquipmentValues(context, slot, 1);
        }
    }

    @Test
    void hidingVanillaEquipmentDoesNotHideAnAccessoryElytra() {
        LivingEntity entity = mock(LivingEntity.class);
        ItemStack accessory = new ItemStack(Items.ELYTRA);
        when(entity.getItemBySlot(EquipmentSlot.CHEST)).thenReturn(ItemStack.EMPTY);
        try (MockedStatic<ElytraSlotIntegration> elytra = mockStatic(ElytraSlotIntegration.class)) {
            elytra.when(() -> ElytraSlotIntegration.getElytraItem(entity)).thenReturn(accessory);
            PreviewContext.with(entity, new PreviewOptions(0, 0, 0, Pose.STANDING, true), () -> {
                assertSame(accessory, CosmeticArmorIntegration.getElytraItem(entity));
                return null;
            });
        }
    }

    private static AnimationContext<LivingEntity> context(LivingEntity entity) {
        return new AnimationContext<>(entity, null, event(), null);
    }

    private static AnimationEvent<?> event() {
        AnimationEvent<?> event = mock(AnimationEvent.class);
        when(event.getFrameTime()).thenReturn(0.5f);
        when(event.getPartialTick()).thenReturn(0.5f);
        return event;
    }

    private static void assertPoseValues(AnimationContext<?> context, float sleeping, float sneaking) {
        assertValue(context, "ysm.is_sleep", sleeping);
        assertValue(context, "query.is_sleeping", sleeping);
        assertValue(context, "ysm.is_close_eyes", sleeping);
        assertValue(context, "ysm.is_sneak", sneaking);
        assertValue(context, "query.is_sneaking", sneaking);
    }

    private static void assertOrientation(AnimationContext<?> context, float pitch, float bodyYaw,
                                          float viewPitch, float headYaw, Direction direction, float yawSpeed) {
        assertValue(context, "query.body_x_rotation", pitch);
        assertValue(context, "query.body_y_rotation", bodyYaw);
        assertValue(context, "query.eye_target_x_rotation", viewPitch);
        assertValue(context, "query.eye_target_y_rotation", headYaw);
        assertValue(context, "query.cardinal_facing_2d", direction.get3DDataValue());
        assertValue(context, "query.yaw_speed", yawSpeed);
    }

    private static void assertEquipmentValues(AnimationContext<?> context, String slot, float equipped) {
        for (String action : new String[]{"hold", "use", "swing"}) {
            assertValue(context, "ctrl." + action + "('" + slot + "', '$minecraft:bow')", equipped);
        }
        assertValue(context, "ctrl.armor('head', '$minecraft:iron_helmet')", equipped);
        assertValue(context, "ysm.has_helmet", equipped);
        assertValue(context, "ysm.has_" + slot, equipped);
        assertValue(context, "query.equipment_count", equipped);
    }

    private static void assertValue(AnimationContext<?> context, String expression, float expected) {
        Object actual = assertDoesNotThrow(() -> parser.parseExpressionUnsafe(expression, false)
                .evalUnsafe(ExpressionEvaluator.evaluator(context)), expression);
        assertEquals(expected, ValueConversions.asFloat(actual), 0.0001f, expression);
    }
}
