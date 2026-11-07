package com.elfmcys.yesstevemodel.compat.realcamera;

import com.elfmcys.yesstevemodel.client.renderer.CustomEntityTranslucentRenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import com.elfmcys.yesstevemodel.compat.iris.IrisCompat;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class RealCameraCaptureTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void nestedExtractionsAreEntityScopedAndRestoreThePreviousCapture() {
        Entity outer = mock(Entity.class), inner = mock(Entity.class);
        assertFalse(RealCameraCapture.isCapturing());
        String result = RealCameraCapture.extract(outer, () -> {
            assertTrue(RealCameraCapture.isCapturing(outer));
            assertFalse(RealCameraCapture.isCapturing(inner));
            RealCameraCapture.extract(inner, () -> {
                assertTrue(RealCameraCapture.isCapturing(inner));
                assertFalse(RealCameraCapture.isCapturing(outer));
                return null;
            });
            assertTrue(RealCameraCapture.isCapturing(outer));
            return "extracted";
        });
        assertEquals("extracted", result);
        assertFalse(RealCameraCapture.isCapturing());
    }

    @Test
    void failureDoesNotLeaveTheNextEntityInCaptureMode() {
        assertThrows(IllegalStateException.class, () -> RealCameraCapture.extract(mock(Entity.class), () -> {
            throw new IllegalStateException("capture failed");
        }));
        assertFalse(RealCameraCapture.isCapturing());
    }

    @Test
    void nativeCaptureUsesOneRecognizableTexturedPassWithoutRequiringAnActiveCamera() {
        Identifier texture = Identifier.fromNamespaceAndPath("test", "real_camera_capture");
        try (var iris = mockStatic(IrisCompat.class)) {
            var type = RealCameraCapture.extract(mock(Entity.class),
                    () -> CustomEntityTranslucentRenderType.get(texture));
            assertSame(RenderTypes.entityTranslucent(texture), type);
            assertNull(CustomEntityTranslucentRenderType.textureOf(type), "No duplicate alpha passes during capture");
            assertFalse(RealCameraCapture.isCapturing());
        }
    }

    @Test
    void shaderPacksReceiveTheNativeEntityProgramInsteadOfTheSplitAlphaShader() {
        Identifier texture = Identifier.fromNamespaceAndPath("test", "iris_material");
        try (var iris = mockStatic(IrisCompat.class)) {
            iris.when(IrisCompat::isShaderPackInUse).thenReturn(true);
            var type = CustomEntityTranslucentRenderType.get(texture);
            assertSame(RenderTypes.entityTranslucent(texture), type);
            assertNull(CustomEntityTranslucentRenderType.textureOf(type));
        }
    }
}
