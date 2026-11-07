package com.elfmcys.yesstevemodel.compat.equipment;

import com.elfmcys.yesstevemodel.client.entity.PlayerPreviewEntity;
import net.minecraft.world.Container;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import com.elfmcys.yesstevemodel.compat.cosmeticarmorreworked.CosmeticArmorIntegration;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntFunction;
import java.util.function.Predicate;

/** Read-only client view. Cosmetic stacks replace functional stacks, including for MoLang. */
public final class VisibleEquipment {
    private static final CuriosApi CURIOS = CuriosApi.find();
    private static final AccessoriesApi ACCESSORIES = AccessoriesApi.find();
    private static final TrinketsApi TRINKETS = TrinketsApi.find();

    public record Entry(String source, String slot, int index, ItemStack stack) {
    }

    private VisibleEquipment() {
    }

    public static boolean isLoaded() {
        return CURIOS != null || ACCESSORIES != null || TRINKETS != null;
    }

    public static boolean isAccessoriesLoaded() {
        return ACCESSORIES != null;
    }

    public static boolean canRead(LivingEntity entity) {
        return entity != null && entity.level() != null && entity.level().isClientSide()
                && !(entity instanceof Player player && PlayerPreviewEntity.isPreviewPlayer(player));
    }

    public static List<Entry> items(LivingEntity entity) {
        if (!canRead(entity)) return List.of();
        List<Entry> entries = new ArrayList<>();
        if (CURIOS != null) CURIOS.read(entity, entries);
        if (ACCESSORIES != null) ACCESSORIES.read(entity, entries);
        if (TRINKETS != null) TRINKETS.read(entity, entries);
        entries.removeIf(entry -> CosmeticArmorIntegration.isHidden(entity, entry.source(), entry.slot() + "#" + entry.index()));
        return entries;
    }

    public static ItemStack find(LivingEntity entity, String slot, Predicate<ItemStack> predicate) {
        for (Entry entry : items(entity)) {
            // Trinkets identifies slots as group/name; both its full ID and either component are useful.
            if (matchesSlot(slot, entry.slot()) && predicate.test(entry.stack())) return entry.stack();
        }
        return ItemStack.EMPTY;
    }

    static boolean matchesSlot(String requested, String actual) {
        if (requested == null || requested.equals(actual)) return true;
        int slash = actual.indexOf('/');
        return slash >= 0 && (requested.equals(actual.substring(0, slash)) || requested.equals(actual.substring(slash + 1)));
    }

    /** Shared visibility rule, also used by tests without constructing a game world. */
    static ItemStack visibleStack(int slot, boolean visible, int baseSize, IntFunction<ItemStack> base,
                                  int cosmeticSize, IntFunction<ItemStack> cosmetics) {
        if (!visible || slot < 0 || slot >= baseSize) return ItemStack.EMPTY;
        ItemStack cosmetic = slot < cosmeticSize ? cosmetics.apply(slot) : ItemStack.EMPTY;
        return cosmetic.isEmpty() ? base.apply(slot) : cosmetic;
    }

    /** Curios 16 renders cosmetic slots independently of the functional item's render toggle. */
    static ItemStack curiosStack(int slot, boolean active, boolean renderFunctional, int baseSize,
                                StackLookup base, int cosmeticSize, StackLookup cosmetics) throws ReflectiveOperationException {
        if (!active || slot < 0 || slot >= baseSize) return ItemStack.EMPTY;
        ItemStack cosmetic = slot < cosmeticSize ? cosmetics.get(slot) : ItemStack.EMPTY;
        if (!cosmetic.isEmpty()) return cosmetic;
        return renderFunctional ? base.get(slot) : ItemStack.EMPTY;
    }

    @FunctionalInterface
    interface StackLookup {
        ItemStack get(int slot) throws ReflectiveOperationException;
    }

    private record CuriosApi(Method inventory, Method containers, Method stacks, Method cosmetics, Method hasCosmetic,
                             Method renders, Method active, Method size, Method item) {
        static CuriosApi find() {
            Class<?> api = EquipmentReflection.optionalClass("top.theillusivec4.curios.api.CuriosApi");
            if (api == null) return null;
            try {
                Class<?> handler = Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler");
                Class<?> slots = Class.forName("top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler");
                Class<?> items = Class.forName("top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler");
                return new CuriosApi(api.getMethod("getCuriosInventory", LivingEntity.class), handler.getMethod("getCurios"),
                        slots.getMethod("getStacks"), slots.getMethod("getCosmeticStacks"), slots.getMethod("hasCosmetic"), slots.getMethod("getRenders"),
                        slots.getMethod("getActiveStates"), items.getMethod("getSlots"), items.getMethod("getStackInSlot", int.class));
            } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                EquipmentReflection.report("Curios 16 / Minecraft 26.2 API", error);
                return null;
            }
        }

