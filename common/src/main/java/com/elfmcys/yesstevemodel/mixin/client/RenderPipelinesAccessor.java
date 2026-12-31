package com.elfmcys.yesstevemodel.mixin.client;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.renderer.RenderPipelines;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(RenderPipelines.class)
public interface RenderPipelinesAccessor {
    @Accessor("ENTITY_SNIPPET")
    static RenderPipeline.Snippet ysm$getEntitySnippet() {
        throw new AssertionError("Mixin accessor was not applied");
    }

    @Accessor("OIT_ENTITY_SNIPPET")
    static RenderPipeline.Snippet ysm$getOitEntitySnippet() {
        throw new AssertionError("Mixin accessor was not applied");
    }

    @Invoker("register")
    static RenderPipeline ysm$register(RenderPipeline pipeline) {
        throw new AssertionError("Mixin invoker was not applied");
    }
}
