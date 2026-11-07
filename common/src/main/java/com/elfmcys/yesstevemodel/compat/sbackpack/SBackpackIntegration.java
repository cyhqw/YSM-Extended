package com.elfmcys.yesstevemodel.compat.sbackpack;

import com.elfmcys.yesstevemodel.client.animation.molang.CtrlBinding;
import com.elfmcys.yesstevemodel.client.renderer.RendererManager;
import com.elfmcys.yesstevemodel.config.GeneralConfig;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.apache.commons.lang3.tuple.Pair;
import com.elfmcys.yesstevemodel.compat.equipment.EquipmentReflection;
import com.elfmcys.yesstevemodel.compat.equipment.VisibleEquipment;

import java.lang.reflect.Method;
import java.util.Optional;

public final class SBackpackIntegration {
    private static final Class<?> BACKPACK = EquipmentReflection.optionalClass("net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackItem");
    private static final Api API = Api.find();

    private SBackpackIntegration() {
    }

    public static boolean isLoaded() {
        return BACKPACK != null && enabled();
    }

    private static boolean enabled() {
        return GeneralConfig.SOPHISTICATEDBACKPACK != null && GeneralConfig.SOPHISTICATEDBACKPACK.get();
    }

    public static void setupRenderLayers() {
        // The layer checks the config each render, so toggling it does not require reloading resources.
        if (BACKPACK != null) {
            RendererManager.getPlayerRenderer().addLayerRenderer(new SophisticatedBackpackLayer());
        }
    }

    public static Optional<Pair<String, String>> getInCompatibleInfo() {
        return BACKPACK != null && API == null ? Optional.of(Pair.of("Sophisticated Backpacks", "26.2 inventory API unavailable")) : Optional.empty();
    }

    public static void registerControllerFunctions(CtrlBinding binding) {
        binding.livingEntityVar("has_sophisticated_backpack", context -> !getBackpackItem(context.entity()).isEmpty());
    }

    public static ItemStack getBackpackItem(LivingEntity entity) {
        if (!isLoaded() || !VisibleEquipment.canRead(entity)) return ItemStack.EMPTY;
        ItemStack equipped = VisibleEquipment.find(entity, null, stack -> BACKPACK.isInstance(stack.getItem()));
        if (!equipped.isEmpty()) return equipped;
        if (API != null && entity instanceof Player player) {
            try {
                Object info = ((Optional<?>) API.rendered.invoke(API.provider.invoke(null), player, false)).orElse(null);
                return info == null ? ItemStack.EMPTY : (ItemStack) API.backpack.invoke(info);
            } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                EquipmentReflection.report("Sophisticated Backpacks inventory", error);
            }
        }
        return ItemStack.EMPTY;
    }

    private record Api(Method provider, Method rendered, Method backpack) {
        static Api find() {
            if (BACKPACK == null) return null;
            try {
                Class<?> provider = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.util.PlayerInventoryProvider");
                Class<?> info = Class.forName("net.p3pp3rf1y.sophisticatedbackpacks.util.PlayerInventoryProvider$RenderInfo");
                return new Api(provider.getMethod("get"), provider.getMethod("getBackpackFromRendered", Player.class, boolean.class),
                        info.getMethod("getBackpack"));
            } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                EquipmentReflection.report("Sophisticated Backpacks inventory API", error);
                return null;
            }
        }
    }
}
