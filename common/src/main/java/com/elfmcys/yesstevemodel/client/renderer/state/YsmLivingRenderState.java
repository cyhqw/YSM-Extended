package com.elfmcys.yesstevemodel.client.renderer.state;

import com.elfmcys.yesstevemodel.geckolib3.geo.PreparedModelMesh;
import com.elfmcys.yesstevemodel.client.renderer.effect.ModelSwitchEffectSnapshot;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.resources.Identifier;
import java.util.List;

public final class YsmLivingRenderState extends AvatarRenderState implements YsmRenderState {
    public final EntityRenderer<?, ?> renderer;
    public PreparedModelMesh mesh;
    public RenderType renderType;
    public Identifier texture = MissingTextureAtlasSprite.getLocation();
    public List<LayerSnapshot> layers = List.of();
    public float partialTick;
    public boolean layersFirst;
    public boolean fireRenderEvents = true;
    public boolean cancelled;
    public boolean disableCulling;
    public ModelSwitchEffectSnapshot switchEffect;
    public float switchWhiteFlash;

    public YsmLivingRenderState(EntityRenderer<?, ?> renderer) {
        this.renderer = renderer;
    }

    @Override
    public EntityRenderer<?, ?> ysmRenderer() {
        return renderer;
    }
}
