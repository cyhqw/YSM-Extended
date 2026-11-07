package com.elfmcys.yesstevemodel.geckolib3.core;

import com.elfmcys.yesstevemodel.client.animation.AnimationTracker;
import com.elfmcys.yesstevemodel.client.animation.molang.functions.physics.IPhysics;
import com.elfmcys.yesstevemodel.client.entity.IPreviewAnimatable;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.Animation;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.context.AnimationContext;
import com.elfmcys.yesstevemodel.geckolib3.core.processor.AnimationProcessor;
import com.elfmcys.yesstevemodel.geckolib3.model.provider.data.EntityModelData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.world.entity.Entity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class SelfModelAnimationRateTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void ownBodyHandsAndPreviewAdvanceEveryFrameWithoutReplayingControllerEvents() {
        Minecraft client = mock(Minecraft.class);
        try (var minecraft = mockStatic(Minecraft.class);
             var processors = mockConstruction(AnimationProcessor.class)) {
            minecraft.when(Minecraft::getInstance).thenReturn(client);
            Fixture ownModel = new Fixture(mock(LocalPlayer.class));
            Fixture preview = new PreviewFixture(mock(Entity.class));
            assertTrue(ownModel.requiresFullRateAnimation());
            assertTrue(preview.requiresFullRateAnimation());
            for (Fixture model : new Fixture[]{ownModel, preview}) {
                IPhysics physics = mock(IPhysics.class);
                model.getPhysicsManager().put(1, physics);
                // Ten display frames spanning less than one 60 Hz limiter interval.
                for (int frame = 1; frame <= 10; frame++) {
                    model.frame(frame * 0.01f, true);  // animation worker / first-person body
                    model.frame(frame * 0.01f, false); // third-person or hand render pass
                }
                verify(model.getEvaluationContext(), times(10))
                        .tickAnimation(any(), any(), eq(true), anyBoolean(), eq(false));
                verify(physics, times(8)).update(anyFloat());
            }
            Fixture other = new Fixture(mock(Entity.class));
            assertFalse(other.requiresFullRateAnimation());
            other.reset(); // Remove the legacy limiter's one-second initial accumulator.
            for (int frame = 1; frame <= 10; frame++) other.frame(frame * 0.01f, true);
            verify(other.getEvaluationContext(), times(1))
                    .tickAnimation(any(), any(), eq(true), anyBoolean(), eq(false));
        }
    }

    private static class Fixture extends AnimatableEntity<Entity> {
        Fixture(Entity entity) { super(entity); }
        void frame(float tick, boolean firstPerson) {
            EntityModelData data = new EntityModelData();
            AnimationEvent<AnimatableEntity<Entity>> event = new AnimationEvent<>(this, 0, 0, 0, 0, 0, false, firstPerson, data);
            event.currentTick = tick;
            setCustomAnimations(new AnimationContext<>(entity, this, event, data), event);
        }
        @Override public int getRefreshRate() { return 60; }
        @Override public boolean shouldSkipAnimation(AnimationEvent<?> event) { return event.isFirstPerson(); }
        @Override public Identifier getTextureLocation() { return null; }
        @Override public boolean isModelReady() { return true; }
        @Override public float getHeightScale() { return 1; }
        @Override public float getWidthScale() { return 1; }
        @Override public Animation getAnimation(String name) { return null; }
        @Override public void registerAnimationControllers() { }
    }

    private static final class PreviewFixture extends Fixture implements IPreviewAnimatable {
        PreviewFixture(Entity entity) { super(entity); }
        @Override public AnimationTracker getAnimationStateMachine() { return null; }
        @Override public void setCustomAnimationActive(boolean active) { }
    }
}
