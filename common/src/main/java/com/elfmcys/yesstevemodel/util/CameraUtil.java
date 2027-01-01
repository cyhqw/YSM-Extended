package com.elfmcys.yesstevemodel.util;

import com.elfmcys.yesstevemodel.client.entity.IPreviewAnimatable;
import com.elfmcys.yesstevemodel.client.renderer.ModelPreviewRenderer;
import com.elfmcys.yesstevemodel.client.wheel.WheelCamera;
import com.elfmcys.yesstevemodel.compat.iris.IrisCompat;
import com.elfmcys.yesstevemodel.geckolib3.core.AnimatableEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.context.IContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

public final class CameraUtil {
    public static int getCameraType(IContext<? extends Entity> context) {
        if (context.entity() == Minecraft.getInstance().player && ModelPreviewRenderer.isFirstPerson()
                && !IrisCompat.isRenderingShadowPass()) {
            return WheelCamera.effective(context.mc().options.getCameraType()).ordinal();
        }
        return CameraType.THIRD_PERSON_FRONT.ordinal();
    }

    public static boolean isFirstPerson(AnimatableEntity<? extends Entity> animatableEntity) {
        return animatableEntity.getEntity() == Minecraft.getInstance().player && ModelPreviewRenderer.isFirstPerson()
                && !IrisCompat.isRenderingShadowPass()
                && WheelCamera.effective(Minecraft.getInstance().options.getCameraType()).isFirstPerson();
    }

    public static boolean isThirdPerson(IContext<? extends Entity> context) {
        return isThirdPersonModel(context.geoInstance());
    }

    public static boolean isThirdPersonModel(AnimatableEntity<?> model) {
        return (model instanceof IPreviewAnimatable) || ModelPreviewRenderer.isPreview();
    }
}
