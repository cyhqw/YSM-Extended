package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.geo.IGeoRenderer;
import com.elfmcys.yesstevemodel.geckolib3.geo.JavaModelRenderer;
import com.elfmcys.yesstevemodel.geckolib3.geo.PreparedModelMesh;
import com.elfmcys.yesstevemodel.geckolib3.geo.animated.AnimatedGeoModel;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.elfmcys.yesstevemodel.geckolib3.util.EModelRenderCycle;
import com.elfmcys.yesstevemodel.geckolib3.util.IRenderCycle;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Shared extraction contract and native render-type selection; no immediate drawing in extraction. */
class GeoRendererAlphaPassTest {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("test", "model");

    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void extractionResetsAnimationBeforePreparingAndThenAdvancesTheCycle() {
        Fixture fixture = new Fixture();
        PreparedModelMesh prepared = mock(PreparedModelMesh.class);
        doAnswer(call -> { fixture.events.add("reset"); return null; }).when(fixture.entity).resetAnimationState();
        try (MockedStatic<JavaModelRenderer> meshes = mockStatic(JavaModelRenderer.class)) {
            meshes.when(() -> JavaModelRenderer.prepareMesh(fixture.pose.last(), fixture.mesh,
                    fixture.bones, fixture.pivots, 2, 3, 4, .5f, .6f, .7f, .8f)).thenAnswer(call -> {
                assertEquals(List.of("reset"), fixture.events);
                assertSame(EModelRenderCycle.INITIAL, fixture.cycle);
                fixture.events.add("prepare");
                return prepared;
            });

            assertSame(prepared, fixture.renderer.extractMesh(fixture.model, fixture.entity,
                    fixture.pose, 2, 3, 4, .5f, .6f, .7f, .8f));
            assertEquals(List.of("reset", "prepare", "cycle"), fixture.events);
            assertSame(EModelRenderCycle.REPEATED, fixture.cycle);
            meshes.verify(() -> JavaModelRenderer.prepareMesh(fixture.pose.last(), fixture.mesh,
                    fixture.bones, fixture.pivots, 2, 3, 4, .5f, .6f, .7f, .8f));
            meshes.verifyNoMoreInteractions();
            verify(fixture.entity).resetAnimationState();
            verifyNoMoreInteractions(fixture.entity);
            verifyNoInteractions(prepared);
        }
    }

    @Test
    void renderTypeSelectionPreservesVisibilityOutlineAndTransparencyRules() {
        Fixture fixture = new Fixture();
        RenderType translucent = mock(RenderType.class), cutout = mock(RenderType.class), outline = mock(RenderType.class);
        try (MockedStatic<CustomEntityTranslucentRenderType> custom = mockStatic(CustomEntityTranslucentRenderType.class);
             MockedStatic<RenderTypes> nativeTypes = mockStatic(RenderTypes.class)) {
            custom.when(() -> CustomEntityTranslucentRenderType.get(TEXTURE)).thenReturn(translucent);
            nativeTypes.when(() -> RenderTypes.entityCutout(TEXTURE)).thenReturn(cutout);
            nativeTypes.when(() -> RenderTypes.outline(TEXTURE)).thenReturn(outline);
            for (boolean outlined : new boolean[]{false, true}) {
                assertSame(translucent, fixture.renderer.getRenderType(TEXTURE, true, outlined, true));
                assertSame(cutout, fixture.renderer.getRenderType(TEXTURE, true, outlined, false));
            }
            for (boolean transparent : new boolean[]{false, true}) {
                assertSame(outline, fixture.renderer.getRenderType(TEXTURE, false, true, transparent));
                assertNull(fixture.renderer.getRenderType(TEXTURE, false, false, transparent));
            }
        }
    }

    @Test
    void earlyModelScaleIsAppliedOnlyDuringTheInitialCycle() {
        Fixture fixture = new Fixture();
        when(fixture.entity.getHeightScale()).thenReturn(2f);
        when(fixture.entity.getWidthScale()).thenReturn(3f);
        fixture.renderer.renderEarly(fixture.entity, fixture.pose, .25f);
        assertEquals(2f, fixture.pose.last().pose().m00());
        assertEquals(3f, fixture.pose.last().pose().m11());
        assertEquals(2f, fixture.pose.last().pose().m22());
        fixture.cycle = EModelRenderCycle.REPEATED;
        fixture.renderer.renderEarly(fixture.entity, fixture.pose, .75f);
        assertEquals(2f, fixture.pose.last().pose().m00());
        assertEquals(3f, fixture.pose.last().pose().m11());
        assertEquals(2f, fixture.pose.last().pose().m22());
        verify(fixture.entity).getHeightScale();
        verify(fixture.entity).getWidthScale();
    }

    private static final class Fixture {
        final PoseStack pose = new PoseStack();
        final GeoModel mesh = mock(GeoModel.class);
        final AnimatedGeoModel model = mock(AnimatedGeoModel.class);
        final AnimatableEntity<?> entity = mock(AnimatableEntity.class);
        final float[] bones = new float[12], pivots = new float[4];
        final List<String> events = new ArrayList<>();
        IRenderCycle cycle = EModelRenderCycle.INITIAL;
        final IGeoRenderer<AnimatableEntity<?>> renderer = new IGeoRenderer<>() {
            @Override public IRenderCycle getCurrentModelRenderCycle() { return cycle; }
            @Override public void setCurrentModelRenderCycle(IRenderCycle value) { events.add("cycle"); cycle = value; }
        };

        Fixture() {
            when(model.getGeoModel()).thenReturn(mesh);
            when(model.getMatrixData()).thenReturn(bones);
            when(model.getAbsPivotData()).thenReturn(pivots);
        }
    }
}
