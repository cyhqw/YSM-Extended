package com.elfmcys.yesstevemodel.mixin.client;

import com.mojang.blaze3d.systems.RenderSystem;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = RenderSystem.class, remap = false)
public interface RenderSystemAccessor {
    @Accessor("shaderLightDirections")
    static Vector3f[] ysm$getShaderLightDirections() {
        throw new AssertionError("Mixin accessor was not applied");
    }
}
