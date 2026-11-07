package com.elfmcys.yesstevemodel.compat.create;

import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import net.minecraft.world.entity.player.Player;
import java.util.Set;
import static com.elfmcys.yesstevemodel.compat.reflect.OptionalClientAccess.*;

/** Create 6.0.10's client skyhook renderer already owns the synchronized hanging-player set. */
public final class CreateClient {
    private static final String RENDERER = "com.simibubi.create.foundation.render.PlayerSkyhookRenderer";
    private CreateClient() {}
    public static boolean isLoaded() { return type(RENDERER) != null; }
    public static boolean hanging(Player player) {
        Object players = field(type(RENDERER), "hangingPlayers");
        return player != null && players instanceof Set<?> set && set.contains(player.getUUID());
    }

    public static void register(CtrlBinding binding) {
        binding.playerEntityVar("create_hanging_skyhook", context -> hanging(context.entity()));
    }
}
