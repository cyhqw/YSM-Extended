package com.elfmcys.yesstevemodel.client.entity;

import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.model.ModelResourceBundle;
import com.elfmcys.yesstevemodel.client.model.PlayerModelBundle;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.Animation;
import com.elfmcys.yesstevemodel.geckolib3.core.builder.ILoopType;
import com.elfmcys.yesstevemodel.geckolib3.core.event.ParticleEventKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.BoneAnimation;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.LinearKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.bone.Vector3v;
import com.elfmcys.yesstevemodel.geckolib3.core.keyframe.event.EventKeyFrame;
import com.elfmcys.yesstevemodel.geckolib3.geo.JavaModelRenderer;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import it.unimi.dsi.fastutil.objects.Object2ReferenceOpenHashMap;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OffscreenPosePolicyTest {
    @Test
    void explicitSelfModelFlagNeverEntersOffscreenSampling() throws Exception {
        CustomPlayerEntity ownModel = mock(CustomPlayerEntity.class, CALLS_REAL_METHODS);
        when(ownModel.isLocalPlayerModel()).thenReturn(true);
        assertTrue(ownModel.requiresFullRateAnimation());
        var offscreen = GeoEntity.class.getDeclaredField("safelyOffscreen");
        var independent = GeoEntity.class.getDeclaredField("independentPoseSampling");
        offscreen.setAccessible(true);
        independent.setAccessible(true);
        offscreen.setBoolean(ownModel, true);
        independent.setBoolean(ownModel, true);
        ownModel.updateFrameVisibility(Long.MAX_VALUE, null);
        assertFalse(offscreen.getBoolean(ownModel));
        assertFalse(independent.getBoolean(ownModel));
    }

    @Test
    void certifiedRotationsStayInsideSweptBoundsAndExpressionsAreNeverEvaluated() {
        GeoModel model = mock(GeoModel.class);
        GeoModel.BakedBone parent = new GeoModel.BakedBone();
        parent.pivotX = 12;
        parent.pivotY = 20;
        GeoModel.BakedBone child = new GeoModel.BakedBone();
        child.parentIdx = 0;
        child.pivotX = -8;
        child.pivotZ = 9;
        GeoModel.BakedCube cube = new GeoModel.BakedCube();
        GeoModel.BakedQuad quad = new GeoModel.BakedQuad();
        quad.positions[0] = 2;
        quad.positions[1] = 3;
        quad.positions[2] = -4;
        cube.quads.add(quad);
        child.cubes.add(cube);
        model.bakedBones = List.of(parent, child);

        double radius = OffscreenPosePolicy.radius(assembly(model, new Vector3v(1, 2, 3)));
        assertTrue(Double.isFinite(radius));
        Random random = new Random(513);
        for (int sample = 0; sample < 128; sample++) {
            float[] transforms = new float[24];
            for (int offset : new int[]{0, 12}) {
                for (int axis = 0; axis < 3; axis++) transforms[offset + axis] = random.nextFloat() * 40 - 20;
                transforms[offset + 6] = transforms[offset + 7] = transforms[offset + 8] = 1;
            }
            Matrix4f matrix = JavaModelRenderer.calculateBoneMatrix(1, model.bakedBones, transforms,
                    new Matrix4f[2], new boolean[2], new boolean[2], new Matrix4f(), null);
            assertTrue(matrix.transformPosition(new Vector3f(2, 3, -4)).length() <= radius);
        }

        AtomicInteger expressionCalls = new AtomicInteger();
        Vector3v expression = new Vector3v(0, 0, 0, evaluator -> expressionCalls.incrementAndGet(), null, null);
        assertTrue(Double.isNaN(OffscreenPosePolicy.radius(assembly(model, expression))));
        assertEquals(0, expressionCalls.get());
        parent.parentIdx = 1;
        assertTrue(Double.isNaN(OffscreenPoseBounds.rotationOnlyRadius(model)));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static ModelAssembly assembly(GeoModel model, Vector3v value) {
        Animation animation = new Animation("walk", 20, ILoopType.EDefaultLoopTypes.LOOP,
                null, null, null, null,
                new BoneAnimation[]{new BoneAnimation("body",
                        List.of(new LinearKeyFrame(0, 20, value, value, value)), List.of(), List.of())},
                new EventKeyFrame[0], new ParticleEventKeyFrame[0], new EventKeyFrame[0]);
        var animations = new Object2ReferenceOpenHashMap<String, Animation>();
        animations.put("walk", animation);
        PlayerModelBundle bundle = mock(PlayerModelBundle.class);
        when(bundle.getMainModel()).thenReturn(model);
        when(bundle.getMainAnimations()).thenReturn(animations);
        when(bundle.getAnimationEntries()).thenReturn(new Object2ReferenceOpenHashMap<>());
        ModelResourceBundle resources = mock(ModelResourceBundle.class);
        when(resources.getFunctions()).thenReturn(new Object2ReferenceOpenHashMap<>());
        when(resources.getEvents()).thenReturn(new Object2ReferenceOpenHashMap<>());
        ModelAssembly assembly = mock(ModelAssembly.class);
        when(assembly.getAnimationBundle()).thenReturn(bundle);
        when(assembly.getExpressionCache()).thenReturn(resources);
        return assembly;
    }
}
