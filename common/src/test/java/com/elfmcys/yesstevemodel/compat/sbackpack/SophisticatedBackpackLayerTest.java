package com.elfmcys.yesstevemodel.compat.sbackpack;

import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.client.renderer.state.LayerSnapshot;
import com.elfmcys.yesstevemodel.client.renderer.state.YsmLivingRenderState;
import com.elfmcys.yesstevemodel.geckolib3.core.processor.IBone;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SophisticatedBackpackLayerTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @ParameterizedTest
    @CsvSource({
            "player,false,1,-.25,-.3,1", "player,true,1,-.25,-.3,1",
            "zombie,false,1,-.25,-.3,1", "zombie,true,1,.15,-.155,.5",
            "wither,false,1.2,0,-.3,1", "wither,true,1.2,.15,-.155,.5"
    })
    void wornTransformMatchesTheNativeLayerWithoutTheUnusedArmorOffset(String type, boolean baby,
                        float initialScale, float y, float z, float babyScale) {
        LivingEntity entity = mock(LivingEntity.class);
        doReturn(switch (type) {
            case "player" -> EntityTypes.PLAYER;
            case "wither" -> EntityTypes.WITHER_SKELETON;
            default -> EntityTypes.ZOMBIE;
        }).when(entity).getType();
        when(entity.isBaby()).thenReturn(baby);
        PoseStack expected = new PoseStack();
        expected.scale(initialScale, initialScale, initialScale);
        expected.mulPose(Axis.YP.rotationDegrees(180));
        expected.mulPose(Axis.ZP.rotationDegrees(180));
        expected.translate(0, y, z);
        expected.scale(babyScale, babyScale, babyScale);
        PoseStack actual = new PoseStack();

        SophisticatedBackpackLayer.applyWornTransform(actual, entity);

        assertTrue(expected.last().pose().equals(actual.last().pose(), .00001f));
    }

    @Test
    void nativeContextKeepsLayerPlacementAndAllocatesOneStatePerExtraction() {
        Fixture f = new Fixture();
        // The custom WORN enum exists only with the optional mod; inject a distinct context here.
        ItemDisplayContext nativeContext = ItemDisplayContext.HEAD;
        SophisticatedBackpackLayer layer = new SophisticatedBackpackLayer(f.items, nativeContext);
        PoseStack expected = new PoseStack();
        expected.mulPose(Axis.XP.rotationDegrees(180));
        expected.mulPose(Axis.YP.rotationDegrees(180));
        expected.translate(0, -.1, 0);
        expected.mulPose(Axis.YP.rotationDegrees(180));
        expected.mulPose(Axis.ZP.rotationDegrees(180));
        expected.translate(0, -.25, -.3);
        doAnswer(invocation -> {
            assertTrue(expected.last().pose().equals(f.pose.last().pose(), .00001f));
            return null;
        }).when(f.items).updateForTopItem(any(), same(f.stack), eq(nativeContext), isNull(), isNull(), eq(0));

        try (var integration = mockStatic(SBackpackIntegration.class)) {
            integration.when(() -> SBackpackIntegration.getBackpackItem(f.owner)).thenReturn(f.stack);
            layer.extract(f.animatable, new YsmLivingRenderState(null), f.pose, 0, f.output);
            layer.extract(f.animatable, new YsmLivingRenderState(null), f.pose, 0, f.output);
        }

        var states = ArgumentCaptor.forClass(ItemStackRenderState.class);
        verify(f.items, times(2)).updateForTopItem(states.capture(), same(f.stack), eq(nativeContext), isNull(), isNull(), eq(0));
        verifyNoMoreInteractions(f.items);
        assertNotSame(states.getAllValues().get(0), states.getAllValues().get(1));
        assertEquals(2, f.output.size());
        assertEquals(new Matrix4f(), f.pose.last().pose());
        assertTrue(f.pose.isEmpty());
    }

    @Test
    void missingNativeContextUsesOnlyTheExplicitItemFallback() {
        Fixture f = new Fixture();
        try (var integration = mockStatic(SBackpackIntegration.class)) {
            integration.when(() -> SBackpackIntegration.getBackpackItem(f.owner)).thenReturn(f.stack);
            new SophisticatedBackpackLayer(f.items, null)
                    .extract(f.animatable, new YsmLivingRenderState(null), f.pose, 0, f.output);
        }
        verify(f.items).updateForLiving(any(), same(f.stack), eq(ItemDisplayContext.FIXED), same(f.owner));
        verifyNoMoreInteractions(f.items);
        assertEquals(1, f.output.size());
        assertTrue(f.pose.isEmpty());
    }

    @Test
    void nativeResolverFailureRestoresTheCallerPose() {
        Fixture f = new Fixture();
        doThrow(new IllegalStateException("backpack model")).when(f.items)
                .updateForTopItem(any(), same(f.stack), any(), isNull(), isNull(), eq(0));
        try (var integration = mockStatic(SBackpackIntegration.class)) {
            integration.when(() -> SBackpackIntegration.getBackpackItem(f.owner)).thenReturn(f.stack);
            assertThrows(IllegalStateException.class, () -> new SophisticatedBackpackLayer(f.items, ItemDisplayContext.HEAD)
                    .extract(f.animatable, new YsmLivingRenderState(null), f.pose, 0, f.output));
        }
        assertEquals(new Matrix4f(), f.pose.last().pose());
        assertTrue(f.pose.isEmpty());
        assertTrue(f.output.isEmpty());
    }

    private static final class Fixture {
        final Player owner = mock(Player.class);
        final CustomPlayerEntity animatable = mock(CustomPlayerEntity.class);
        final ItemModelResolver items = mock(ItemModelResolver.class);
        final ItemStack stack = mock(ItemStack.class);
        final PoseStack pose = new PoseStack();
        final List<LayerSnapshot> output = new ArrayList<>();

        Fixture() {
            IBone bone = mock(IBone.class);
            when(bone.getScaleX()).thenReturn(1f);
            when(bone.getScaleY()).thenReturn(1f);
            when(bone.getScaleZ()).thenReturn(1f);
            AnimatedGeoModel model = mock(AnimatedGeoModel.class);
            when(model.backpackBones()).thenReturn(List.of(bone));
            when(animatable.getCurrentModel()).thenReturn(model);
            when(animatable.getEntity()).thenReturn(owner);
            doReturn(EntityTypes.PLAYER).when(owner).getType();
        }
    }
}
