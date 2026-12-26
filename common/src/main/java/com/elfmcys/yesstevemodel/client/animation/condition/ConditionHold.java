package com.elfmcys.yesstevemodel.client.animation.condition;

import com.elfmcys.yesstevemodel.client.renderer.state.PreviewContext;

import com.elfmcys.yesstevemodel.util.EquipmentUtil;
import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import it.unimi.dsi.fastutil.objects.ReferenceArrayList;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import org.apache.commons.lang3.StringUtils;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

public class ConditionHold {

    private static final String EMPTY_MAINHAND = "hold_mainhand:empty";

    private static final String EMPTY_OFFHAND = "hold_offhand:empty";

    private static final String EMPTY = "";

    private final int preSize;

    private final String idPre;

    private final String tagPre;

    private final String extraPre;

    private final ObjectOpenHashSet<Identifier> idTest = new ObjectOpenHashSet<>();

    private final ReferenceArrayList<TagKey<Item>> tagTest = new ReferenceArrayList<>();

    private final ReferenceOpenHashSet<ItemUseAnimation> extraTes = new ReferenceOpenHashSet<>();

    private final ObjectOpenHashSet<String> innerTest = new ObjectOpenHashSet<>();

    private final boolean preferSpear;

    public ConditionHold(InteractionHand hand) {
        this(hand, false);
    }

    public ConditionHold(InteractionHand hand, boolean preferSpear) {
        this.preferSpear = preferSpear;
        if (hand == InteractionHand.MAIN_HAND) {
            this.idPre = "hold_mainhand$";
            this.tagPre = "hold_mainhand#";
            this.extraPre = "hold_mainhand:";
            this.preSize = 14;
        } else {
            this.idPre = "hold_offhand$";
            this.tagPre = "hold_offhand#";
            this.extraPre = "hold_offhand:";
            this.preSize = 13;
        }
    }

    public void addTest(String name) {
        if (name.length() <= this.preSize) {
            return;
        }
        String strSubstring = name.substring(this.preSize);
        if (name.startsWith(this.idPre) && (Identifier.tryParse(strSubstring) != null)) {
            this.idTest.add(Identifier.parse(strSubstring));
        }
        if (name.startsWith(this.tagPre) && (Identifier.tryParse(strSubstring) != null)) {
            this.tagTest.add(TagKey.create(Registries.ITEM, Identifier.parse(strSubstring)));
        }
        if (!name.startsWith(this.extraPre) || strSubstring.equals(ItemUseAnimation.NONE.name().toLowerCase(Locale.US))) {
            return;
        }
        Optional<ItemUseAnimation> optional = EquipmentUtil.getUseAnimByName(strSubstring);
        Objects.requireNonNull(this.extraTes);
        optional.ifPresent(extraTes::add);
        this.innerTest.add(name);
    }

    public boolean usesCustomSpear(LivingEntity entity, InteractionHand hand) {
        return this.preferSpear && PreviewContext.itemInHand(entity, hand).getUseAnimation() == ItemUseAnimation.SPEAR
                && doTest(entity, hand).equals(this.extraPre + "spear");
    }

    public String doTest(LivingEntity entity, InteractionHand hand) {
        if (PreviewContext.itemInHand(entity, hand).isEmpty()) {
            return hand == InteractionHand.MAIN_HAND ? EMPTY_MAINHAND : EMPTY_OFFHAND;
        }
        String result = doIdTest(entity, hand);
        if (result.isEmpty()) {
            result = doTagTest(entity, hand);
            if (result.isEmpty()) {
                return doExtraTest(entity, hand);
            }
            return result;
        }
        return result;
    }

    private String doIdTest(LivingEntity livingEntity, InteractionHand interactionHand) {
        if (this.idTest.isEmpty()) {
            return EMPTY;
        }
        Identifier key = BuiltInRegistries.ITEM.getKey(PreviewContext.itemInHand(livingEntity, interactionHand).getItem());
        if (key != null && this.idTest.contains(key)) {
            return this.idPre + key;
        }
        return EMPTY;
    }

    private String doTagTest(LivingEntity livingEntity, InteractionHand interactionHand) {
        if (this.tagTest.isEmpty()) {
            return EMPTY;
        }
        ItemStack itemInHand = PreviewContext.itemInHand(livingEntity, interactionHand);
        Stream<TagKey<Item>> stream = this.tagTest.stream();
        Objects.requireNonNull(itemInHand);
        return stream.filter(tag -> ModelItemTags.matches(itemInHand, tag)).findFirst().map(tagKey -> this.tagPre + tagKey.location()).orElse("");
    }

    private String doExtraTest(LivingEntity entity, InteractionHand hand) {
        if (this.extraTes.isEmpty() && this.innerTest.isEmpty()) {
            return EMPTY;
        }
        String innerName = InnerClassify.doClassifyTest(this.extraPre, entity, hand);
        if (StringUtils.isNotBlank(innerName) && this.innerTest.contains(innerName)) {
            if (this.preferSpear && innerName.endsWith(":lance")) {
                String spearName = innerName.substring(0, innerName.length() - ":lance".length()) + ":spear";
                if (this.innerTest.contains(spearName)) {
                    return spearName;
                }
            }
            return innerName;
        }
        ItemUseAnimation anim = PreviewContext.itemInHand(entity, hand).getUseAnimation();
        if (this.extraTes.contains(anim)) {
            return this.extraPre + anim.name().toLowerCase(Locale.US);
        }
        return EMPTY;
    }
}
