package com.elfmcys.yesstevemodel.client.renderer.state;

import com.elfmcys.yesstevemodel.geckolib3.geo.PreparedModelMesh;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import java.util.List;

public final class YsmEntityRenderState extends EntityRenderState implements YsmRenderState {
    public final EntityRenderer<?, ?> renderer;
    public PreparedModelMesh mesh;
    public RenderType renderType;
    public List<LayerSnapshot> layers = List.of();
    public boolean disableCulling;

    public YsmEntityRenderState(EntityRenderer<?, ?> renderer) {
        this.renderer = renderer;
    }

    @Override
    public EntityRenderer<?, ?> ysmRenderer() {
        return renderer;
    }
}
