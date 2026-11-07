package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.client.renderer.layer.CustomPlayerItemInHandLayer;
import com.elfmcys.yesstevemodel.client.renderer.state.LayerSnapshot;
import com.elfmcys.yesstevemodel.client.renderer.state.YsmLivingRenderState;
import com.elfmcys.yesstevemodel.geckolib3.core.processor.IBone;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.architectury.platform.Platform;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class HeldItemLocatorTest {
    private MockedStatic<Platform> platform;

    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @BeforeEach
    void noOptionalMods() {
        // Common unit tests do not run Architectury's loader-specific transformer.
        platform = mockStatic(Platform.class);
    }

    @AfterEach
    void restorePlatform() {
        platform.close();
    }

    @ParameterizedTest
    @EnumSource(HumanoidArm.class)
    void additionalLocatorsRenderWithoutAPrimaryLocatorAndKeepTheirDisplayContext(HumanoidArm arm) {
        boolean left = arm == HumanoidArm.LEFT;
        Player owner = mock(Player.class);
        ItemStack stack = new ItemStack(Items.STICK);
        when(owner.getMainHandItem()).thenReturn(left ? ItemStack.EMPTY : stack);
        when(owner.getOffhandItem()).thenReturn(left ? stack : ItemStack.EMPTY);
        AnimatedGeoModel model = mock(AnimatedGeoModel.class);
        // The legacy accessor names are reversed: rightHandChain exposes the left-hand groups.
        var leftGroups = List.of(List.of(bone(1, false)), List.of(bone(1, true)));
        var rightGroups = List.of(List.of(bone(-1, false)), List.of(bone(0, false)));
        when(model.rightHandChain()).thenReturn(leftGroups);
        when(model.leftHandChains()).thenReturn(rightGroups);
        CustomPlayerEntity state = mock(CustomPlayerEntity.class);
        when(state.getEntity()).thenReturn(owner);
        when(state.getCurrentModel()).thenReturn(model);
        ItemModelResolver renderer = mock(ItemModelResolver.class);
        PoseStack poses = new PoseStack();
        List<LayerSnapshot> layers = new ArrayList<>();
        new CustomPlayerItemInHandLayer(renderer).extract(state, new YsmLivingRenderState(null), poses, 0.5f, layers);

        verify(renderer).updateForLiving(any(ItemStackRenderState.class), same(stack),
                eq(left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND), same(owner));
        verifyNoMoreInteractions(renderer);
        assertEquals(1, layers.size());
        assertTrue(poses.isEmpty(), "Extraction must restore the caller's matrix stack");
    }

    @Test
    void everyLocatorAndExtractionOwnsAnExclusiveItemState() {
        Player owner = mock(Player.class);
        AnimatedGeoModel model = mock(AnimatedGeoModel.class);
        doReturn(List.of(bone(1, false))).when(model).rightHandBones();
        doReturn(List.of(List.of(bone(1, false)))).when(model).leftHandChains();
        ItemStack stack = new ItemStack(Items.STICK);
        ItemModelResolver resolver = mock(ItemModelResolver.class);
        CustomPlayerItemInHandLayer layer = new CustomPlayerItemInHandLayer(resolver);
        List<LayerSnapshot> layers = new ArrayList<>();
        PoseStack pose = new PoseStack();

        layer.extractHand(model, owner, stack, false, pose, layers);
        layer.extractHand(model, owner, stack, false, pose, layers);

        ArgumentCaptor<ItemStackRenderState> states = ArgumentCaptor.forClass(ItemStackRenderState.class);
        verify(resolver, times(4)).updateForLiving(states.capture(), same(stack),
                eq(ItemDisplayContext.THIRD_PERSON_RIGHT_HAND), same(owner));
        assertEquals(4, layers.size());
        for (int i = 0; i < states.getAllValues().size(); i++) {
            for (int j = i + 1; j < states.getAllValues().size(); j++) {
                assertNotSame(states.getAllValues().get(i), states.getAllValues().get(j));
            }
        }
        assertTrue(pose.isEmpty());
    }

    private static IBone bone(float scale, boolean hidden) {
        IBone bone = mock(IBone.class);
        when(bone.getScaleX()).thenReturn(scale);
        when(bone.getScaleY()).thenReturn(scale);
        when(bone.getScaleZ()).thenReturn(scale);
        when(bone.isHidden()).thenReturn(hidden);
        return bone;
    }
}
