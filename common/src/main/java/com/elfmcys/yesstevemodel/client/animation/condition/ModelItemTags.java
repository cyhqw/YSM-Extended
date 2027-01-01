package com.elfmcys.yesstevemodel.client.animation.condition;

import com.elfmcys.yesstevemodel.YesSteveModel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.level.block.Block;

/** Local item categories for model expressions; does not modify Minecraft's item tags. */
public final class ModelItemTags {
    private static final TagKey<Item> COMMON_BOWS = common("tools/bow");
    private static final TagKey<Item> COMMON_CROSSBOWS = common("tools/crossbow");
    private static final TagKey<Item> COMMON_FISHING_RODS = common("tools/fishing_rod");
    private static final TagKey<Item> COMMON_SHIELDS = common("tools/shield");
    private static final TagKey<Item> COMMON_SPEARS = common("tools/spear");

    private ModelItemTags() {}

    public static boolean matches(ItemStack stack, TagKey<Item> tag) {
        if (stack.is(tag)) return true;
        if (stack.isEmpty() || !YesSteveModel.MOD_ID.equals(tag.location().getNamespace())) return false;

        // A vanilla server does not send YSM's data tags. Keep the built-in model categories
        // available on this client, while accepting any extra members supplied by real tags.
        // Unknown YSM categories and every external namespace retain normal tag semantics.
        Item item = stack.getItem();
        return switch (tag.location().getPath()) {
            case "axes" -> item instanceof AxeItem || stack.is(ItemTags.AXES);
            case "hoes" -> item instanceof HoeItem || stack.is(ItemTags.HOES);
            case "pickaxes" -> item instanceof PickaxeItem || stack.is(ItemTags.PICKAXES)
                    || hasToolRule(stack, BlockTags.MINEABLE_WITH_PICKAXE);
            case "shovels" -> item instanceof ShovelItem || stack.is(ItemTags.SHOVELS);
            case "swords" -> item instanceof SwordItem || stack.is(ItemTags.SWORDS)
                    || hasToolRule(stack, BlockTags.SWORD_EFFICIENT);
            case "bows" -> item instanceof BowItem || stack.is(COMMON_BOWS);
            case "crossbows" -> item instanceof CrossbowItem || stack.is(COMMON_CROSSBOWS);
            case "fishing_rods" -> item instanceof FishingRodItem || stack.is(COMMON_FISHING_RODS);
            case "shields" -> item instanceof ShieldItem || stack.is(COMMON_SHIELDS);
            case "tridents" -> item instanceof TridentItem || stack.is(COMMON_SPEARS);
            case "throwable_potion" -> item instanceof ThrowablePotionItem;
            default -> false;
        };
    }

    private static boolean hasToolRule(ItemStack stack, TagKey<Block> blocks) {
        // A component-defined tool can use the vanilla rules on a plain Item in 1.21.1 too.
        Tool tool = stack.get(DataComponents.TOOL);
        return tool != null && tool.rules().stream().anyMatch(rule -> rule.blocks().unwrapKey().filter(blocks::equals).isPresent());
    }

    private static TagKey<Item> common(String path) {
        return TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("c", path));
    }
}
