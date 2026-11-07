package com.elfmcys.yesstevemodel.geckolib3.core.controller;

import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.Animation;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.ILoopType;
import com.elfmcys.yesstevemodel.geckolib3.core.enums.PlayState;
import com.elfmcys.yesstevemodel.geckolib3.core.event.ParticleEventKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.BoneAnimation;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.BoneAnimationQueue;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.ConstantPoint;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.BoneKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.LinearKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.Vector3v;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.event.EventKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.context.AnimationContext;
import com.elfmcys.yesstevemodel.geckolib3.core.processor.IBone;
import com.elfmcys.yesstevemodel.geckolib3.core.snapshot.BoneTopLevelSnapshot;
import com.elfmcys.yesstevemodel.geckolib3.core.util.TransitionVector3f;
import com.elfmcys.yesstevemodel.geckolib3.model.provider.data.EntityModelData;
import com.elfmcys.yesstevemodel.molang.runtime.ExpressionEvaluator;
import it.unimi.dsi.fastutil.objects.Object2ReferenceMaps;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PredicateBasedControllerTest {
    private static final float EPSILON = 1.0e-5f;
    private static final String ANIMATION = "use_offhand:shield";
    private static final Vector3f SHIELD_ROTATION = new Vector3f(0.6f, 0.0f, 0.0f);
    private static final Vector3f SHIELD_POSITION = new Vector3f(6.0f, 0.0f, 0.0f);

    @Test
    void stoppingReleasesTheShieldLayerBackToTheMovingLowerLayer() {
        Fixture fixture = new Fixture();
        Vector3f lowerRotation = new Vector3f(0.12f, 0.0f, 0.0f);
        Vector3f lowerPosition = new Vector3f(0.0f, 3.0f, 0.0f);

        fixture.frame(0.0f, PlayState.CONTINUE);
        assertVector(SHIELD_ROTATION, fixture.rotationOver(lowerRotation));
        assertVector(SHIELD_POSITION, fixture.positionOver(lowerPosition));

        fixture.frame(1.0f, PlayState.STOP);
        PredicateBasedController.TransformProviderRecord provider = fixture.onlyProvider();
        assertInstanceOf(ConstantPoint.class, provider.data().rotationQueue,
                "The first STOP frame must already sample the ending transition");
        assertInstanceOf(ConstantPoint.class, provider.data().positionQueue);
        assertVector(SHIELD_ROTATION, fixture.rotationOver(lowerRotation));

        fixture.frame(2.0f, PlayState.STOP);
        assertEquals(1.0f / 3.0f, fixture.onlyProvider().getRotation(fixture.evaluator).percentCompleted, EPSILON);
        Vector3f firstBlend = fixture.rotationOver(lowerRotation);
        assertTrue(firstBlend.x > lowerRotation.x && firstBlend.x < SHIELD_ROTATION.x,
                "The lower running pose must contribute before the shield layer is removed");
        assertVector(new Vector3f(4.0f, 1.0f, 0.0f), fixture.positionOver(lowerPosition));

        fixture.frame(3.0f, PlayState.STOP);
        assertEquals(2.0f / 3.0f, fixture.onlyProvider().getRotation(fixture.evaluator).percentCompleted, EPSILON);
        assertTrue(fixture.rotationOver(lowerRotation).distance(lowerRotation) < firstBlend.distance(lowerRotation));
        assertVector(new Vector3f(2.0f, 2.0f, 0.0f), fixture.positionOver(lowerPosition));

        fixture.frame(4.0f, PlayState.STOP);
        assertTrue(fixture.providers().isEmpty(), "The ended shield animation must have no bone contributions");
        assertVector(lowerRotation, fixture.rotationOver(lowerRotation));
        assertVector(lowerPosition, fixture.positionOver(lowerPosition));
        Vector3f nextRunningPose = new Vector3f(-0.2f, 0.0f, 0.0f);
        fixture.frame(5.0f, PlayState.STOP);
        assertVector(nextRunningPose, fixture.rotationOver(nextRunningPose),
                "A released layer must not pin the arm when the underlying pose changes");
    }

    @Test
    void pausedLayerContributesNothingAndCanResumeTheSameAnimation() {
        Fixture fixture = new Fixture();
        Vector3f runningPose = new Vector3f(-0.15f, 0.0f, 0.0f);
        fixture.frame(0.0f, PlayState.CONTINUE);
        assertVector(SHIELD_ROTATION, fixture.rotationOver(runningPose));

        fixture.frame(1.0f, PlayState.PAUSE);
        assertTrue(fixture.providers().isEmpty());
        assertVector(runningPose, fixture.rotationOver(runningPose));

        fixture.frame(2.0f, PlayState.CONTINUE);
        assertEquals(1, fixture.providers().size());
        assertVector(SHIELD_ROTATION, fixture.rotationOver(runningPose));

        fixture.frame(3.0f, PlayState.STOP);
        fixture.frame(4.0f, PlayState.STOP);
        assertEquals(1.0f / 3.0f, fixture.onlyProvider().getRotation(fixture.evaluator).percentCompleted, EPSILON);
        fixture.frame(6.0f, PlayState.STOP);
        assertTrue(fixture.providers().isEmpty());
        assertVector(runningPose, fixture.rotationOver(runningPose));
    }

    @Test
    void rotationPositionAndScaleUseTheirOwnProgressRegardlessOfSamplingOrder() {
        Fixture fixture = new Fixture();
        fixture.frame(0.0f, PlayState.CONTINUE);
        PredicateBasedController.TransformProviderRecord provider = fixture.onlyProvider();
        BoneAnimationQueue queue = provider.data();
        AnimationControllerContext context = new AnimationControllerContext();
        queue.rotationQueue = new ConstantPoint(0.0f, 4.0f, SHIELD_ROTATION, context);
        queue.positionQueue = new ConstantPoint(2.0f, 4.0f, SHIELD_POSITION, context);
        queue.scaleQueue = new ConstantPoint(3.0f, 4.0f, new Vector3f(2.0f), context);

        assertEquals(0.0f, provider.getRotation(fixture.evaluator).percentCompleted, EPSILON);
        TransitionVector3f position = provider.getPosition(fixture.evaluator);
        assertEquals(0.5f, position.percentCompleted, EPSILON);
        Vector3f positionBelow = new Vector3f(0.0f, 2.0f, 0.0f);
        position.applyLinearBlendTo(positionBelow);
        assertVector(new Vector3f(3.0f, 1.0f, 0.0f), positionBelow);

        TransitionVector3f scale = provider.getScale(fixture.evaluator);
        assertEquals(0.75f, scale.percentCompleted, EPSILON);
        Vector3f scaleBelow = new Vector3f(1.0f);
        scale.applyLinearBlendTo(scaleBelow);
        assertVector(new Vector3f(1.25f), scaleBelow);

        // Reusing the same provider in a different order must not carry an earlier zero weight forward.
        assertEquals(0.75f, provider.getScale(fixture.evaluator).percentCompleted, EPSILON);
        assertEquals(0.0f, provider.getRotation(fixture.evaluator).percentCompleted, EPSILON);
        assertEquals(0.5f, provider.getPosition(fixture.evaluator).percentCompleted, EPSILON);
    }

    private static void assertVector(Vector3f expected, Vector3f actual) {
        assertVector(expected, actual, "Unexpected bone transform");
    }

    private static void assertVector(Vector3f expected, Vector3f actual, String message) {
        assertEquals(expected.x, actual.x, EPSILON, message + " (x)");
        assertEquals(expected.y, actual.y, EPSILON, message + " (y)");
        assertEquals(expected.z, actual.z, EPSILON, message + " (z)");
    }

    private static List<BoneKeyFrame> timeline(Vector3f value) {
        Vector3v point = new Vector3v(value.x, value.y, value.z);
        return List.of(new LinearKeyFrame(0.0f, 100.0f, point, point, point));
    }

    private static final class Fixture {
        // Use the suite's default maker. Mixing SUBCLASS and INLINE in Mockito 5.15
        // makes later class mocks fail MockUtil's handler-identity assertion.
        private final AnimatableEntity<?> animatable = mock(AnimatableEntity.class);
        private final PredicateBasedController<AnimatableEntity<?>> controller;
        private final AnimationEvent<AnimatableEntity<?>> event;
        private final ExpressionEvaluator<AnimationContext<?>> evaluator;
        private PlayState playState = PlayState.CONTINUE;

        @SuppressWarnings({"unchecked", "rawtypes"})
        private Fixture() {
            BoneAnimation animationBone = new BoneAnimation("LeftArm", timeline(SHIELD_ROTATION), timeline(SHIELD_POSITION), List.of());
            Animation animation = new Animation(ANIMATION, 100.0, ILoopType.EDefaultLoopTypes.LOOP,
                    null, null, null, null, new BoneAnimation[]{animationBone},
                    new EventKeyFrame[0], new ParticleEventKeyFrame[0], new EventKeyFrame[0]);
            when(animatable.getAnimation(ANIMATION)).thenReturn(animation);

            IBone bone = mock(IBone.class);
            when(bone.getBoneId()).thenReturn(animationBone.boneId);
            when(bone.getInitialRotation()).thenReturn(new Vector3f());
            when(bone.getScaleX()).thenReturn(1.0f);
            when(bone.getScaleY()).thenReturn(1.0f);
            when(bone.getScaleZ()).thenReturn(1.0f);
            BoneTopLevelSnapshot snapshot = new BoneTopLevelSnapshot(bone);

            controller = new PredicateBasedController<>(animatable, "player.use", 0.0f, (animationEvent, expressionEvaluator) -> {
                if (playState == PlayState.CONTINUE) {
                    animationEvent.getController().setAnimation(ANIMATION, ILoopType.EDefaultLoopTypes.LOOP);
                }
                return playState;
            });
            controller.init(List.of(snapshot), Object2ReferenceMaps.emptyMap());
            EntityModelData modelData = new EntityModelData();
            event = new AnimationEvent<>(animatable, 0.0f, 0.0f, 0, 0.0f, 0.0f, false, false, modelData);
            evaluator = ExpressionEvaluator.evaluator(new AnimationContext<>(null, animatable, event, modelData));
        }

        private void frame(float tick, PlayState state) {
            playState = state;
            event.currentTick = tick;
            controller.process(event, evaluator, true);
        }

        private List<BoneTransformProvider> providers() {
            List<BoneTransformProvider> providers = new ArrayList<>();
            controller.forEachTransform(providers::add);
            return providers;
        }

        private PredicateBasedController.TransformProviderRecord onlyProvider() {
            List<BoneTransformProvider> providers = providers();
            assertEquals(1, providers.size());
            return assertInstanceOf(PredicateBasedController.TransformProviderRecord.class, providers.getFirst());
        }

        private Vector3f rotationOver(Vector3f lowerLayer) {
            Vector3f result = new Vector3f(lowerLayer);
            controller.forEachTransform(provider -> {
                TransitionVector3f contribution = provider.getRotation(evaluator);
                if (contribution != null) contribution.applyRotationBlendTo(result, provider.getBoneTarget().bone.getInitialRotation());
            });
            return result;
        }

        private Vector3f positionOver(Vector3f lowerLayer) {
            Vector3f result = new Vector3f(lowerLayer);
            controller.forEachTransform(provider -> {
                TransitionVector3f contribution = provider.getPosition(evaluator);
                if (contribution != null) contribution.applyLinearBlendTo(result);
            });
            return result;
        }
    }
}
