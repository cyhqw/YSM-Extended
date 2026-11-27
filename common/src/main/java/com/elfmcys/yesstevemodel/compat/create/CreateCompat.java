package com.elfmcys.yesstevemodel.compat.create;

import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import com.elfmcys.yesstevemodel.compat.CompatPolicy;
import dev.architectury.injectables.annotations.ExpectPlatform;
import net.minecraft.world.entity.player.Player;

public final class CreateCompat {

    private CreateCompat() {
    }

    @ExpectPlatform
    public static boolean isLoaded() {
        return CompatPolicy.CREATE;
    }

    @ExpectPlatform
    public static boolean isPlayerOnCreateContraption(Player player) {
        return false;
    }

    @ExpectPlatform
    public static void registerCreateFunctions(CtrlBinding binding) {
        binding.playerEntityVar("create_hanging_skyhook", context -> false);
    }
}
