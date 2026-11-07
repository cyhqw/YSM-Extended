package com.elfmcys.yesstevemodel.compat.touhoulittlemaid;

import com.elfmcys.yesstevemodel.client.entity.GeoEntity;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.client.model.ModelAssembly;
import net.minecraft.world.entity.LivingEntity;

import java.util.function.Consumer;

/** Ephemeral client animation state for the model selection already synchronized by TLM. */
public final class MaidClientModel extends LivingAnimatable<LivingEntity> {
    private String localAnimation = "";
    private String previousRoulette = "";

    public MaidClientModel(LivingEntity entity) {
        // Third-party state reads and model resource changes remain on the render thread.
        super(entity, false);
    }

    @Override
    @SuppressWarnings("unchecked")
    public void registerAnimationControllers() {
        Object installer = getModelAssembly().getAnimationBundle().getMaidControllerInstaller();
        if (installer instanceof Consumer<?> consumer) ((Consumer<MaidClientModel>) consumer).accept(this);
        else MaidClientControllers.buildControllers(getModelAssembly().getAnimationBundle(), getModelAssembly().getExpressionCache()).accept(this);
    }

    @Override
    public GeoEntity.ModelWrapper buildRenderShape(ModelAssembly assembly, boolean isDefault) {
        return assembly == null ? null : new TexturedModelWrapper(assembly, isDefault, true, true, 600);
    }

    @Override
    public boolean supportsAsync() {
        return false;
    }

    public void playLocalAnimation(String animation) {
        localAnimation = animation == null ? "" : animation;
    }

    String localAnimation() {
        return localAnimation;
    }

    boolean changedRoulette(String animation) {
        if (previousRoulette.equals(animation)) return false;
        previousRoulette = animation;
        return true;
    }
}
