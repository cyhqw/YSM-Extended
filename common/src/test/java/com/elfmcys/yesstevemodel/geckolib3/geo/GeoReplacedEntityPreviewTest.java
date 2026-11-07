package com.elfmcys.yesstevemodel.geckolib3.geo;

import com.elfmcys.yesstevemodel.capability.VehicleCapability;
import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.client.entity.PlayerPreviewEntity;
import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.client.renderer.state.LayerSnapshot;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewContext;
import com.elfmcys.yesstevemodel.client.renderer.state.PreviewOptions;
import com.elfmcys.yesstevemodel.client.renderer.state.YsmLivingRenderState;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.elfmcys.yesstevemodel.geckolib3.model.provider.data.EntityModelData;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.ModConfigSpec;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import com.elfmcys.yesstevemodel.compat.iris.IrisCompat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GeoReplacedEntityPreviewTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void forcedPoseScopesTheWholeExtractionWithoutChangingPassengerOrFlightFlags(boolean hideEquipment) {
        try (Fixture f = new Fixture()) {
            PreviewOptions options = new PreviewOptions(40, 70, 12, Pose.STANDING, hideEquipment);

            YsmLivingRenderState state = f.renderer.createPreviewState(f.entity, .25f, options);

            assertEquals(Pose.STANDING, state.pose);
            assertEquals(Pose.STANDING, f.tickPose);
            assertEquals(Pose.STANDING, f.basePose);
            assertEquals(Pose.STANDING, f.animationPose);
            assertEquals(Pose.STANDING, f.meshPose);
            assertEquals(Pose.SLEEPING, PreviewContext.pose(f.entity));
            assertEquals(40, state.bodyRot);
            assertEquals(30, state.yRot);
            assertEquals(12, state.xRot);
            assertEquals(-30, f.data.netHeadYaw);
            assertEquals(-12, f.data.headPitch);
            assertTrue(state.isPassenger);
            assertTrue(state.isFallFlying);
            assertTrue(f.data.isSitting);
            assertFalse(state.isCrouching);
            assertFalse(state.isVisuallySwimming);
            assertNull(state.bedOrientation);
            assertPreviewDecorations(state);
            verify(f.animatable).tickModel();
            if (hideEquipment) {
                verify(f.renderer, never()).extractLayers(any(), any(), any(), anyFloat(), any());
                assertTrue(state.layers.isEmpty());
            } else {
                assertEquals(Pose.STANDING, f.layerPose);
                assertEquals(List.of(f.layer), state.layers);
            }
            f.previews.verify(() -> ModelPreviewRenderer.renderVehicleModel(any(), any(), anyFloat()), never());
        }
    }

    @Test
    void livePosePreservesModelDataSleepingClimbingAndVehicleTransforms() {
        try (Fixture f = new Fixture(); var vehicles = mockStatic(VehicleCapability.class)) {
            BlockPos climb = BlockPos.ZERO;
            ClientLevel level = mock(ClientLevel.class);
            BlockState block = mock(BlockState.class);
            when(f.entity.onClimbable()).thenReturn(true);
            when(f.entity.getLastClimbablePos()).thenReturn(Optional.of(climb));
            when(f.entity.level()).thenReturn(level);
            when(level.getBlockState(climb)).thenReturn(block);
            when(block.getOptionalValue(HorizontalDirectionalBlock.FACING)).thenReturn(Optional.of(Direction.SOUTH));
            Entity vehicle = mock(Entity.class);
            VehicleCapability capability = mock(VehicleCapability.class);
            when(f.entity.getVehicle()).thenReturn(vehicle);
            vehicles.when(() -> VehicleCapability.get(vehicle)).thenReturn(Optional.of(capability));
            when(capability.getExpressionOffset()).thenReturn(new Vector3f(.1f, 0, .3f));

            YsmLivingRenderState state = f.renderer.createPreviewState(f.entity, .25f, PreviewOptions.livePose());

            assertNull(f.overrides);
            assertEquals(Pose.SLEEPING, state.pose);
            assertEquals(Direction.EAST, state.bedOrientation);
            assertEquals(Direction.NORTH.get2DDataValue() * 90, state.bodyRot);
            assertEquals(15, state.yRot);
            assertEquals(8, state.xRot);
            assertEquals(12, f.data.lerpBodyRot);
            assertTrue(f.data.isSitting);
            assertTrue(state.isPassenger);
            assertTrue(state.isFallFlying);
            assertPreviewDecorations(state);
            f.previews.verify(() -> ModelPreviewRenderer.renderVehicleModel(same(f.entity), any(), eq(.25f)));
            verify(capability).getExpressionOffset();
        }
    }

    @Test
    void inventoryNormalizesBoundsAndScaleBeforeFreezingItsMesh() {
        try (Fixture f = new Fixture()) {
            PreviewOptions options = new PreviewOptions(0, 0, 0, Pose.STANDING, false);

            YsmLivingRenderState regular = f.renderer.createPreviewState(f.entity, .25f, options);
            YsmLivingRenderState inventory = f.renderer.createInventoryPreviewState(f.entity, .25f, options);

            assertNotSame(regular, inventory);
            assertEquals(2, regular.scale);
            assertEquals(1, inventory.scale);
            assertEquals(.6f, inventory.boundingBoxWidth, .0001f);
            assertEquals(1.8f, inventory.boundingBoxHeight, .0001f);
            assertEquals(List.of(2f, 1f), f.meshScales);
            assertEquals(List.of(1.2f, .6f), f.meshWidths);
            assertEquals(List.of(3.6f, 1.8f), f.meshHeights);
            verify(f.animatable, times(2)).tickModel();
        }
    }

    @Test
    void extractionCapturesShadowCullingAndClearsItForTheNextWorldState() {
        try (Fixture f = new Fixture(); var iris = mockStatic(IrisCompat.class)) {
            YsmLivingRenderState state = f.renderer.createRenderState();
            iris.when(IrisCompat::isRenderingShadowPass).thenReturn(true);
            f.renderer.extractRenderState(f.entity, state, .25f);
            assertTrue(state.disableCulling);

            iris.when(IrisCompat::isRenderingShadowPass).thenReturn(false);
            f.renderer.extractRenderState(f.entity, state, .25f);
            assertFalse(state.disableCulling);
            iris.verify(IrisCompat::isRenderingShadowPass, times(2));
        }
    }

    @Test
    void missingAnimatableCancelsTheFreshStateAndClearsDecorations() {
        try (Fixture f = new Fixture()) {
            doReturn(null).when(f.renderer).getAnimatable(f.entity);

            YsmLivingRenderState state = f.renderer.createPreviewState(f.entity, .25f, PreviewOptions.livePose());

            assertTrue(state.cancelled);
            assertNull(state.mesh);
            assertNull(state.renderType);
            assertTrue(state.layers.isEmpty());
            assertPreviewDecorations(state);
            verify(f.animatable, never()).tickModel();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void disconnectedDummyIsRejectedBeforeVanillaExtractionAndClearsReusedGeometry() {
        GeoReplacedEntityRenderer<Player, CustomPlayerEntity> renderer = mock(GeoReplacedEntityRenderer.class, CALLS_REAL_METHODS);
        PlayerPreviewEntity preview = mock(PlayerPreviewEntity.class);
        Player player = mock(Player.class);
        when(preview.getEntity()).thenReturn(player);
        when(preview.preparePreviewLevel()).thenReturn(false);
        YsmLivingRenderState state = renderer.createRenderState();
        state.mesh = mock(PreparedModelMesh.class);
        state.renderType = mock(RenderType.class);
        state.layers = List.of(mock(LayerSnapshot.class));
        state.displayFireAnimation = true;
        state.shadowPieces.add(null);

        renderer.extractAnimatable(preview, state, .25f, null, PreviewOptions.livePose());

        assertTrue(state.cancelled);
        assertNull(state.mesh);
        assertNull(state.renderType);
        assertTrue(state.layers.isEmpty());
        assertFalse(state.displayFireAnimation);
        assertTrue(state.shadowPieces.isEmpty());
        verify(preview).preparePreviewLevel();
        verify(renderer, never()).extractBaseState(any(), any(), anyFloat());
        verify(preview, never()).processAnimationImpl(anyFloat(), anyBoolean(), any());
    }

    private static void assertPreviewDecorations(YsmLivingRenderState state) {
        assertFalse(state.fireRenderEvents);
        assertTrue(state.disableCulling);
        assertEquals(LightCoordsUtil.FULL_BRIGHT, state.lightCoords);
        assertNull(state.nameTag);
        assertNull(state.scoreText);
        assertNull(state.leashStates);
        assertFalse(state.displayFireAnimation);
        assertFalse(state.isInvisible);
        assertFalse(state.isInvisibleToPlayer);
        assertEquals(0, state.outlineColor);
        assertEquals(0, state.shadowRadius);
        assertTrue(state.shadowPieces.isEmpty());
    }

    private static final class Fixture implements AutoCloseable {
        final LivingEntity entity = mock(LivingEntity.class);
        final GeoReplacedEntityRenderer<LivingEntity, LivingAnimatable<LivingEntity>> renderer;
        final LivingAnimatable<LivingEntity> animatable;
        final EntityModelData data = new EntityModelData();
        final LayerSnapshot layer = mock(LayerSnapshot.class);
        final MockedStatic<ModelPreviewRenderer> previews = mockStatic(ModelPreviewRenderer.class);
        final ModConfigSpec.BooleanValue previousVehicleSetting = GeneralConfig.DISABLE_VEHICLE_MODEL;
        final List<Float> meshScales = new ArrayList<>();
        final List<Float> meshWidths = new ArrayList<>();
        final List<Float> meshHeights = new ArrayList<>();
        Pose tickPose, basePose, animationPose, meshPose, layerPose;
        Consumer<EntityModelData> overrides;
        YsmLivingRenderState extracting;

        @SuppressWarnings("unchecked")
        Fixture() {
            renderer = mock(GeoReplacedEntityRenderer.class, CALLS_REAL_METHODS);
            animatable = mock(LivingAnimatable.class);
            GeneralConfig.DISABLE_VEHICLE_MODEL = mock(ModConfigSpec.BooleanValue.class);
            when(GeneralConfig.DISABLE_VEHICLE_MODEL.get()).thenReturn(false);
            when(entity.getPose()).thenReturn(Pose.SLEEPING);
            when(animatable.getEntity()).thenReturn(entity);
            doReturn(animatable).when(renderer).getAnimatable(entity);
            doAnswer(invocation -> {
                tickPose = PreviewContext.pose(entity);
                return null;
            }).when(animatable).tickModel();
            doAnswer(invocation -> {
                basePose = PreviewContext.pose(entity);
                extracting = invocation.getArgument(1);
                extracting.scale = 2;
                extracting.boundingBoxWidth = 1.2f;
                extracting.boundingBoxHeight = 3.6f;
                extracting.pose = Pose.SLEEPING;
                extracting.bedOrientation = Direction.EAST;
                extracting.isPassenger = true;
                extracting.isFallFlying = true;
                extracting.isCrouching = true;
                extracting.isVisuallySwimming = true;
                extracting.nameTag = Component.literal("live name");
                extracting.scoreText = Component.literal("live score");
                extracting.leashStates = List.of();
                extracting.displayFireAnimation = true;
                extracting.isInvisible = true;
                extracting.isInvisibleToPlayer = true;
                extracting.outlineColor = -1;
                extracting.shadowPieces.add(null);
                extracting.shadowRadius = 2;
                return null;
            }).when(renderer).extractBaseState(same(entity), any(), eq(.25f));
            data.isSitting = true;
            data.lerpBodyRot = 12;
            data.rawNetHeadYaw = 15;
            data.rawHeadPitch = 8;
            AnimationEvent<?> event = mock(AnimationEvent.class);
            when(event.getModelData()).thenReturn(data);
            doAnswer(invocation -> {
                animationPose = PreviewContext.pose(entity);
                overrides = invocation.getArgument(2);
                if (overrides != null) overrides.accept(data);
                return event;
            }).when(animatable).processAnimationImpl(anyFloat(), anyBoolean(), any());
            when(animatable.isRenderShapeReady()).thenReturn(true);
            AnimatedGeoModel model = mock(AnimatedGeoModel.class);
            when(model.getGeoModel()).thenReturn(mock(GeoModel.class));
            when(animatable.getCurrentModel()).thenReturn(model);
            when(animatable.getTextureLocation()).thenReturn(Identifier.fromNamespaceAndPath("test", "preview"));
            doReturn(mock(RenderType.class)).when(renderer).getRenderType(any(), anyBoolean(), anyBoolean(), anyBoolean());
            doNothing().when(renderer).renderEarly(any(), any(), anyFloat());
            doAnswer(invocation -> {
                meshPose = PreviewContext.pose(entity);
                meshScales.add(extracting.scale);
                meshWidths.add(extracting.boundingBoxWidth);
                meshHeights.add(extracting.boundingBoxHeight);
                return mock(PreparedModelMesh.class);
            }).when(renderer).extractMesh(any(), any(), any(PoseStack.class), anyInt(), anyInt(), anyInt(),
                    anyFloat(), anyFloat(), anyFloat(), anyFloat());
            doAnswer(invocation -> {
                layerPose = PreviewContext.pose(entity);
                List<LayerSnapshot> layers = invocation.getArgument(4);
                layers.add(layer);
                return null;
            }).when(renderer).extractLayers(any(), any(), any(), anyFloat(), any());
        }

        @Override
        public void close() {
            GeneralConfig.DISABLE_VEHICLE_MODEL = previousVehicleSetting;
            previews.close();
        }
    }
}
