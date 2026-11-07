package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.capability.PlayerCapability;
import com.elfmcys.yesstevemodel.client.entity.PlayerGeoEntity;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import com.elfmcys.yesstevemodel.event.api.SpecialPlayerRenderEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.geo.NativeMeshTestSupport.Collector;
import com.elfmcys.yesstevemodel.geckolib3.geo.NativeMeshTestSupport.DeferredSubmissions;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoBone;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.elfmcys.yesstevemodel.resource.models.GeometryDescription;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.architectury.event.EventResult;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.MockMakers;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;

import static com.elfmcys.yesstevemodel.geckolib3.geo.NativeMeshTestSupport.assertVertices;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class HandItemRendererTest {
    @BeforeAll
    static void initializeMinecraftRegistries() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void retainingTheSameWorldPreservesTheSharedFrameSnapshot() {
        try (Fixture f = new Fixture(true, true, true)) {
            ClientLevel level = mock(ClientLevel.class);
            when(f.player.level()).thenReturn(level);
            var original = f.renderer.snapshot(f.player, f.assembly, f.capability, 123, .25f, 100);

            f.renderer.retainLevel(level);

            assertSame(original, f.renderer.snapshot(f.player, f.assembly, f.capability, 123, .75f, 100));
            assertEquals(1, f.entities.size());
            assertEquals(1, f.eventCount);
        }
    }

    @Test
    void disconnectClearsWorldReferencesWithoutInvalidatingAlreadySubmittedGeometry() throws Exception {
        try (Fixture f = new Fixture(true, true, true)) {
            ClientLevel level = mock(ClientLevel.class);
            when(f.player.level()).thenReturn(level);
            FirstPersonRenderContext.beginFrame();
            try (var pass = f.open()) {
                assertTrue(f.renderer.renderHandItem(f.assembly, f.capability, HumanoidArm.LEFT, new PoseStack(), 123, pass));
                assertTrue(f.renderer.renderBackground(f.assembly, f.capability, new PoseStack(), 123, pass));
            }
            var pending = List.copyOf(f.submissions.entries);
            Collector expected = new Collector();
            pending.forEach(entry -> entry.renderer().render(entry.pose(), expected));
            assertEquals(12, expected.vertexCount);

            f.renderer.retainLevel(null);
            assertReleased(f.renderer);

            Collector actual = new Collector();
            pending.forEach(entry -> entry.renderer().render(entry.pose(), actual));
            assertVertices(expected.vertices, actual.vertices);
            assertNotNull(f.renderer.snapshot(f.player, f.assembly, f.capability, 123, .25f, 100));
            assertEquals(2, f.entities.size(), "A reconnect must create a new entity-bound hand model");
        }
    }

    @Test
    void directWorldTransitionClearsTheCacheBeforeAnotherHandIsRendered() throws Exception {
        try (Fixture f = new Fixture(true, true, true)) {
            ClientLevel originalLevel = mock(ClientLevel.class);
            ClientLevel nextLevel = mock(ClientLevel.class);
            when(f.player.level()).thenReturn(originalLevel);
            f.renderer.snapshot(f.player, f.assembly, f.capability, 123, .25f, 100);

            f.renderer.retainLevel(nextLevel);

            assertReleased(f.renderer);
            assertEquals(1, f.eventCount, "World cleanup must not initialize or render another model");
            when(f.player.level()).thenReturn(nextLevel);
            assertNotNull(f.renderer.snapshot(f.player, f.assembly, f.capability, 123, .25f, 100));
            assertEquals(2, f.entities.size());
        }
    }

    @Test
    void samePlayerAndFrameCannotReuseGeometryAfterItsWorldChanges() {
        try (Fixture f = new Fixture(true, true, true)) {
            ClientLevel originalLevel = mock(ClientLevel.class);
            ClientLevel nextLevel = mock(ClientLevel.class);
            when(f.player.level()).thenReturn(originalLevel);
            var original = f.renderer.snapshot(f.player, f.assembly, f.capability, 123, .25f, 100);
            when(f.player.level()).thenReturn(nextLevel);

            var next = f.renderer.snapshot(f.player, f.assembly, f.capability, 123, .25f, 100);

            assertNotSame(original, next);
            assertEquals(2, f.entities.size());
            assertEquals(2, f.eventCount);
        }
    }

    @Test
    void cancelledExtractionAlsoReleasesItsEntityReferencesOnDisconnect() throws Exception {
        try (Fixture f = new Fixture(true, true, true)) {
            ClientLevel level = mock(ClientLevel.class);
            when(f.player.level()).thenReturn(level);
            f.cancel = true;
            assertNull(f.renderer.snapshot(f.player, f.assembly, f.capability, 123, .25f, 100));

            f.renderer.retainLevel(null);

            assertReleased(f.renderer);
        }
    }

    private static void assertReleased(HandItemRenderer renderer) throws Exception {
        for (String name : List.of("geoModel", "frameLevel", "framePlayer", "frameCapability", "frameAssembly", "frameSnapshot")) {
            var field = HandItemRenderer.class.getDeclaredField(name);
            field.setAccessible(true);
            assertNull(field.get(renderer), name + " must not retain a departed world or its state");
        }
        var frame = HandItemRenderer.class.getDeclaredField("lastFrame");
        frame.setAccessible(true);
        assertEquals(Long.MIN_VALUE, frame.getLong(renderer));
    }

    @Test
    void backgroundBothArmsAndRepeatedPassesShareOneAnimationAndTextureEvent() {
        try (Fixture f = new Fixture(true, true, true)) {
            f.override = Identifier.fromNamespaceAndPath("test", "event_texture");
            FirstPersonRenderContext.beginFrame();
            for (int passIndex = 0; passIndex < 2; passIndex++) {
                try (var pass = f.open()) {
                    assertTrue(f.renderer.renderBackground(f.assembly, f.capability, new PoseStack(), 123, pass));
                    assertTrue(f.renderer.renderHandItem(f.assembly, f.capability, HumanoidArm.LEFT, new PoseStack(), 123, pass));
                    assertTrue(f.renderer.renderHandItem(f.assembly, f.capability, HumanoidArm.RIGHT, new PoseStack(), 123, pass));
                    var snapshot = f.renderer.snapshot(f.player, f.assembly, f.capability, 123, .25f, pass.frame());
                    assertEquals(f.override, snapshot.texture());
                    assertEquals(8, snapshot.left().vertexCount());
                    assertEquals(8, snapshot.right().vertexCount());
                    assertEquals(4, snapshot.background().vertexCount());
                }
            }
            assertEquals(6, f.submissions.entries.size());
            assertEquals(1, f.eventCount);
            verify(f.entities.getFirst()).tickModel();
            verify(f.entities.getFirst()).processAnimationImpl(.25f, true);
            f.types.verify(() -> CustomEntityTranslucentRenderType.get(f.override), times(6));
            f.types.verify(() -> CustomEntityTranslucentRenderType.get(f.texture), never());

            FirstPersonRenderContext.beginFrame();
            try (var pass = f.open()) {
                assertTrue(f.renderer.renderBackground(f.assembly, f.capability, new PoseStack(), 123, pass));
            }
            assertEquals(2, f.eventCount);
            verify(f.entities.getFirst(), times(2)).processAnimationImpl(.25f, true);
        }
    }

    @Test
    void deferredHandsOwnGeometryEvenAfterNextFrameAndSourcePoseMutation() {
        try (Fixture f = new Fixture(true, true, true)) {
            PoseStack poses = new PoseStack();
            poses.translate(2, 3, -4);
            Matrix4f original = new Matrix4f(poses.last().pose());
            FirstPersonRenderContext.beginFrame();
            try (var pass = f.open()) {
                assertTrue(f.renderer.renderHandItem(f.assembly, f.capability, HumanoidArm.LEFT, poses, 123, pass));
                assertTrue(f.renderer.renderBackground(f.assembly, f.capability, poses, 123, pass));
                assertTrue(original.equals(poses.last().pose(), 0.00001f), "caller pose is restored");
            }
            var pending = List.copyOf(f.submissions.entries);
            Collector expected = new Collector();
            pending.forEach(entry -> entry.renderer().render(entry.pose(), expected));
            assertEquals(12, expected.vertexCount);
            assertEquals(123, expected.vertices.getFirst().light());
            assertNotEquals(0, f.pivots[4], "tracked pivots are published for subsequent animation");

            Arrays.fill(f.pivots, -500);
            f.matrices[3] = 1000;
            Arrays.fill(f.model.bakedBones.getFirst().cubes.getFirst().quads.getFirst().positions, 900);
            poses.scale(8, 9, 10);
            FirstPersonRenderContext.beginFrame();
            try (var pass = f.open()) {
                assertTrue(f.renderer.renderHandItem(f.assembly, f.capability, HumanoidArm.LEFT, poses, 456, pass));
            }
            Collector actual = new Collector();
            pending.forEach(entry -> entry.renderer().render(entry.pose(), actual));
            assertVertices(expected.vertices, actual.vertices);
            assertEquals(2, f.eventCount);
        }
    }

    @Test
    void sameFrameIdentityChangesInvalidateTheSnapshotAndCapabilityOwner() {
        try (Fixture f = new Fixture(true, true, true)) {
            var first = f.renderer.snapshot(f.player, f.assembly, f.capability, 123, .25f, 100);
            assertSame(first, f.renderer.snapshot(f.player, f.assembly, f.capability, 123, .75f, 100));
            ModelAssembly replacementAssembly = mock(ModelAssembly.class);
            assertNotSame(first, f.renderer.snapshot(f.player, replacementAssembly, f.capability, 123, .25f, 100));
            assertEquals(1, f.entities.size(), "assembly changes refresh the existing model");
            PlayerCapability replacementCapability = mock(PlayerCapability.class);
            when(replacementCapability.getTextureLocation()).thenReturn(f.texture);
            f.renderer.snapshot(f.player, replacementAssembly, replacementCapability, 123, .25f, 100);
            assertEquals(2, f.entities.size(), "capability changes must not retain the old owner");
            f.renderer.snapshot(mock(LocalPlayer.class), replacementAssembly, replacementCapability, 123, .25f, 100);
            assertEquals(3, f.entities.size());
            assertEquals(4, f.eventCount);
        }
    }

    @Test
    void canceledOrUnavailableSnapshotsDoNotReplaceVanillaAndRetryNextFrame() {
        try (Fixture f = new Fixture(true, true, true)) {
            f.cancel = true;
            FirstPersonRenderContext.beginFrame();
            try (var pass = f.open()) {
                assertFalse(f.renderer.renderBackground(f.assembly, f.capability, new PoseStack(), 123, pass));
                assertFalse(f.renderer.renderHandItem(f.assembly, f.capability, HumanoidArm.LEFT, new PoseStack(), 123, pass));
                assertFalse(f.renderer.renderHandItem(f.assembly, f.capability, HumanoidArm.RIGHT, new PoseStack(), 123, pass));
            }
            assertEquals(1, f.eventCount);
            assertTrue(f.submissions.entries.isEmpty());
            f.cancel = false;
            FirstPersonRenderContext.beginFrame();
            try (var pass = f.open()) {
                assertTrue(f.renderer.renderHandItem(f.assembly, f.capability, HumanoidArm.RIGHT, new PoseStack(), 123, pass));
            }
            assertEquals(2, f.eventCount);

            when(f.entities.getFirst().processAnimationImpl(anyFloat(), eq(true))).thenReturn(null);
            assertNull(f.renderer.snapshot(f.player, f.assembly, f.capability, 123, .25f, Long.MAX_VALUE));
            assertEquals(2, f.eventCount, "no render event when animation is unavailable");
        }
    }

    @Test
    void missingCustomFlagsOrHiddenGeometryLeaveVanillaHands() {
        try (Fixture f = new Fixture(false, true, false)) {
            FirstPersonRenderContext.beginFrame();
            try (var pass = f.open()) {
                assertFalse(f.renderer.renderHandItem(f.assembly, f.capability, HumanoidArm.LEFT, new PoseStack(), 123, pass));
                assertFalse(f.renderer.renderBackground(f.assembly, f.capability, new PoseStack(), 123, pass));
                assertTrue(f.renderer.renderHandItem(f.assembly, f.capability, HumanoidArm.RIGHT, new PoseStack(), 123, pass));
            }
            for (int bone = 0; bone < 3; bone++) f.matrices[bone * 12 + 9] = 1;
            FirstPersonRenderContext.beginFrame();
            try (var pass = f.open()) {
                assertFalse(f.renderer.renderHandItem(f.assembly, f.capability, HumanoidArm.RIGHT, new PoseStack(), 123, pass));
            }
            assertEquals(1, f.submissions.entries.size());
        }
    }

    private static final class Fixture implements AutoCloseable {
        final LocalPlayer player = mock(LocalPlayer.class);
        final PlayerCapability capability = mock(PlayerCapability.class);
        final ModelAssembly assembly = mock(ModelAssembly.class);
        final AnimatedGeoModel animated = mock(AnimatedGeoModel.class);
        final GeoModel model;
        final float[] matrices = new float[36], pivots = new float[12];
        final List<PlayerGeoEntity> entities = new ArrayList<>();
        final DeferredSubmissions submissions = new DeferredSubmissions();
        final SubmitNodeCollector nodes = mock(SubmitNodeCollector.class, withSettings().mockMaker(MockMakers.PROXY));
        final Identifier texture = Identifier.fromNamespaceAndPath("test", "hand");
        final RenderType type = mock(RenderType.class);
        final MockedStatic<SpecialPlayerRenderEvent> events = mockStatic(SpecialPlayerRenderEvent.class);
        final MockedStatic<CustomEntityTranslucentRenderType> types = mockStatic(CustomEntityTranslucentRenderType.class);
        final HandItemRenderer renderer = new HandItemRenderer() {
            @Override
            protected PlayerGeoEntity createGeoEntity(LocalPlayer nextPlayer, PlayerCapability nextCapability) {
                PlayerGeoEntity entity = mock(PlayerGeoEntity.class);
                when(entity.getEntity()).thenReturn(nextPlayer);
                when(entity.getPlayerCapability()).thenReturn(nextCapability);
                when(entity.getCurrentModel()).thenReturn(animated);
                doReturn(mock(AnimationEvent.class)).when(entity).processAnimationImpl(anyFloat(), eq(true));
                entities.add(entity);
                return entity;
            }
        };
        Identifier override;
        boolean cancel;
        int eventCount;

        Fixture(boolean left, boolean right, boolean background) {
            String[][] groups = new String[35][];
            Arrays.setAll(groups, i -> new String[0]);
            model = new GeoModel(new GeoBone[0], groups, new boolean[]{left, right, background},
                    mock(GeometryDescription.class), new boolean[0]);
            model.bakedBones = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                GeoModel.BakedBone bone = new GeoModel.BakedBone();
                bone.partMask = i + 1;
                bone.pivotX = i;
                GeoModel.BakedCube cube = new GeoModel.BakedCube();
                GeoModel.BakedQuad quad = new GeoModel.BakedQuad();
                System.arraycopy(new float[]{0, 0, 1, 1, 0, 1, 1, 1, 1, 0, 1, 1}, 0, quad.positions, 0, 12);
                quad.normal[2] = 1;
                cube.quads.add(quad);
                bone.cubes.add(cube);
                model.bakedBones.add(bone);
                matrices[i * 12 + 6] = matrices[i * 12 + 7] = matrices[i * 12 + 8] = 1;
                matrices[i * 12 + 11] = 1;
            }
            when(animated.getGeoModel()).thenReturn(model);
            when(animated.getMatrixData()).thenReturn(matrices);
            when(animated.getAbsPivotData()).thenReturn(pivots);
            when(capability.getTextureLocation()).thenReturn(texture);
            when(nodes.order(0)).thenReturn(submissions.nodes);
            types.when(() -> CustomEntityTranslucentRenderType.get(any())).thenReturn(type);
            events.when(() -> SpecialPlayerRenderEvent.post(any())).thenAnswer(call -> {
                eventCount++;
                SpecialPlayerRenderEvent event = call.getArgument(0);
                event.setTextureLocation(override);
                return cancel ? EventResult.interruptFalse() : EventResult.pass();
            });
        }

        FirstPersonRenderContext.Pass open() {
            return FirstPersonRenderContext.open(player, .25f, nodes, new Matrix4f(), false, 0, 0);
        }

        @Override public void close() { types.close(); events.close(); }
    }
}
