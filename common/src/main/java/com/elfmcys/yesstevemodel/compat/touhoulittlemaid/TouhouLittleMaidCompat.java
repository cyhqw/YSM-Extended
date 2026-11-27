package com.elfmcys.yesstevemodel.compat.touhoulittlemaid;

import com.elfmcys.yesstevemodel.client.animation.molang.TLMBinding;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.client.model.ModelResourceBundle;
import com.elfmcys.yesstevemodel.client.model.PlayerModelBundle;
import com.elfmcys.yesstevemodel.geckolib3.core.enums.PlayState;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.geo.GeoReplacedEntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import org.jetbrains.annotations.Nullable;
import com.elfmcys.yesstevemodel.compat.CompatPolicy;

public final class TouhouLittleMaidCompat {

    private TouhouLittleMaidCompat() {
    }

    public static boolean isLoaded() {
        return CompatPolicy.TOUHOU_LITTLE_MAID && MaidClient.isLoaded();
    }

    public static boolean isMaidEntity(Entity entity) {
        return CompatPolicy.TOUHOU_LITTLE_MAID && MaidClient.isMaid(entity);
    }

    public static boolean isMaidRideable(Entity entity) {
        return CompatPolicy.TOUHOU_LITTLE_MAID && MaidClient.isYsmMaid(entity);
    }

    public static boolean isSimplePlanesEntity(Entity entity) {
        return CompatPolicy.TOUHOU_LITTLE_MAID && MaidClient.isChair(entity);
    }

    public static boolean isImmersiveAircraftEntity(Entity entity) {
        return CompatPolicy.TOUHOU_LITTLE_MAID && MaidClient.isSit(entity);
    }

    public static boolean isMaidItem(Item item) {
        return CompatPolicy.TOUHOU_LITTLE_MAID && MaidClient.isGohei(item);
    }

    public static String getMaidEntityId(Entity entity) {
        return CompatPolicy.TOUHOU_LITTLE_MAID ? MaidClient.chairModel(entity) : "";
    }

    public static boolean isMaidSitting(LivingEntity livingEntity) {
        return CompatPolicy.TOUHOU_LITTLE_MAID && MaidClient.isFishing(livingEntity);
    }

    public static void registerMaidAnimStates(TLMBinding tlmBinding) {
        if (CompatPolicy.TOUHOU_LITTLE_MAID) MaidClient.register(tlmBinding);
    }

    public static PlayState handleMaidInteraction(AnimationEvent<LivingAnimatable<?>> event, LivingEntity livingEntity, Entity entity) {
        return CompatPolicy.TOUHOU_LITTLE_MAID ? MaidClient.interaction(event, livingEntity, entity) : null;
    }

    public static boolean isMaidChatAvailable() {
        return false;
    }

    public static void openMaidChat() {
    }

    public static Object buildControllers(PlayerModelBundle modelBundle, ModelResourceBundle resourceBundle) {
        return CompatPolicy.TOUHOU_LITTLE_MAID ? MaidClientControllers.buildControllers(modelBundle, resourceBundle) : null;
    }

    @Nullable
    public static GeoReplacedEntityRenderer<?, ?> getMaidPreviewRenderer(LivingAnimatable<?> animatable) {
        return CompatPolicy.TOUHOU_LITTLE_MAID && animatable instanceof MaidClientModel ? MaidRendering.renderer() : null;
    }
}
