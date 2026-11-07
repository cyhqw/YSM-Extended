package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.client.animation.condition.ConditionHold;
import com.elfmcys.yesstevemodel.client.animation.condition.ConditionSwing;
import com.elfmcys.yesstevemodel.client.animation.condition.ConditionUse;
import com.elfmcys.yesstevemodel.client.animation.condition.ModelItemTags;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ModelItemTagsTest {
    @BeforeAll
    static void bootstrapWithoutServerDataTags() {
        MinecraftTestBootstrap.initialize();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("builtInCategories")
    void builtInModelCategoriesWorkWithoutMutatingMinecraftTags(String category, Item item) {
        TagKey<Item> tag = tag("yes_steve_model:" + category);
        ItemStack stack = new ItemStack(item);
        assertFalse(stack.is(tag), "The fixture must have no server-provided YSM category");

        assertTrue(ModelItemTags.matches(stack, tag));

        assertFalse(stack.is(tag), "The fallback is a model query, not a Minecraft tag mutation");
        assertFalse(ModelItemTags.matches(ItemStack.EMPTY, tag));
    }

    static Stream<Arguments> builtInCategories() {
        return Stream.of(
                Arguments.of("axes", Items.DIAMOND_AXE), Arguments.of("hoes", Items.WOODEN_HOE),
                Arguments.of("pickaxes", Items.STONE_PICKAXE), Arguments.of("shovels", Items.IRON_SHOVEL),
                Arguments.of("swords", Items.NETHERITE_SWORD), Arguments.of("bows", Items.BOW),
                Arguments.of("crossbows", Items.CROSSBOW), Arguments.of("fishing_rods", Items.FISHING_ROD),
                Arguments.of("shields", Items.SHIELD), Arguments.of("tridents", Items.TRIDENT),
                Arguments.of("throwable_potion", Items.SPLASH_POTION),
                Arguments.of("throwable_potion", Items.LINGERING_POTION));
    }

    @Test
    void unknownAndExternalTagsDoNotAcquireGuessedMembers() {
        ItemStack bow = new ItemStack(Items.BOW);
        for (String id : new String[]{"example:bows", "minecraft:bows", "forge:tools/bows",
                "c:tools/bow", "yes_steve_model:custom_bows", "yes_steve_model:slashblade"}) {
            assertFalse(bow.is(tag(id)));
            assertFalse(ModelItemTags.matches(bow, tag(id)), id);
        }
        assertFalse(ModelItemTags.matches(new ItemStack(Items.CROSSBOW), tag("yes_steve_model:bows")));
        assertFalse(ModelItemTags.matches(new ItemStack(Items.POTION), tag("yes_steve_model:throwable_potion")));
    }

    @Test
    void existingServerTagMembersRemainAcceptedForAnyNamespace() {
        ItemStack custom = mock(ItemStack.class);
        TagKey<Item> external = tag("example:custom_weapon");
        TagKey<Item> ysm = tag("yes_steve_model:bows");
        when(custom.is(external)).thenReturn(true);
        when(custom.is(ysm)).thenReturn(true);

        assertTrue(ModelItemTags.matches(custom, external));
        assertTrue(ModelItemTags.matches(custom, ysm));
    }

    @Test
    void standardizedCommonTagMembersExtendOnlyTheKnownModelCategory() {
        ItemStack custom = mock(ItemStack.class);
        when(custom.getItem()).thenReturn(Items.STICK);
        when(custom.is(tag("c:tools/bow"))).thenReturn(true);

        assertTrue(ModelItemTags.matches(custom, tag("yes_steve_model:bows")));
        assertFalse(ModelItemTags.matches(custom, tag("yes_steve_model:crossbows")));
        assertFalse(ModelItemTags.matches(custom, tag("example:bows")));
    }

    @Test
    void nativeToolComponentsReplaceRemovedSwordAndPickaxeClasses() {
        ItemStack custom = new ItemStack(Items.STICK);
        assertFalse(ModelItemTags.matches(custom, tag("yes_steve_model:swords")));
        assertFalse(ModelItemTags.matches(custom, tag("yes_steve_model:pickaxes")));

        custom.set(DataComponents.TOOL, new ItemStack(Items.COPPER_SWORD).get(DataComponents.TOOL));
        assertTrue(ModelItemTags.matches(custom, tag("yes_steve_model:swords")));
        assertFalse(ModelItemTags.matches(custom, tag("yes_steve_model:pickaxes")));

        custom.set(DataComponents.TOOL, new ItemStack(Items.COPPER_PICKAXE).get(DataComponents.TOOL));
        assertTrue(ModelItemTags.matches(custom, tag("yes_steve_model:pickaxes")));
        assertFalse(ModelItemTags.matches(custom, tag("yes_steve_model:swords")));
        assertFalse(ModelItemTags.matches(custom, tag("example:pickaxes")));
    }

    @ParameterizedTest
    @EnumSource(InteractionHand.class)
    void namedHoldUseAndSwingConditionsShareTheLocalTagContract(InteractionHand hand) {
        LivingEntity owner = mock(LivingEntity.class);
        when(owner.getItemInHand(hand)).thenReturn(new ItemStack(Items.BOW));
        String handName = hand == InteractionHand.MAIN_HAND ? "mainhand" : "offhand";
        String holdName = "hold_" + handName + "#yes_steve_model:bows";
        String useName = "use_" + handName + "#yes_steve_model:bows";
        String swingName = (hand == InteractionHand.MAIN_HAND ? "swing" : "swing_offhand") + "#yes_steve_model:bows";
        ConditionHold hold = new ConditionHold(hand);
        ConditionUse use = new ConditionUse(hand);
        ConditionSwing swing = new ConditionSwing(hand);
        hold.addTest(holdName);
        use.addTest(useName);
        swing.addTest(swingName);

        assertEquals(holdName, hold.doTest(owner, hand));
        assertEquals(useName, use.doTest(owner, hand));
        assertEquals(swingName, swing.doTest(owner, hand));
    }

    private static TagKey<Item> tag(String id) {
        return TagKey.create(Registries.ITEM, Identifier.parse(id));
    }
}