        void read(LivingEntity entity, List<Entry> out) {
            try {
                Object handler = ((Optional<?>) inventory.invoke(null, entity)).orElse(null);
                if (handler == null) return;
                for (var entry : ((Map<?, ?>) containers.invoke(handler)).entrySet()) {
                    Object slot = entry.getValue();
                    Object base = stacks.invoke(slot), cosmetic = cosmetics.invoke(slot);
                    List<?> render = (List<?>) renders.invoke(slot), enabled = (List<?>) active.invoke(slot);
                    int count = (int) size.invoke(base), cosmeticCount = (boolean) hasCosmetic.invoke(slot) ? (int) size.invoke(cosmetic) : 0;
                    for (int i = 0; i < count; i++) {
                        ItemStack stack = curiosStack(i, i >= enabled.size() || Boolean.TRUE.equals(enabled.get(i)),
                                i < render.size() && Boolean.TRUE.equals(render.get(i)), count,
                                index -> (ItemStack) item.invoke(base, index), cosmeticCount,
                                index -> (ItemStack) item.invoke(cosmetic, index));
                        if (!stack.isEmpty()) out.add(new Entry("curios", entry.getKey().toString(), i, stack));
                    }
                }
            } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                EquipmentReflection.report("Curios inventory", error);
            }
        }
    }

    private record AccessoriesApi(Method capability, Method containers, Method stacks, Method cosmetics, Method shouldRender) {
        static AccessoriesApi find() {
            Class<?> api = EquipmentReflection.optionalClass("io.wispforest.accessories.api.AccessoriesCapability");
            if (api == null) return null;
            try {
                Class<?> slot = Class.forName("io.wispforest.accessories.api.AccessoriesContainer");
                return new AccessoriesApi(api.getMethod("get", LivingEntity.class), api.getMethod("getContainers"),
                        slot.getMethod("getAccessories"), slot.getMethod("getCosmeticAccessories"), slot.getMethod("shouldRender", int.class));
            } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                EquipmentReflection.report("Accessories 1.1 API", error);
                return null;
            }
        }

        void read(LivingEntity entity, List<Entry> out) {
            try {
                Object handler = capability.invoke(null, entity);
                if (handler == null) return;
                for (var entry : ((Map<?, ?>) containers.invoke(handler)).entrySet()) {
                    Object slot = entry.getValue();
                    // Container calls are remapped by Loom; reflective getItem/getContainerSize would fail on Fabric.
                    Container base = (Container) stacks.invoke(slot), cosmetic = (Container) cosmetics.invoke(slot);
                    for (int i = 0; i < base.getContainerSize(); i++) {
                        ItemStack stack = visibleStack(i, (boolean) shouldRender.invoke(slot, i), base.getContainerSize(),
                                base::getItem, cosmetic.getContainerSize(), cosmetic::getItem);
                        if (!stack.isEmpty()) out.add(new Entry("accessories", entry.getKey().toString(), i, stack));
                    }
                }
            } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                EquipmentReflection.report("Accessories inventory", error);
            }
        }
    }

    private record TrinketsApi(Method component, Method inventory) {
        static TrinketsApi find() {
            Class<?> api = EquipmentReflection.optionalClass("dev.emi.trinkets.api.TrinketsApi");
            if (api == null) return null;
            try {
                return new TrinketsApi(api.getMethod("getTrinketComponent", LivingEntity.class),
                        Class.forName("dev.emi.trinkets.api.TrinketComponent").getMethod("getInventory"));
            } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                EquipmentReflection.report("Trinkets 3.10 API", error);
                return null;
            }
        }

        void read(LivingEntity entity, List<Entry> out) {
            try {
                Object handler = ((Optional<?>) component.invoke(null, entity)).orElse(null);
                if (handler == null) return;
                for (var group : ((Map<?, ?>) inventory.invoke(handler)).entrySet()) {
                    for (var slot : ((Map<?, ?>) group.getValue()).entrySet()) {
                        Container items = (Container) slot.getValue();
                        for (int i = 0; i < items.getContainerSize(); i++) {
                            ItemStack stack = items.getItem(i);
                            if (!stack.isEmpty()) out.add(new Entry("trinkets", group.getKey() + "/" + slot.getKey(), i, stack));
                        }
                    }
                }
            } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                EquipmentReflection.report("Trinkets inventory", error);
            }
        }
    }
}
