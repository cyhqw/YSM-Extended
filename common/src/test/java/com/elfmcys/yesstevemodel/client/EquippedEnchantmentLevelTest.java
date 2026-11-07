package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.client.animation.molang.YSMBinding;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.MolangParser;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.context.AnimationContext;
import com.elfmcys.yesstevemodel.geckolib3.core.molang.value.IValue;
import com.elfmcys.yesstevemodel.molang.runtime.ExpressionEvaluator;
import com.elfmcys.yesstevemodel.molang.runtime.binding.ValueConversions;
import com.mojang.serialization.Lifecycle;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.RegistrationInfo;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import com.elfmcys.yesstevemodel.compat.curios.CuriosCompat;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Real registry holders, item enchantment components and Molang; no private model assets. */
class EquippedEnchantmentLevelTest {
    private static final Identifier LEGACY_SWEEPING = Identifier.parse("minecraft:sweeping");
    private static final Identifier CUSTOM_SWEEPING = Identifier.parse("example:sweeping");
    private static HolderLookup.RegistryLookup<Enchantment> vanilla;
    private static Registry<Enchantment> registry;
    private MolangParser parser;
    private LivingEntity owner;
    private ExpressionEvaluator<AnimationContext<LivingEntity>> evaluator;
    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);

    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
        vanilla = VanillaRegistries.createLookup().lookupOrThrow(Registries.ENCHANTMENT);
        registry = registryWithExtra(null);
        assertTrue(registry.get(LEGACY_SWEEPING).isEmpty());
        assertTrue(registry.get(Enchantments.SWEEPING_EDGE).isPresent());
    }

    @BeforeEach
    void context() {
        // Common JUnit has no loader transformer for optional Curios registration.
        try (var ignored = mockStatic(CuriosCompat.class)) {
            parser = new MolangParser(Map.of("ysm", YSMBinding.INSTANCE.initialize()));
        }
        owner = mock(LivingEntity.class);
        useRegistry(registry);
        when(owner.getItemBySlot(any())).thenAnswer(call ->
                equipment.getOrDefault(call.getArgument(0), ItemStack.EMPTY));
        evaluator = ExpressionEvaluator.evaluator(new AnimationContext<>(owner, null, null, null));
    }

    @ParameterizedTest
    @EnumSource(value = EquipmentSlot.class, names = {"MAINHAND", "OFFHAND"})
    void oldAndNewIdsReadTheEquippedHandsActualLevel(EquipmentSlot slot) throws Exception {
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.enchant(registry.getOrThrow(Enchantments.SWEEPING_EDGE), 3);
        equipment.put(slot, sword);
        assertEquals(3, level(query(slot, "minecraft:sweeping")));
        assertEquals(3, level(query(slot, "minecraft:sweeping_edge")));
        assertEquals(3, level(query(slot, "sweeping")), "Unqualified IDs default to minecraft");
        EquipmentSlot other = slot == EquipmentSlot.MAINHAND ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND;
        assertEquals(0, level(query(other, "minecraft:sweeping")));
        assertTrue(registry.get(LEGACY_SWEEPING).isEmpty(), "Query must not mutate the registry");
    }

    @ParameterizedTest
    @EnumSource(value = EquipmentSlot.class, names = {"MAINHAND", "OFFHAND"})
    void modelGateCrossesElevenOnlyWithTheFullEnchantmentSet(EquipmentSlot slot) throws Exception {
        String legacy = query(slot, "minecraft:sweeping", "minecraft:sharpness", "minecraft:unbreaking", "minecraft:mending");
        String modern = legacy.replace("minecraft:sweeping'", "minecraft:sweeping_edge'");
        IValue low = parser.parseExpressionUnsafe(legacy + "<=11", false);
        IValue high = parser.parseExpressionUnsafe(legacy + ">11", false);
        // Reuse parsed conditions across equipment changes, as a running model does.
        for (int sweeping : new int[]{0, 2, 3, 2}) {
            ItemStack sword = fullSword(registry);
            // ItemStack.enchant only upgrades, so explicitly replace/remove the component level.
            EnchantmentHelper.updateEnchantments(sword, mutable ->
                    mutable.set(registry.getOrThrow(Enchantments.SWEEPING_EDGE), sweeping));
            equipment.put(slot, sword);
            assertEquals(9 + sweeping, level(legacy));
            assertEquals(9 + sweeping, level(modern));
            assertEquals(sweeping < 3, ValueConversions.asBoolean(low.evalUnsafe(evaluator)));
            assertEquals(sweeping == 3, ValueConversions.asBoolean(high.evalUnsafe(evaluator)));
        }
    }

    @Test
    void sumsEachRequestedEnchantmentRatherThanRepeatingTheFirst() throws Exception {
        equipment.put(EquipmentSlot.MAINHAND, fullSword(registry));
        assertEquals(9, level(query(EquipmentSlot.MAINHAND, "minecraft:sharpness", "minecraft:unbreaking", "minecraft:mending")));
        assertEquals(12, level(query(EquipmentSlot.MAINHAND, "minecraft:mending", "minecraft:sweeping", "minecraft:sharpness", "minecraft:unbreaking")));
    }

    @Test
    void emptyAndUnenchantedItemsStillReturnZero() throws Exception {
        String query = query(EquipmentSlot.MAINHAND, "minecraft:sweeping", "minecraft:sharpness");
        assertEquals(0, level(query));
        equipment.put(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        assertEquals(0, level(query));
    }

    @Test
    void unknownIdsAndOtherNamespacesDoNotBecomeVanillaSweeping() throws Exception {
        equipment.put(EquipmentSlot.MAINHAND, fullSword(registry));
        assertEquals(0, level(query(EquipmentSlot.MAINHAND, "example:sweeping", "minecraft:unknown_enchantment")));
        assertEquals(5, level(query(EquipmentSlot.MAINHAND, "example:sweeping", "minecraft:sharpness")));
    }

    @Test
    void registeredCustomNamespaceIsReadWithoutAliasing() throws Exception {
        Registry<Enchantment> custom = registryWithExtra(CUSTOM_SWEEPING);
        useRegistry(custom);
        ItemStack sword = fullSword(custom);
        sword.enchant(custom.get(CUSTOM_SWEEPING).orElseThrow(), 2);
        equipment.put(EquipmentSlot.MAINHAND, sword);
        assertEquals(2, level(query(EquipmentSlot.MAINHAND, "example:sweeping")));
        assertEquals(3, level(query(EquipmentSlot.MAINHAND, "minecraft:sweeping")));
    }

    @Test
    void anActuallyRegisteredLegacyIdTakesPriorityEvenWhenNotOnTheItem() throws Exception {
        Registry<Enchantment> custom = registryWithExtra(LEGACY_SWEEPING);
        useRegistry(custom);
        ItemStack sword = fullSword(custom);
        equipment.put(EquipmentSlot.MAINHAND, sword);
        String query = query(EquipmentSlot.MAINHAND, "minecraft:sweeping");
        assertEquals(0, level(query), "Do not fall back merely because the item lacks the registered old enchantment");
        sword.enchant(custom.get(LEGACY_SWEEPING).orElseThrow(), 1);
        assertEquals(1, level(query));
        assertEquals(3, level(query(EquipmentSlot.MAINHAND, "minecraft:sweeping_edge")));
    }

    @Test
    void parsedLegacyQueryUsesTheCurrentWorldRegistry() throws Exception {
        IValue query = parser.parseExpressionUnsafe(query(EquipmentSlot.MAINHAND, "minecraft:sweeping"), false);
        equipment.put(EquipmentSlot.MAINHAND, fullSword(registry));
        assertEquals(3, ValueConversions.asInt(query.evalUnsafe(evaluator)));
        Registry<Enchantment> custom = registryWithExtra(LEGACY_SWEEPING);
        useRegistry(custom);
        ItemStack sword = fullSword(custom);
        sword.enchant(custom.get(LEGACY_SWEEPING).orElseThrow(), 1);
        equipment.put(EquipmentSlot.MAINHAND, sword);
        assertEquals(1, ValueConversions.asInt(query.evalUnsafe(evaluator)));
        useRegistry(registry);
        equipment.put(EquipmentSlot.MAINHAND, fullSword(registry));
        assertEquals(3, ValueConversions.asInt(query.evalUnsafe(evaluator)));
    }

    @Test
    void absentFallbackTargetReturnsZero() throws Exception {
        Registry<Enchantment> empty = new MappedRegistry<Enchantment>(Registries.ENCHANTMENT, Lifecycle.stable()).freeze();
        useRegistry(empty);
        equipment.put(EquipmentSlot.MAINHAND, new ItemStack(Items.DIAMOND_SWORD));
        assertEquals(0, level(query(EquipmentSlot.MAINHAND, "minecraft:sweeping")));
    }

    private void useRegistry(Registry<Enchantment> value) {
        when(owner.registryAccess()).thenReturn(new RegistryAccess.ImmutableRegistryAccess(List.of(value)));
    }

    private int level(String expression) throws Exception {
        return ValueConversions.asInt(parser.parseExpressionUnsafe(expression, false).evalUnsafe(evaluator));
    }

    private static String query(EquipmentSlot slot, String... ids) {
        String hand = slot == EquipmentSlot.MAINHAND ? "mainhand" : "offhand";
        return "ysm.equipped_enchantment_level('" + hand + "','" + String.join("','", ids) + "')";
    }

    private static ItemStack fullSword(Registry<Enchantment> source) {
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        for (var key : List.of(Enchantments.SWEEPING_EDGE, Enchantments.SHARPNESS, Enchantments.UNBREAKING, Enchantments.MENDING)) {
            var holder = source.getOrThrow(key);
            sword.enchant(holder, holder.value().getMaxLevel());
        }
        return sword;
    }

    private static Registry<Enchantment> registryWithExtra(Identifier extra) {
        var result = new MappedRegistry<Enchantment>(Registries.ENCHANTMENT, Lifecycle.stable());
        vanilla.listElements().forEach(h -> result.register(h.key(), h.value(), RegistrationInfo.BUILT_IN));
        if (extra != null) {
            // Only the extra enchantment's definition is a stub; registry holders/components are real.
            result.register(ResourceKey.create(Registries.ENCHANTMENT, extra), mock(Enchantment.class), RegistrationInfo.BUILT_IN);
        }
        return result.freeze();
    }
}
