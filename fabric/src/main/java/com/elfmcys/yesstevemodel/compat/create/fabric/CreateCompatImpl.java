package com.elfmcys.yesstevemodel.compat.create.fabric;

import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import com.elfmcys.yesstevemodel.compat.CompatPolicy;
import net.minecraft.world.entity.player.Player;

/** Matches the 1.20.1 Fabric compatibility boundary. */
public final class CreateCompatImpl {

    private CreateCompatImpl() {
    }

    public static boolean isLoaded() {
        return CompatPolicy.CREATE;
    }

    public static boolean isPlayerOnCreateContraption(Player player) {
        return false;
    }

    public static void registerCreateFunctions(CtrlBinding binding) {
        binding.playerEntityVar("create_hanging_skyhook", context -> false);
    }
}
