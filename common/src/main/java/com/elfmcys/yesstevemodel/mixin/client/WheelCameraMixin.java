package com.elfmcys.yesstevemodel.mixin.client;

import com.elfmcys.yesstevemodel.client.wheel.WheelCamera;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class WheelCameraMixin {
    @Shadow private boolean detached;
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow protected abstract void setPosition(Vec3 pos);

    @Inject(method = "setup", at = @At("RETURN"))
    private void ysm$composeWheelCamera(BlockGetter level, Entity subject, boolean detachedView,
                                        boolean reverse, float partial, CallbackInfo callback) {
        var pose = WheelCamera.sample((Camera) (Object) this, partial);
        if (pose != null) {
            setRotation(pose.yaw(), pose.pitch());
            setPosition(pose.position());
            detached = pose.detached();
        }
    }
}
