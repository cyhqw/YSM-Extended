package com.elfmcys.yesstevemodel.compat.simplehats;

import com.elfmcys.yesstevemodel.client.renderer.state.LayerSnapshot;
import com.elfmcys.yesstevemodel.geckolib3.core.processor.IBone;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SimpleHatsNativeRendererTest {
    private static boolean hideFirstPerson;
    private static boolean failParticles;
    private static int particleCalls;
    private static ItemStack particleStack;

    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @BeforeEach
    void resetHooks() {
        hideFirstPerson = false;
        failParticles = false;
        particleCalls = 0;
        particleStack = null;
    }

    @Test
    void conditionalNativeAdapterUsesTheVisibleStackConfigOffsetAndExclusiveStates() throws Exception {
        Fixture f = new Fixture();
        PoseStack expected = new PoseStack();
        expected.mulPose(Axis.ZP.rotationDegrees(180));
        expected.scale(1.01f, 1.01f, 1.01f);
        expected.translate(0, -.125, 0);
        expected.translate(0, -.25, 0);
        expected.mulPose(Axis.YP.rotationDegrees(180));
        expected.scale(.625f, -.625f, -.625f);
        doAnswer(invocation -> {
            assertTrue(expected.last().pose().equals(f.pose.last().pose(), .00001f));
            return null;
        }).when(f.items).updateForLiving(any(), same(f.stack), eq(ItemDisplayContext.HEAD), same(f.entity));

        assertTrue(f.extract(api(), false, false));
        assertTrue(f.extract(api(), false, false));

        var states = ArgumentCaptor.forClass(ItemStackRenderState.class);
        verify(f.items, times(2)).updateForLiving(states.capture(), same(f.stack), eq(ItemDisplayContext.HEAD), same(f.entity));
        assertNotSame(states.getAllValues().get(0), states.getAllValues().get(1));
        assertEquals(2, f.output.size());
        assertEquals(2, particleCalls);
        assertSame(f.stack, particleStack);
        assertEquals(new Matrix4f(), f.pose.last().pose());
        assertTrue(f.pose.isEmpty());
    }

    @Test
    void firstPersonConfigHidesTheHatWithoutTriggeringFallbackOrParticles() throws Exception {
        Fixture f = new Fixture();
        hideFirstPerson = true;
        assertTrue(f.extract(api(), true, false));
        verifyNoInteractions(f.items);
        assertEquals(0, particleCalls);
        assertTrue(f.output.isEmpty());
        assertTrue(f.pose.isEmpty());
    }

    @Test
    void hiddenLocatorDoesNotProduceAnItemOrParticles() throws Exception {
        Fixture f = new Fixture();
        when(f.bone.isHidden()).thenReturn(true);
        assertTrue(f.extract(api(), false, false));
        verifyNoInteractions(f.items);
        assertEquals(0, particleCalls);
        assertTrue(f.output.isEmpty());
        assertTrue(f.pose.isEmpty());
    }

    @Test
    void previewExtractsTheHatWithoutWorldParticleSideEffects() throws Exception {
        Fixture f = new Fixture();
        assertTrue(f.extract(api(), false, true));
        assertEquals(1, f.output.size());
        assertEquals(0, particleCalls);
    }

    @Test
    void invisibleHatStillUsesTheOfficialParticleHookWithoutVisibleGeometry() throws Exception {
        Fixture f = new Fixture();
        when(f.entity.isInvisible()).thenReturn(true);
        assertTrue(f.extract(api(), false, false));
        verifyNoInteractions(f.items);
        assertTrue(f.output.isEmpty());
        assertEquals(1, particleCalls);
    }

    @Test
    void missingParticleAbiDoesNotDisableTheNativeHatModel() throws Exception {
        Fixture f = new Fixture();
        var api = api();
        assertTrue(f.extract(new SimpleHatsNativeRenderer.Api(api.hideFirstPerson(), api.yOffset(), null), false, false));
        assertEquals(1, f.output.size());
        verify(f.items).updateForLiving(any(), same(f.stack), eq(ItemDisplayContext.HEAD), same(f.entity));
        assertEquals(0, particleCalls);
    }

    @Test
    void particleLinkageFailureDoesNotFallBackOrChangeTheExtractedHat() throws Exception {
        Fixture f = new Fixture();
        failParticles = true;
        assertTrue(f.extract(api(), false, false));
        assertEquals(1, f.output.size());
        assertEquals(1, particleCalls);
        assertEquals(new Matrix4f(), f.pose.last().pose());
        assertTrue(f.pose.isEmpty());
    }

    @Test
    void unavailableNativeApiReturnsAnExplicitOrdinaryItemFallback() {
        Fixture f = new Fixture();
        assertFalse(f.extract(null, false, false));
        verifyNoInteractions(f.items);
        assertTrue(f.output.isEmpty());
        assertTrue(f.pose.isEmpty());
    }

    @Test
    void resolverFailureRestoresTheHatLocatorPose() throws Exception {
        Fixture f = new Fixture();
        doThrow(new IllegalStateException("hat item model")).when(f.items)
                .updateForLiving(any(), same(f.stack), eq(ItemDisplayContext.HEAD), same(f.entity));
        var api = api();
        assertThrows(IllegalStateException.class, () -> f.extract(api, false, false));
        assertEquals(new Matrix4f(), f.pose.last().pose());
        assertTrue(f.pose.isEmpty());
        assertTrue(f.output.isEmpty());
        assertEquals(0, particleCalls);
    }

    private static SimpleHatsNativeRenderer.Api api() throws Exception {
        return new SimpleHatsNativeRenderer.Api(method("hide"), method("offset"),
                method("particles", LivingEntity.class, ItemStack.class));
    }

    private static Method method(String name, Class<?>... arguments) throws Exception {
        Method method = Hooks.class.getDeclaredMethod(name, arguments);
        method.setAccessible(true);
        return method;
    }

    public static final class Hooks {
        public static boolean hide() { return hideFirstPerson; }
        public static double offset() { return .125; }
        public static void particles(LivingEntity entity, ItemStack stack) {
            particleCalls++;
            particleStack = stack;
            if (failParticles) throw new NoSuchMethodError("version-specific camera ABI");
        }
    }

    private static final class Fixture {
        final AnimatedGeoModel model = mock(AnimatedGeoModel.class);
        final LivingEntity entity = mock(LivingEntity.class);
        final IBone bone = mock(IBone.class);
        final ItemStack stack = mock(ItemStack.class);
        final ItemModelResolver items = mock(ItemModelResolver.class);
        final PoseStack pose = new PoseStack();
        final List<LayerSnapshot> output = new ArrayList<>();

        Fixture() {
            when(bone.getScaleX()).thenReturn(1f);
            when(bone.getScaleY()).thenReturn(1f);
            when(bone.getScaleZ()).thenReturn(1f);
            when(model.headBones()).thenReturn(List.of(bone));
            doReturn(EntityTypes.PLAYER).when(entity).getType();
        }

        boolean extract(SimpleHatsNativeRenderer.Api api, boolean firstPerson, boolean preview) {
            return SimpleHatsNativeRenderer.extract(api, model, entity, stack, pose, items, output, firstPerson, preview);
        }
    }
}
