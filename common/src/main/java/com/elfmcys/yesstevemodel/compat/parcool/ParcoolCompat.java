package com.elfmcys.yesstevemodel.compat.parcool;

import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.controller.IAnimationController;
import net.minecraft.world.entity.player.Player;
import com.elfmcys.yesstevemodel.compat.CompatPolicy;
import org.apache.commons.lang3.tuple.Pair;

import java.util.Optional;
import java.util.function.BiFunction;

public final class ParcoolCompat {

    private ParcoolCompat() {
    }

    public static boolean isLoaded() {
        return CompatPolicy.PARCOOL && ParcoolClientBridge.isLoaded();
    }

    public static Optional<Pair<String, String>> getInCompatibleInfo() {
        return CompatPolicy.PARCOOL ? ParcoolClientBridge.getInCompatibleInfo() : Optional.empty();
    }

    public static Optional<BiFunction<String, CustomPlayerEntity, IAnimationController<CustomPlayerEntity>>> getControllerFactory() {
        return CompatPolicy.PARCOOL ? ParcoolClientBridge.getControllerFactory() : Optional.empty();
    }

    public static boolean isPlayerParcooling(Player player) {
        return CompatPolicy.PARCOOL && ParcoolClientBridge.isPlayerParcooling(player);
    }

    public static String getActionName(Player player) {
        return CompatPolicy.PARCOOL ? ParcoolClientBridge.getActionName(player) : "";
    }

    public static void registerBindings(CtrlBinding binding) {
        if (CompatPolicy.PARCOOL) {
            ParcoolClientBridge.registerBindings(binding);
        } else {
            binding.livingEntityVar("parcool_state", ctx -> "");
        }
    }
}
