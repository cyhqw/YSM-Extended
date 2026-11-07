package com.elfmcys.yesstevemodel.compat.parcool.neoforge;

import com.elfmcys.yesstevemodel.compat.parcool.ParcoolClientBridge;

import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import com.elfmcys.yesstevemodel.client.entity.CustomPlayerEntity;
import com.elfmcys.yesstevemodel.geckolib3.core.controller.IAnimationController;

import net.minecraft.world.entity.player.Player;
import org.apache.commons.lang3.tuple.Pair;

import java.util.Optional;
import java.util.function.BiFunction;

public final class ParcoolCompatImpl {

    private ParcoolCompatImpl() {
    }


    public static boolean isLoaded() {
        return ParcoolClientBridge.isLoaded();
    }


    public static Optional<Pair<String, String>> getInCompatibleInfo() {
        return ParcoolClientBridge.getInCompatibleInfo();
    }


    public static Optional<BiFunction<String, CustomPlayerEntity, IAnimationController<CustomPlayerEntity>>> getControllerFactory() {
        return ParcoolClientBridge.getControllerFactory();
    }


    public static boolean isPlayerParcooling(Player player) {
        return ParcoolClientBridge.isPlayerParcooling(player);
    }


    public static String getActionName(Player player) {
        return ParcoolClientBridge.getActionName(player);
    }


    public static void registerBindings(CtrlBinding binding) {
        ParcoolClientBridge.registerBindings(binding);
    }
}

