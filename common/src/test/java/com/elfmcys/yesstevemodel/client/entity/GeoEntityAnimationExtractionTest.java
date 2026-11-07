package com.elfmcys.yesstevemodel.client.entity;

import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.mojang.blaze3d.systems.RenderSystem;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.world.entity.Entity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GeoEntityAnimationExtractionTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void twoArgumentFirstPersonCallReusesTheCompletedPoseAndMarksItVisible() throws Exception {
        GeoEntity<Entity> animatable = animatable();
        AnimationEvent<?> cached = mock(AnimationEvent.class);
        set(GeoEntity.class, animatable, "modelFuture", CompletableFuture.completedFuture(cached));
        set(GeoEntity.class, animatable, "safelyOffscreen", true);
        set(GeoEntity.class, animatable, "lastRenderedFrame", -1L);
        try (var renderSystem = mockStatic(RenderSystem.class)) {
            assertSame(cached, animatable.processAnimationImpl(.25f, true));

            renderSystem.verify(RenderSystem::assertOnRenderThread);
            verify(animatable).processAnimationImpl(.25f, true, null);
            verify(animatable, never()).setCustomAnimations(any(), any());
            assertNull(get(animatable, "modelFuture"));
            assertEquals(false, get(animatable, "safelyOffscreen"));
            assertEquals(EntityRenderCache.frameIndex(), get(animatable, "lastRenderedFrame"));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void extractionJoinsTheWorkerBeforeApplyingExplicitModelData(boolean firstPerson) throws Exception {
        GeoEntity<Entity> animatable = animatable();
        AnimationEvent<?> cached = mock(AnimationEvent.class);
        AtomicBoolean joined = new AtomicBoolean();
        CompletableFuture<AnimationEvent<?>> completion = new CompletableFuture<>() {
            @Override
            public AnimationEvent<?> join() {
                joined.set(true);
                return cached;
            }
        };
        set(GeoEntity.class, animatable, "modelFuture", completion);
        set(GeoEntity.class, animatable, "safelyOffscreen", true);
        try (var renderSystem = mockStatic(RenderSystem.class)) {
            AnimationEvent<?> event = animatable.processAnimationImpl(.25f, firstPerson, data -> {
                assertTrue(joined.get());
                data.headPitch = 37;
                data.lerpBodyRot = -12;
            });

            assertNotNull(event);
            assertNotSame(cached, event);
            assertEquals(37, event.getModelData().headPitch);
            assertEquals(-12, event.getModelData().lerpBodyRot);
            assertEquals(firstPerson, event.isFirstPerson());
            assertNull(get(animatable, "modelFuture"));
            assertEquals(false, get(animatable, "safelyOffscreen"));
            renderSystem.verify(RenderSystem::assertOnRenderThread);
            verify(animatable).setCustomAnimations(any(), argThat(extracted -> extracted == event));
        }
    }

    @Test
    void firstPersonResamplesAStaleIndependentPoseButReusesTheCurrentSample() throws Exception {
        GeoEntity<Entity> animatable = animatable();
        AnimationEvent<?> cached = mock(AnimationEvent.class);
        animatable.seekTime = 10;
        set(GeoEntity.class, animatable, "independentPoseSampling", true);
        set(GeoEntity.class, animatable, "lastPoseSample", 9f);
        set(GeoEntity.class, animatable, "modelFuture", CompletableFuture.completedFuture(cached));
        try (var renderSystem = mockStatic(RenderSystem.class)) {
            AnimationEvent<?> refreshed = animatable.processAnimationImpl(.25f, true, null);
            assertNotNull(refreshed);
            assertNotSame(cached, refreshed);

            set(GeoEntity.class, animatable, "lastPoseSample", 10f);
            set(GeoEntity.class, animatable, "modelFuture", CompletableFuture.completedFuture(cached));
            assertSame(cached, animatable.processAnimationImpl(.25f, true, null));
            verify(animatable, times(1)).setCustomAnimations(any(), any());
        }
    }

    @Test
    void workerCallsTheBaseImplementationWithoutRenderThreadDispatchOrJoiningItself() throws Exception {
        GeoEntity<Entity> animatable = animatable();
        CompletableFuture<AnimationEvent<?>> completion = new CompletableFuture<>();
        set(GeoEntity.class, animatable, "modelFuture", completion);
        // Fail rather than deadlock if worker dispatch enters either render-thread overload.
        doThrow(new AssertionError("worker dispatched the render overload"))
                .when(animatable).processAnimationImpl(anyFloat(), anyBoolean());
        doThrow(new AssertionError("worker dispatched the render overload"))
                .when(animatable).processAnimationImpl(anyFloat(), anyBoolean(), any());
        try (var renderSystem = mockStatic(RenderSystem.class)) {
            animatable.runAsyncUpdate(.25f);

            assertTrue(completion.isDone());
            assertFalse(completion.isCompletedExceptionally());
            assertTrue(completion.join().isFirstPerson());
            verify(animatable, never()).awaitAsyncResult();
            renderSystem.verifyNoInteractions();
        }
    }

    @SuppressWarnings("unchecked")
    private static GeoEntity<Entity> animatable() throws Exception {
        GeoEntity<Entity> animatable = mock(GeoEntity.class, CALLS_REAL_METHODS);
        set(AnimatableEntity.class, animatable, "entity", mock(Entity.class));
        set(AnimatableEntity.class, animatable, "currentModel", mock(AnimatedGeoModel.class));
        doReturn(null).when(animatable).getLogger();
        doNothing().when(animatable).setCustomAnimations(any(), any());
        return animatable;
    }

    private static void set(Class<?> owner, Object target, String name, Object value) throws Exception {
        var field = owner.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static Object get(Object target, String name) throws Exception {
        var field = GeoEntity.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }
}
