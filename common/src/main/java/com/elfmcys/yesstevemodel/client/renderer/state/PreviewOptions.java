package com.elfmcys.yesstevemodel.client.renderer.state;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.entity.Pose;
import org.jetbrains.annotations.Nullable;

/** Overrides are applied before evaluating animations or extracting equipment. */
public record PreviewOptions(float bodyYaw, float headYaw, float pitch, @Nullable Pose pose,
                             boolean hideEquipment, int packedLight, float entityYaw) {
    public PreviewOptions(float bodyYaw, float headYaw, float pitch, @Nullable Pose pose,
                          boolean hideEquipment, int packedLight) {
        this(bodyYaw, headYaw, pitch, pose, hideEquipment, packedLight, headYaw);
    }

    public PreviewOptions(float bodyYaw, float headYaw, float pitch, Pose pose,
                          boolean hideEquipment) {
        this(bodyYaw, headYaw, pitch, pose, hideEquipment, LightTexture.FULL_BRIGHT);
    }

    public boolean overridesPose() {
        return pose != null;
    }

    public static PreviewOptions livePose() {
        return new PreviewOptions(0, 0, 0, null, false, LightTexture.FULL_BRIGHT);
    }
}
