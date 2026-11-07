package com.elfmcys.yesstevemodel.compat.touhoulittlemaid.neoforge;

import com.elfmcys.yesstevemodel.client.animation.molang.TLMBinding;
import com.elfmcys.yesstevemodel.client.entity.LivingAnimatable;
import com.elfmcys.yesstevemodel.client.model.ModelResourceBundle;
import com.elfmcys.yesstevemodel.client.model.PlayerModelBundle;
import com.elfmcys.yesstevemodel.geckolib3.core.enums.PlayState;
import com.elfmcys.yesstevemodel.geckolib3.core.event.predicate.AnimationEvent;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.util.StringPool;
import com.elfmcys.yesstevemodel.geckolib3.geo.GeoReplacedEntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;

/** Client state adapter. Network commands, remote model selection and feedback are deferred. */
public final class TouhouLittleMaidCompatImpl {

    private TouhouLittleMaidCompatImpl() {
    }

    public static boolean isLoaded() {
        return com.elfmcys.yesstevemodel.compat.touhoulittlemaid.MaidClient.isLoaded();
    }

    public static boolean isMaidEntity(Entity entity) {
        return com.elfmcys.yesstevemodel.compat.touhoulittlemaid.MaidClient.isMaid(entity);
    }

    public static boolean isMaidRideable(Entity entity) {
        return com.elfmcys.yesstevemodel.compat.touhoulittlemaid.MaidClient.isYsmMaid(entity);
    }

    public static boolean isSimplePlanesEntity(Entity entity) {
        return com.elfmcys.yesstevemodel.compat.touhoulittlemaid.MaidClient.isChair(entity);
    }

    public static boolean isImmersiveAircraftEntity(Entity entity) {
        return com.elfmcys.yesstevemodel.compat.touhoulittlemaid.MaidClient.isSit(entity);
    }

    public static boolean isMaidItem(Item item) {
        return com.elfmcys.yesstevemodel.compat.touhoulittlemaid.MaidClient.isGohei(item);
    }

    public static String getMaidEntityId(Entity entity) {
        return com.elfmcys.yesstevemodel.compat.touhoulittlemaid.MaidClient.chairModel(entity);
    }

    public static boolean isMaidSitting(LivingEntity livingEntity) {
        return com.elfmcys.yesstevemodel.compat.touhoulittlemaid.MaidClient.isFishing(livingEntity);
    }

    public static void registerMaidAnimStates(TLMBinding tlmBinding) {
        com.elfmcys.yesstevemodel.compat.touhoulittlemaid.MaidClient.register(tlmBinding);
    }

    public static PlayState handleMaidInteraction(AnimationEvent<LivingAnimatable<?>> event, LivingEntity livingEntity, Entity entity) {
        return com.elfmcys.yesstevemodel.compat.touhoulittlemaid.MaidClient.interaction(event, livingEntity, entity);
    }

    public static boolean isMaidChatAvailable() {
        return false;
    }

    public static void openMaidChat() {
    }

    public static Object buildControllers(PlayerModelBundle modelBundle, ModelResourceBundle resourceBundle) {
        return com.elfmcys.yesstevemodel.compat.touhoulittlemaid.MaidClientControllers.buildControllers(modelBundle, resourceBundle);
    }

    public static GeoReplacedEntityRenderer<?, ?> getMaidPreviewRenderer(LivingAnimatable<?> animatable) {
        return animatable instanceof com.elfmcys.yesstevemodel.compat.touhoulittlemaid.MaidClientModel ? com.elfmcys.yesstevemodel.compat.touhoulittlemaid.MaidRendering.renderer() : null;
    }
}

