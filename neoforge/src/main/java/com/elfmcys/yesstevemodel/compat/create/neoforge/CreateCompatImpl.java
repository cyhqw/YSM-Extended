package com.elfmcys.yesstevemodel.compat.create.neoforge;

import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import net.minecraft.world.entity.player.Player;
import net.neoforged.fml.ModList;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import com.elfmcys.yesstevemodel.compat.create.CreateClient;

/** Preserves the 1.20.1 Forge skyhook behavior on NeoForge. */
public final class CreateCompatImpl {

    private static final DefaultArtifactVersion MINIMUM_VERSION = new DefaultArtifactVersion("6.0.0");

    private CreateCompatImpl() {
    }

    public static boolean isLoaded() {
        return ModList.get().getModContainerById("create")
                .map(mod -> mod.getModInfo().getVersion().compareTo(MINIMUM_VERSION) >= 0)
                .orElse(false);
    }

    public static boolean isPlayerOnCreateContraption(Player player) {
        return isLoaded() && CreateClient.hanging(player);
    }

    public static void registerCreateFunctions(CtrlBinding binding) {
        if (isLoaded()) {
            CreateClient.register(binding);
        } else {
            binding.playerEntityVar("create_hanging_skyhook", context -> false);
        }
    }
}
