package com.elfmcys.yesstevemodel.compat.gun.tacz.neoforge;

import com.elfmcys.yesstevemodel.client.animation.IAnimationPredicate;
import com.elfmcys.yesstevemodel.client.animation.condition.ConditionManager;
import com.elfmcys.yesstevemodel.client.animation.predicate.MainHandHoldPredicate;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.Animation;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.ILoopType;
import com.elfmcys.yesstevemodel.geckolib3.core.controller.BoneTransformProvider;
import com.elfmcys.yesstevemodel.geckolib3.core.controller.PredicateBasedController;
import com.elfmcys.yesstevemodel.geckolib3.core.event.ParticleEventKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.BoneAnimation;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.LinearKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.Vector3v;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.event.EventKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.context.AnimationContext;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.util.StringPool;
import com.elfmcys.yesstevemodel.geckolib3.core.processor.IBone;
import com.elfmcys.yesstevemodel.geckolib3.core.snapshot.BoneTopLevelSnapshot;
import com.elfmcys.yesstevemodel.geckolib3.model.provider.data.EntityModelData;
import com.elfmcys.yesstevemodel.molang.runtime.ExpressionEvaluator;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.nbt.GunItemDataAccessor;
import com.tacz.guns.resource.index.CommonGunIndex;
import it.unimi.dsi.fastutil.objects.Object2ReferenceMaps;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import com.elfmcys.yesstevemodel.compat.gun.common.ItemUseAnimationPredicate;
import com.elfmcys.yesstevemodel.compat.gun.swarfare.SWarfareCompat;
import com.elfmcys.yesstevemodel.compat.gun.tacz.ConditionTAC;
import com.elfmcys.yesstevemodel.compat.gun.tacz.TacCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Uses the real gun predicates, TaCZ bridge, clip sampler and bone queues. */
class WeaponSwitchAnimationTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void switchingToAnIdleSmgImmediatelyReleasesTheHeavyWeaponBones() {
        try (Bridge bridge = new Bridge()) {
            Fixture fixture = new Fixture(new ItemUseAnimationPredicate());
            fixture.clip("tac:hold:fire$custom:heavy", "HeavyWeapon");
            fixture.fire(0);
            fixture.cooldown = 0;
            fixture.frame(5);
            assertEquals(1, fixture.providers().size(), "The same gun may finish its long shot clip");

            fixture.held = fixture.gun("custom:smg");
            fixture.frame(6);
            assertTrue(fixture.providers().isEmpty(), "No heavy-weapon pose may survive the switch");
            fixture.frame(10);
            assertTrue(fixture.providers().isEmpty());
        }
    }

    @Test
    void switchingAndFiringInOneFramePlaysOnlyTheNewCustomClip() {
        try (Bridge bridge = new Bridge()) {
            Fixture fixture = new Fixture(new ItemUseAnimationPredicate());
            fixture.clip("tac:hold:fire$custom:heavy", "HeavyWeapon");
            fixture.clip("tac:hold:fire$custom:smg", "Arm");
            fixture.fire(0);
            fixture.held = fixture.gun("custom:smg");
            fixture.fire(5);
            assertEquals("Coded -> tac:hold:fire$custom:smg", fixture.controller.getCurrentAnimation());
            assertEquals(List.of(StringPool.computeIfAbsent("Arm")), fixture.providers().stream().map(p -> p.getBoneTarget().boneId).toList());
        }
    }

    @Test
    void gunsSharingTheRifleClipStartItFromTheBeginningAfterSwitching() {
        try (Bridge bridge = new Bridge()) {
            Fixture fixture = new Fixture(new ItemUseAnimationPredicate());
            fixture.clip("tac:hold:fire:rifle", "Arm");
            fixture.fire(0);
            fixture.frame(10);
            assertEquals(10, fixture.position(), 0.001);
            fixture.held = fixture.gun("custom:smg");
            fixture.fire(11);
            assertEquals(0, fixture.position(), 0.001);
        }
    }

    @Test
    void ammoUpdatesAndReplacementStacksForTheSameGunDoNotRestartTheShot() {
        try (Bridge bridge = new Bridge()) {
            Fixture fixture = new Fixture(new ItemUseAnimationPredicate());
            fixture.clip("tac:hold:fire$custom:heavy", "Arm");
            fixture.fire(0);
            fixture.cooldown = 0;
            CompoundTag data = fixture.held.get(DataComponents.CUSTOM_DATA).copyTag();
            data.putInt("GunCurrentAmmoCount", 7);
            fixture.held.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
            fixture.frame(5);
            assertEquals(5, fixture.position(), 0.001);
            fixture.held = fixture.gun("custom:heavy");
            fixture.frame(10);
            assertEquals(10, fixture.position(), 0.001);
        }
    }

    @Test
    void changingTheGunIdOnTheSameStackAlsoCancelsTheOldClip() {
        try (Bridge bridge = new Bridge()) {
            Fixture fixture = new Fixture(new ItemUseAnimationPredicate());
            fixture.clip("tac:hold:fire$custom:heavy", "HeavyWeapon");
            fixture.fire(0);
            fixture.cooldown = 0;
            CompoundTag data = fixture.held.get(DataComponents.CUSTOM_DATA).copyTag();
            data.putString("GunId", "custom:smg");
            fixture.held.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
            fixture.frame(1);
            assertTrue(fixture.providers().isEmpty());
        }
    }

    @Test
    void unequippingWhileSwingingClearsTheShotWithoutAnEndingTail() {
        try (Bridge bridge = new Bridge()) {
            Fixture fixture = new Fixture(new ItemUseAnimationPredicate());
            fixture.clip("tac:hold:fire$custom:heavy", "HeavyWeapon");
            fixture.fire(0);
            fixture.held = ItemStack.EMPTY;
            fixture.entity.swinging = true;
            fixture.frame(1);
            assertTrue(fixture.providers().isEmpty());
        }
    }

    @Test
    void aMissingNewGunClipCannotLeaveTheOldWeaponInAnEndingTransition() {
        try (Bridge bridge = new Bridge()) {
            Fixture fixture = new Fixture(new ItemUseAnimationPredicate());
            fixture.clip("tac:hold:fire$custom:heavy", "HeavyWeapon");
            fixture.fire(0);
            fixture.held = fixture.gun("custom:smg");
            fixture.fire(1);
            assertTrue(fixture.providers().isEmpty());
        }
    }

    @Test
    void theHoldLayerAlsoRestartsASharedClipWhenTheGunIdChanges() {
        try (Bridge bridge = new Bridge()) {
            Fixture fixture = new Fixture(new MainHandHoldPredicate());
            fixture.clip("tac:hold:rifle", "Arm");
            fixture.frame(0);
            fixture.frame(10);
            assertEquals(10, fixture.position(), 0.001);
            fixture.held = fixture.gun("custom:smg");
            fixture.frame(11);
            assertEquals(0, fixture.position(), 0.001);
        }
    }

    private static class Bridge implements AutoCloseable {
        final MockedStatic<TacCompat> tac = mockStatic(TacCompat.class);
        final MockedStatic<SWarfareCompat> warfare = mockStatic(SWarfareCompat.class);
        final MockedStatic<TimelessAPI> api = mockStatic(TimelessAPI.class);

        Bridge() {
            tac.when(() -> TacCompat.getGunTexture(any())).thenAnswer(call -> TacClientBridge.getGunId(call.getArgument(0)));
            tac.when(() -> TacCompat.handleGunActionAnimState(any(), any()))
                    .thenAnswer(call -> TacClientBridge.handleGunActionAnimState(call.getArgument(0), call.getArgument(1)));
            tac.when(() -> TacCompat.handleGunHoldAnimState(any(), any()))
                    .thenAnswer(call -> TacClientBridge.handleGunHoldAnimState(call.getArgument(0), call.getArgument(1)));
            CommonGunIndex index = mock(CommonGunIndex.class);
            when(index.getType()).thenReturn("rifle");
            api.when(() -> TimelessAPI.getCommonGunIndex(any())).thenReturn(Optional.of(index));
        }

        public void close() {
            api.close();
            warfare.close();
            tac.close();
        }
    }

    @SuppressWarnings("unchecked")
    private static class Fixture {
        final Item item = mock(Item.class, withSettings().extraInterfaces(GunItemDataAccessor.class));
        final LivingEntity entity = mock(LivingEntity.class, withSettings().extraInterfaces(IGunOperator.class));
        final LivingAnimatable<?> animatable = mock(LivingAnimatable.class);
        final ConditionTAC condition = new ConditionTAC();
        final PredicateBasedController<LivingAnimatable<?>> controller;
        final AnimationEvent<LivingAnimatable<?>> event;
        final ExpressionEvaluator<AnimationContext<?>> evaluator;
        ItemStack held;
        long cooldown;

        Fixture(IAnimationPredicate<LivingAnimatable<?>> predicate) {
            when(((GunItemDataAccessor) item).getGunId(any())).thenCallRealMethod();
            held = gun("custom:heavy");
            when(entity.getMainHandItem()).thenAnswer(call -> held);
            when(entity.getItemInHand(InteractionHand.MAIN_HAND)).thenAnswer(call -> held);
            when(entity.getPose()).thenReturn(Pose.STANDING);
            when(((IGunOperator) entity).getSynShootCoolDown()).thenAnswer(call -> cooldown);
            doReturn(entity).when(animatable).getEntity();
            ConditionManager config = mock(ConditionManager.class);
            when(config.getTAC()).thenReturn(condition);
            when(animatable.getModelConfig()).thenReturn(config);
            when(animatable.getModelAssembly()).thenReturn(mock(ModelAssembly.class, RETURNS_DEEP_STUBS));
            controller = new PredicateBasedController<>(animatable, "fire", 0, predicate);
            controller.init(List.of(snapshot("HeavyWeapon"), snapshot("Arm")), Object2ReferenceMaps.emptyMap());
            EntityModelData modelData = new EntityModelData();
            event = new AnimationEvent<>(animatable, 0, 0, 0, 0, 0, false, false, modelData);
            evaluator = ExpressionEvaluator.evaluator(new AnimationContext<>(entity, animatable, event, modelData));
        }

        ItemStack gun(String id) {
            ItemStack stack = spy(new ItemStack(Items.STICK));
            doReturn(item).when(stack).getItem();
            CompoundTag data = new CompoundTag();
            data.putString("GunId", id);
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
            return stack;
        }

        void clip(String name, String bone) {
            Vector3v start = new Vector3v(0, 0, 0);
            Vector3v end = new Vector3v(100, 0, 0);
            BoneAnimation track = new BoneAnimation(bone, List.of(),
                    List.of(new LinearKeyFrame(0, 100, start, end, end)), List.of());
            Animation animation = new Animation(name, 100, ILoopType.EDefaultLoopTypes.PLAY_ONCE,
                    null, null, null, null, new BoneAnimation[]{track},
                    new EventKeyFrame[0], new ParticleEventKeyFrame[0], new EventKeyFrame[0]);
            when(animatable.getAnimation(name)).thenReturn(animation);
            condition.addTest(name);
        }

        void fire(float tick) { cooldown = 150; frame(tick); }
        void frame(float tick) { event.currentTick = tick; controller.process(event, evaluator, true); }
        List<BoneTransformProvider> providers() {
            List<BoneTransformProvider> providers = new ArrayList<>();
            controller.forEachTransform(providers::add);
            return providers;
        }
        float position() { return providers().getFirst().getPosition(evaluator).x; }

        static BoneTopLevelSnapshot snapshot(String name) {
            IBone bone = mock(IBone.class);
            when(bone.getBoneId()).thenReturn(StringPool.computeIfAbsent(name));
            when(bone.getInitialRotation()).thenReturn(new Vector3f());
            when(bone.getScaleX()).thenReturn(1f);
            when(bone.getScaleY()).thenReturn(1f);
            when(bone.getScaleZ()).thenReturn(1f);
            return new BoneTopLevelSnapshot(bone);
        }
    }
}
