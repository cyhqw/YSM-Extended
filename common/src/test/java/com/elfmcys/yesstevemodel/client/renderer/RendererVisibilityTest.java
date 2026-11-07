package com.elfmcys.yesstevemodel.client.renderer;

import com.elfmcys.yesstevemodel.geckolib3.core.processor.IBone;
import com.elfmcys.yesstevemodel.geckolib3.geo.JavaModelRenderer;
import com.elfmcys.yesstevemodel.geckolib3.geo.render.built.GeoModel;
import com.elfmcys.yesstevemodel.geckolib3.util.RenderUtils;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Headless regression coverage for the production locator and Java mesh visibility rules.
 * These tests do not verify rendered pixels, loader hook dispatch, or animation selection.
 */
class RendererVisibilityTest {
    @ParameterizedTest(name = "{0}")
    @MethodSource("locatorCases")
    void attachedItemsFollowTheAuthoredLocator(String description, List<IBone> chain, boolean hidden) {
        assertEquals(hidden, RenderUtils.isLocatorHidden(chain), description);
        if (!chain.isEmpty()) {
            assertEquals(hidden, RenderUtils.prepMatrixForLocator(new PoseStack(), chain), description);
        }
    }

    static Stream<Arguments> locatorCases() {
        IBone visible = bone(false, false, 1, 1, 1);
        IBone collapsed = bone(false, false, 0, 0, 0);
        return Stream.of(
                Arguments.of("Missing locator does not request hiding a vanilla item", List.of(), false),
                Arguments.of("Visible locator keeps the vanilla item", List.of(visible), false),
                Arguments.of("Zero-scale terminal locator suppresses the replaced item", List.of(visible, collapsed), true),
                Arguments.of("Collapsed ancestor hides its attached items", List.of(collapsed, visible), true),
                Arguments.of("Hidden terminal locator hides its item", List.of(visible, bone(true, false, 1, 1, 1)), true),
                Arguments.of("Hidden parent cubes allow visible child attachments", List.of(bone(true, false, 1, 1, 1), visible), false),
                Arguments.of("Parent hide-children flag hides attached items", List.of(bone(false, true, 1, 1, 1), visible), true),
                Arguments.of("Mirrored item remains visible", List.of(bone(false, false, -1, 1, 1)), false),
                Arguments.of("One zero axis does not collapse the entire locator", List.of(bone(false, false, 0, 1, 1)), false),
                Arguments.of("Scaled item remains visible", List.of(bone(false, false, 0.5f, 0.5f, 0.5f)), false)
        );
    }

    @ParameterizedTest(name = "selfHidden={0}, hideChildren={1}: parent={2}, child={3}")
    @CsvSource({
            "true, false, false, true",
            "false, true, true, false",
            "true, true, false, false",
            "false, false, true, true"
    })
    void meshVisibilitySeparatesTheBoneFromItsDescendants(boolean hidden, boolean hideChildren,
            boolean parentExpected, boolean childExpected) {
        GeoModel.BakedBone parent = new GeoModel.BakedBone();
        parent.parentIdx = -1;
        GeoModel.BakedBone child = new GeoModel.BakedBone();
        child.parentIdx = 0;
        float[] transforms = new float[24];
        for (int base : new int[]{0, 12}) {
            transforms[base + 6] = transforms[base + 7] = transforms[base + 8] = 1;
        }
        transforms[9] = hidden ? 1 : 0;
        transforms[10] = hideChildren ? 1 : 0;
        boolean[] visible = new boolean[2];
        JavaModelRenderer.calculateBoneMatrix(1, List.of(parent, child), transforms, new Matrix4f[2], visible,
                new boolean[2], new Matrix4f(), null);
        assertEquals(parentExpected, visible[0], "Parent cube visibility");
        assertEquals(childExpected, visible[1], "Child cube visibility");
    }

    @ParameterizedTest(name = "scale=({0},{1},{2}) visible={3}")
    @CsvSource({"-1, 1, 1, true", "0.5, 2, 1, true", "0, 1, 1, true", "0, 0, 0, false"})
    void collapseAndTrackedPivotsFollowVisibilityRatherThanTheScaleSign(float x, float y, float z, boolean expected) {
        GeoModel.BakedBone parent = new GeoModel.BakedBone();
        parent.pivotX = 8;
        parent.pivotY = 16;
        parent.pivotZ = 24;
        GeoModel.BakedBone child = new GeoModel.BakedBone();
        child.parentIdx = 0;
        float[] parameters = new float[24];
        parameters[3] = 2;
        parameters[4] = 3;
        parameters[5] = 4;
        parameters[6] = x;
        parameters[7] = y;
        parameters[8] = z;
        parameters[11] = 1;
        parameters[18] = parameters[19] = parameters[20] = 1;
        float[] pivots = new float[8];
        Arrays.fill(pivots, 99);
        boolean[] visible = new boolean[2], childrenVisible = new boolean[2];
        JavaModelRenderer.calculateBoneMatrix(1, List.of(parent, child), parameters,
                new Matrix4f[2], visible, childrenVisible, new Matrix4f(), pivots);
        assertEquals(expected, visible[0]);
        assertEquals(expected, visible[1]);
        assertEquals(expected, childrenVisible[0]);
        assertEquals(expected ? -6f : 99f, pivots[0]);
        assertEquals(expected ? 19f : 99f, pivots[1]);
        assertEquals(expected ? 28f : 99f, pivots[2]);
        assertEquals(99f, pivots[3], "unused state lane stays intact");
        assertEquals(99f, pivots[4], "untracked child does not publish a pivot");
    }

    private static IBone bone(boolean hidden, boolean hideChildren, float x, float y, float z) {
        return (IBone) Proxy.newProxyInstance(IBone.class.getClassLoader(), new Class<?>[]{IBone.class},
                (proxy, method, arguments) -> switch (method.getName()) {
                    case "getScaleX" -> x;
                    case "getScaleY" -> y;
                    case "getScaleZ" -> z;
                    case "isHidden" -> hidden;
                    case "childBonesAreHiddenToo" -> hideChildren;
                    case "getName" -> "fixture";
                    default -> method.getReturnType() == float.class ? 0.0f : null;
                });
    }
}
