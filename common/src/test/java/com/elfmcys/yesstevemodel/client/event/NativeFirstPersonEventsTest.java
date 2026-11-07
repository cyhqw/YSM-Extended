package com.elfmcys.yesstevemodel.client.event;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.client.model.PlayerModelBundle;
import com.elfmcys.yesstevemodel.client.renderer.FirstPersonRenderContext;
import com.elfmcys.yesstevemodel.client.renderer.HandItemRenderer;
import com.elfmcys.yesstevemodel.client.renderer.RendererManager;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoBone;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.elfmcys.yesstevemodel.resource.models.GeometryDescription;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.Arrays;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class NativeFirstPersonEventsTest {
    @Test
    void bobInverseRestoresTheExactPreBobPoseAndNormal() {
        for (float walk : new float[]{-2.7f, 0, .23f, 12.5f}) {
            PoseStack poses = new PoseStack();
            poses.translate(1, 2, 3);
            poses.mulPose(Axis.YP.rotationDegrees(31));
            poses.scale(2, 2, 2);
            Matrix4f before = new Matrix4f(poses.last().pose());
            Matrix3f normal = new Matrix3f(poses.last().normal());
            float bob = .8f;
            float phase = walk * Mth.PI;
            poses.translate(Mth.sin(phase) * bob * .5f, -Math.abs(Mth.cos(phase) * bob), 0);
            poses.mulPose(Axis.ZP.rotationDegrees(Mth.sin(phase) * bob * 3));
            poses.mulPose(Axis.XP.rotationDegrees(Math.abs(Mth.cos(phase - .2f) * bob) * 5));
            RenderFirstPlayerBackground.undoViewBob(poses, walk, bob);
            assertTrue(before.equals(poses.last().pose(), .00001f), "bob inverse at walk " + walk);
            assertTrue(normal.equals(poses.last().normal(), .00001f), "normal inverse at walk " + walk);
        }
    }

    @Test
    void backgroundIsDeduplicatedPerSubmissionPassRatherThanPerFrame() {
        try (Fixture f = new Fixture()) {
            when(f.renderer.renderBackground(any(), any(), any(), anyInt(), any())).thenReturn(true);
            FirstPersonRenderContext.beginFrame();
            for (int i = 0; i < 2; i++) {
                try (var pass = f.open()) {
                    PoseStack poses = new PoseStack();
                    Matrix4f original = new Matrix4f(poses.last().pose());
                    RenderFirstPlayerBackground.onRenderHand(poses, 123, pass);
                    RenderFirstPlayerBackground.onRenderHand(poses, 123, pass);
                    assertTrue(pass.backgroundSubmitted());
                    assertTrue(original.equals(poses.last().pose(), 0));
                }
            }
            verify(f.renderer, times(2)).renderBackground(eq(f.assembly), eq(f.capability), any(), eq(123), any());
        }
    }

    @Test
    void unsuccessfulBackgroundCanRetryAndExceptionsRestoreCallerPoseAndScope() {
        try (Fixture f = new Fixture()) {
            PoseStack poses = new PoseStack();
            poses.translate(1, 2, 3);
            Matrix4f original = new Matrix4f(poses.last().pose());
            when(f.renderer.renderBackground(any(), any(), any(), anyInt(), any()))
                    .thenReturn(false).thenThrow(new IllegalStateException("submission failed"));
            assertThrows(IllegalStateException.class, () -> {
                try (var pass = f.open()) {
                    RenderFirstPlayerBackground.onRenderHand(poses, 123, pass);
                    assertFalse(pass.backgroundSubmitted());
                    RenderFirstPlayerBackground.onRenderHand(poses, 123, pass);
                }
            });
            assertNull(FirstPersonRenderContext.current());
            assertTrue(original.equals(poses.last().pose(), 0));
            verify(f.renderer, times(2)).renderBackground(eq(f.assembly), eq(f.capability), any(), eq(123), any());
        }
    }

    @Test
    void handHooksOnlyCancelAfterSuccessfulCustomSubmissionInTheMatchingScope() {
        try (Fixture f = new Fixture()) {
            PoseStack poses = new PoseStack();
            when(f.renderer.renderHandItem(any(), any(), any(), any(), anyInt(), any())).thenReturn(false, true);
            assertFalse(ReplacePlayerHandRenderEvent.onRenderArm(HumanoidArm.RIGHT, poses, f.nodes, 123));
            try (var pass = f.open()) {
                assertFalse(ReplacePlayerHandRenderEvent.onRenderArm(HumanoidArm.RIGHT, poses,
                        mock(SubmitNodeCollector.class), 123));
                assertFalse(ReplacePlayerHandRenderEvent.onRenderArm(HumanoidArm.RIGHT, poses, f.nodes, 123));
                assertTrue(ReplacePlayerHandRenderEvent.onRenderArm(HumanoidArm.RIGHT, poses, f.nodes, 123));
            }
            verify(f.renderer, times(2)).renderHandItem(eq(f.assembly), eq(f.capability), eq(HumanoidArm.RIGHT),
                    same(poses), eq(123), any());
        }
    }

    @Test
    void disabledInactiveAndMissingArmModelsDoNotSubmitOrCancelVanilla() {
        try (Fixture f = new Fixture(); var pass = f.open()) {
            PoseStack poses = new PoseStack();
            when(GeneralConfig.DISABLE_SELF_MODEL.get()).thenReturn(true);
            assertFalse(ReplacePlayerHandRenderEvent.onRenderArm(HumanoidArm.LEFT, poses, f.nodes, 123));
            RenderFirstPlayerBackground.onRenderHand(poses, 123, pass);
            when(GeneralConfig.DISABLE_SELF_MODEL.get()).thenReturn(false);
            when(GeneralConfig.DISABLE_SELF_HANDS.get()).thenReturn(true);
            assertFalse(ReplacePlayerHandRenderEvent.onRenderArm(HumanoidArm.LEFT, poses, f.nodes, 123));
            RenderFirstPlayerBackground.onRenderHand(poses, 123, pass);
            when(GeneralConfig.DISABLE_SELF_HANDS.get()).thenReturn(false);
            when(f.capability.isModelActive()).thenReturn(false);
            assertFalse(ReplacePlayerHandRenderEvent.onRenderArm(HumanoidArm.LEFT, poses, f.nodes, 123));
            RenderFirstPlayerBackground.onRenderHand(poses, 123, pass);
            when(f.capability.isModelActive()).thenReturn(true);
            when(f.bundle.getArmModel()).thenReturn(null);
            assertFalse(ReplacePlayerHandRenderEvent.onRenderArm(HumanoidArm.LEFT, poses, f.nodes, 123));
            RenderFirstPlayerBackground.onRenderHand(poses, 123, pass);
            assertFalse(pass.backgroundSubmitted());
            verifyNoInteractions(f.renderer);
        }
    }

    private static final class Fixture implements AutoCloseable {
        final ModConfigSpec.BooleanValue oldSelf = GeneralConfig.DISABLE_SELF_MODEL;
        final ModConfigSpec.BooleanValue oldHands = GeneralConfig.DISABLE_SELF_HANDS;
        final LocalPlayer player = mock(LocalPlayer.class);
        final SubmitNodeCollector nodes = mock(SubmitNodeCollector.class);
        final PlayerCapability capability = mock(PlayerCapability.class);
        final ModelAssembly assembly = mock(ModelAssembly.class);
        final PlayerModelBundle bundle = mock(PlayerModelBundle.class);
        final HandItemRenderer renderer = mock(HandItemRenderer.class);
        final MockedStatic<PlayerCapability> capabilities = mockStatic(PlayerCapability.class);
        final MockedStatic<RendererManager> renderers = mockStatic(RendererManager.class);

        Fixture() {
            GeneralConfig.DISABLE_SELF_MODEL = mock(ModConfigSpec.BooleanValue.class);
            GeneralConfig.DISABLE_SELF_HANDS = mock(ModConfigSpec.BooleanValue.class);
            when(GeneralConfig.DISABLE_SELF_MODEL.get()).thenReturn(false);
            when(GeneralConfig.DISABLE_SELF_HANDS.get()).thenReturn(false);
            when(capability.isModelActive()).thenReturn(true);
            when(capability.getModelAssembly()).thenReturn(assembly);
            when(assembly.getAnimationBundle()).thenReturn(bundle);
            String[][] groups = new String[35][];
            Arrays.setAll(groups, i -> new String[0]);
            when(bundle.getArmModel()).thenReturn(new GeoModel(new GeoBone[0], groups,
                    new boolean[]{true, true, true}, mock(GeometryDescription.class), new boolean[0]));
            capabilities.when(() -> PlayerCapability.get(player)).thenReturn(Optional.of(capability));
            renderers.when(RendererManager::getHandRenderer).thenReturn(renderer);
        }

        FirstPersonRenderContext.Pass open() {
            return FirstPersonRenderContext.open(player, .25f, nodes, new Matrix4f(), false, 0, 0);
        }

        @Override
        public void close() {
            renderers.close();
            capabilities.close();
            GeneralConfig.DISABLE_SELF_MODEL = oldSelf;
            GeneralConfig.DISABLE_SELF_HANDS = oldHands;
        }
    }
}
