package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.client.renderer.state.PreviewContext;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewOptions;
import net.minecraft.core.Direction;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PreviewContextTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void ordinaryAndLivePoseReadsKeepTheLiveEntityValues() {
        LivingEntity entity = livingEntity();
        assertLiveValues(entity);
        PreviewContext.with(entity, PreviewOptions.livePose(), () -> {
            assertLiveValues(entity);
            return null;
        });
        assertLiveValues(entity);
    }

    @Test
    void previewOverridesPoseEquipmentAndIndependentOrientationsWithoutMutatingTheEntity() {
        LivingEntity entity = livingEntity();
        PreviewOptions options = new PreviewOptions(-40, -30, 8, Pose.STANDING, true,
                LightCoordsUtil.FULL_BRIGHT, 180);
        PreviewContext.with(entity, options, () -> {
            assertEquals(Pose.STANDING, PreviewContext.pose(entity));
            assertFalse(PreviewContext.isSleeping(entity));
            assertEquals(-40, PreviewContext.bodyYaw(entity, 0.5f));
            assertEquals(-30, PreviewContext.headYaw(entity, 0.5f));
            assertEquals(8, PreviewContext.pitch(entity, 0.5f));
            assertEquals(8, PreviewContext.viewPitch(entity, 0.5f));
            assertEquals(Direction.NORTH, PreviewContext.direction(entity));
            assertEquals(0, PreviewContext.yawDelta(entity));
            assertTrue(PreviewContext.hidesEquipment(entity));
            assertSame(ItemStack.EMPTY, PreviewContext.itemBySlot(entity, EquipmentSlot.CHEST));
            assertSame(ItemStack.EMPTY, PreviewContext.itemInHand(entity, InteractionHand.MAIN_HAND));

            assertEquals(Pose.SLEEPING, entity.getPose());
            assertTrue(entity.isSleeping());
            assertEquals(20, entity.yBodyRotO);
            assertEquals(40, entity.yBodyRot);
            assertEquals(10, entity.xRotO);
            assertEquals(80, entity.yRotO);
            assertFalse(entity.getItemBySlot(EquipmentSlot.CHEST).isEmpty());
            assertFalse(entity.getItemInHand(InteractionHand.MAIN_HAND).isEmpty());
            return null;
        });
        verify(entity, never()).setPose(any());
        verify(entity, never()).setXRot(anyFloat());
        verify(entity, never()).setYRot(anyFloat());
        assertLiveValues(entity);
    }

    @Test
    void nestedScopesOnlyAffectTheirExactEntityAndRestoreOnExceptions() {
        LivingEntity first = livingEntity();
        LivingEntity second = livingEntity();
        PreviewOptions standing = new PreviewOptions(0, 0, 0, Pose.STANDING, true);
        PreviewOptions crouching = new PreviewOptions(0, 0, 0, Pose.CROUCHING, false);
        PreviewContext.with(first, standing, () -> {
            assertEquals(Pose.STANDING, PreviewContext.pose(first));
            assertLiveValues(second);
            PreviewContext.with(second, crouching, () -> {
                assertEquals(Pose.STANDING, PreviewContext.pose(first));
                assertTrue(PreviewContext.hidesEquipment(first));
                assertEquals(Pose.CROUCHING, PreviewContext.pose(second));
                assertFalse(PreviewContext.hidesEquipment(second));
                return null;
            });
            assertLiveValues(second);
            for (PreviewOptions mask : new PreviewOptions[]{null, PreviewOptions.livePose()}) {
                assertThrows(IllegalStateException.class, () -> PreviewContext.with(first, mask, () -> {
                    assertLiveValues(first);
                    throw new IllegalStateException("extraction failed");
                }));
                assertEquals(Pose.STANDING, PreviewContext.pose(first));
                assertTrue(PreviewContext.hidesEquipment(first));
            }
            return null;
        });
        assertLiveValues(first);
        assertLiveValues(second);
    }

    @Test
    void equipmentCanBeHiddenWithoutChangingLivePoseOrOrientation() {
        LivingEntity entity = livingEntity();
        PreviewOptions options = new PreviewOptions(0, 0, 0, null, true, LightCoordsUtil.FULL_BRIGHT);
        PreviewContext.with(entity, options, () -> {
            assertEquals(Pose.SLEEPING, PreviewContext.pose(entity));
            assertTrue(PreviewContext.isSleeping(entity));
            assertEquals(30, PreviewContext.bodyYaw(entity, 0.5f));
            assertEquals(75, PreviewContext.headYaw(entity, 0.5f));
            assertEquals(20, PreviewContext.yawDelta(entity));
            assertSame(ItemStack.EMPTY, PreviewContext.itemBySlot(entity, EquipmentSlot.CHEST));
            return null;
        });
    }

    private static LivingEntity livingEntity() {
        LivingEntity entity = mock(LivingEntity.class);
        when(entity.getPose()).thenReturn(Pose.SLEEPING);
        when(entity.isSleeping()).thenReturn(true);
        when(entity.getItemBySlot(any())).thenReturn(new ItemStack(Items.IRON_CHESTPLATE));
        when(entity.getItemInHand(any())).thenReturn(new ItemStack(Items.BOW));
        when(entity.getViewYRot(anyFloat())).thenReturn(75f);
        when(entity.getViewXRot(anyFloat())).thenReturn(55f);
        when(entity.getXRot()).thenReturn(30f);
        when(entity.getYRot()).thenReturn(100f);
        when(entity.getDirection()).thenReturn(Direction.WEST);
        entity.yBodyRotO = 20;
        entity.yBodyRot = 40;
        entity.xRotO = 10;
        entity.yRotO = 80;
        return entity;
    }

    private static void assertLiveValues(LivingEntity entity) {
        assertEquals(Pose.SLEEPING, PreviewContext.pose(entity));
        assertTrue(PreviewContext.isSleeping(entity));
        assertFalse(PreviewContext.hidesEquipment(entity));
        assertSame(entity.getItemBySlot(EquipmentSlot.CHEST), PreviewContext.itemBySlot(entity, EquipmentSlot.CHEST));
        assertSame(entity.getItemInHand(InteractionHand.MAIN_HAND), PreviewContext.itemInHand(entity, InteractionHand.MAIN_HAND));
        assertEquals(30, PreviewContext.bodyYaw(entity, 0.5f));
        assertEquals(75, PreviewContext.headYaw(entity, 0.5f));
        assertEquals(20, PreviewContext.pitch(entity, 0.5f));
        assertEquals(55, PreviewContext.viewPitch(entity, 0.5f));
        assertEquals(Direction.WEST, PreviewContext.direction(entity));
        assertEquals(20, PreviewContext.yawDelta(entity));
    }
}
