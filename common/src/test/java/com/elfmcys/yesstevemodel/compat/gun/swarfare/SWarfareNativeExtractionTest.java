package com.elfmcys.yesstevemodel.compat.gun.swarfare;

import com.elfmcys.yesstevemodel.client.renderer.layer.CustomPlayerItemInHandLayer;
import com.elfmcys.yesstevemodel.client.renderer.state.LayerSnapshot;
import com.elfmcys.yesstevemodel.geckolib3.core.processor.IBone;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import com.elfmcys.yesstevemodel.compat.motion.OptionalMotionApi;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SWarfareNativeExtractionTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void specialGunKeepsItsLegacyLocatorTransformAndExclusiveNativeState(boolean pistol) {
        try (var optional = mockStatic(OptionalMotionApi.class)) {
            Fixture f = new Fixture(pistol);
            optional.when(() -> OptionalMotionApi.loaded("superbwarfare", "com.atsuishio.superbwarfare.item.gun.GunItem")).thenReturn(true);
            optional.when(() -> OptionalMotionApi.instance("com.atsuishio.superbwarfare.item.gun.GunItem", f.stack.getItem())).thenReturn(true);
            PoseStack expected = new PoseStack();
            expected.translate(2, 3, 4);
            if (pistol) expected.translate(0, -.125, 0);
            expected.scale(.65f, .65f, .65f);
            expected.mulPose(Axis.YP.rotationDegrees(pistol ? 90 : -180));
            if (pistol) expected.mulPose(Axis.ZP.rotationDegrees(-90));
            doAnswer(invocation -> {
                assertTrue(expected.last().pose().equals(f.pose.last().pose(), .00001f));
                return null;
            }).when(f.items).updateForTopItem(any(), same(f.stack), eq(ItemDisplayContext.FIXED), isNull(), isNull(), eq(42));

            assertTrue(SWarfareClientBridge.extractGun(f.stack, f.model, f.owner, f.pose, f.items, f.output));
            assertTrue(SWarfareClientBridge.extractGun(f.stack, f.model, f.owner, f.pose, f.items, f.output));

            var states = ArgumentCaptor.forClass(ItemStackRenderState.class);
            verify(f.items, times(2)).updateForTopItem(states.capture(), same(f.stack), eq(ItemDisplayContext.FIXED), isNull(), isNull(), eq(42));
            assertNotSame(states.getAllValues().get(0), states.getAllValues().get(1));
            assertEquals(2, f.output.size());
            assertEquals(new Matrix4f().translation(2, 3, 4), f.pose.last().pose());
            assertTrue(f.pose.isEmpty());
        }
    }

    @Test
    void hiddenSpecialLocatorSuppressesVanillaDuplicationButMissingLocatorFallsBack() {
        try (var optional = mockStatic(OptionalMotionApi.class)) {
            Fixture f = new Fixture(false);
            optional.when(() -> OptionalMotionApi.loaded("superbwarfare", "com.atsuishio.superbwarfare.item.gun.GunItem")).thenReturn(true);
            optional.when(() -> OptionalMotionApi.instance("com.atsuishio.superbwarfare.item.gun.GunItem", f.stack.getItem())).thenReturn(true);
            when(f.bone.isHidden()).thenReturn(true);
            doReturn(List.of(visibleBone())).when(f.model).rightHandBones();
            CustomPlayerItemInHandLayer layer = new CustomPlayerItemInHandLayer(f.items);

            layer.extractHand(f.model, f.owner, f.stack, false, f.pose, f.output);
            verifyNoInteractions(f.items);
            assertTrue(f.output.isEmpty());

            when(f.model.tacRifleBones()).thenReturn(List.of());
            layer.extractHand(f.model, f.owner, f.stack, false, f.pose, f.output);
            verify(f.items).updateForLiving(any(), same(f.stack), eq(ItemDisplayContext.THIRD_PERSON_RIGHT_HAND), same(f.owner));
            assertEquals(1, f.output.size());
            assertTrue(f.pose.isEmpty());
        }
    }

    @Test
    void offhandGunUsesOnlyItsOrdinaryLeftHandLocator() {
        Fixture f = new Fixture(false);
        doReturn(List.of(visibleBone())).when(f.model).leftHandBones();
        try (var gun = mockStatic(SWarfareClientBridge.class)) {
            new CustomPlayerItemInHandLayer(f.items).extractHand(f.model, f.owner, f.stack, true, f.pose, f.output);
            gun.verifyNoInteractions();
        }
        verify(f.items).updateForLiving(any(), same(f.stack), eq(ItemDisplayContext.THIRD_PERSON_LEFT_HAND), same(f.owner));
        assertEquals(1, f.output.size());
        assertTrue(f.pose.isEmpty());
    }

    @Test
    void resolverFailureRestoresSpecialGunPose() {
        try (var optional = mockStatic(OptionalMotionApi.class)) {
            Fixture f = new Fixture(true);
            optional.when(() -> OptionalMotionApi.loaded("superbwarfare", "com.atsuishio.superbwarfare.item.gun.GunItem")).thenReturn(true);
            optional.when(() -> OptionalMotionApi.instance("com.atsuishio.superbwarfare.item.gun.GunItem", f.stack.getItem())).thenReturn(true);
            doThrow(new IllegalStateException("item model")).when(f.items)
                    .updateForTopItem(any(), same(f.stack), any(), isNull(), isNull(), anyInt());
            assertThrows(IllegalStateException.class,
                    () -> SWarfareClientBridge.extractGun(f.stack, f.model, f.owner, f.pose, f.items, f.output));
            assertEquals(new Matrix4f().translation(2, 3, 4), f.pose.last().pose());
            assertTrue(f.pose.isEmpty());
            assertTrue(f.output.isEmpty());
        }
    }

    private static IBone visibleBone() {
        IBone bone = mock(IBone.class);
        when(bone.getScaleX()).thenReturn(1f);
        when(bone.getScaleY()).thenReturn(1f);
        when(bone.getScaleZ()).thenReturn(1f);
        return bone;
    }

    private static final class Fixture {
        final AnimatedGeoModel model = mock(AnimatedGeoModel.class);
        final LivingEntity owner = mock(LivingEntity.class);
        final ItemModelResolver items = mock(ItemModelResolver.class);
        final ItemStack stack = mock(ItemStack.class);
        final IBone bone = visibleBone();
        final PoseStack pose = new PoseStack();
        final List<LayerSnapshot> output = new ArrayList<>();

        Fixture(boolean pistol) {
            when(stack.getItem()).thenReturn(mock(Item.class));
            when(stack.is(org.mockito.ArgumentMatchers.<TagKey<Item>>any())).thenReturn(pistol);
            when(owner.getId()).thenReturn(42);
            when(model.tacPistolBones()).thenReturn(List.of(bone));
            when(model.tacRifleBones()).thenReturn(List.of(bone));
            pose.translate(2, 3, 4);
        }
    }
}
