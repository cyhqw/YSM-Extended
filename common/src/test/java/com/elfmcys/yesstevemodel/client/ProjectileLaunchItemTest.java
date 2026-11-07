package com.elfmcys.yesstevemodel.client;

import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class ProjectileLaunchItemTest {
    @BeforeAll
    static void initializeMinecraftRegistries() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void vanillaWeaponStackTakesPriorityOverTheOwnersCurrentHands() {
        AbstractArrow arrow = mock(AbstractArrow.class);
        when(arrow.getWeaponItem()).thenReturn(new ItemStack(Items.CROSSBOW));
        LivingEntity owner = owner(new ItemStack(Items.BOW), ItemStack.EMPTY);

        assertEquals("minecraft:crossbow", capture(arrow, owner).itemId());
    }

    @Test
    void activelyUsingAnOffhandBowIdentifiesTheFiringHandWhenBothHandsHoldWeapons() {
        ItemStack bow = new ItemStack(Items.BOW);
        LivingEntity owner = owner(new ItemStack(Items.CROSSBOW), bow);
        when(owner.isUsingItem()).thenReturn(true);
        when(owner.getUseItem()).thenReturn(bow);

        assertEquals("minecraft:bow", capture(mock(AbstractArrow.class), owner).itemId());
    }

    @Test
    void networkSpawnAfterReleaseRecognizesTheOnlyRangedWeaponInTheOffhand() {
        LivingEntity owner = owner(new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.BOW));

        assertEquals("minecraft:bow", capture(mock(AbstractArrow.class), owner).itemId());
    }

    @Test
    void unrelatedItemUseDoesNotReplaceTheLaunchWeapon() {
        ItemStack shield = new ItemStack(Items.SHIELD);
        LivingEntity owner = owner(new ItemStack(Items.BOW), shield);
        when(owner.isUsingItem()).thenReturn(true);
        when(owner.getUseItem()).thenReturn(shield);

        assertEquals("minecraft:bow", capture(mock(AbstractArrow.class), owner).itemId());
    }

    @Test
    void ambiguousHandsPreserveTheExistingMainHandFallback() {
        LivingEntity owner = owner(new ItemStack(Items.CROSSBOW), new ItemStack(Items.BOW));

        assertEquals("minecraft:crossbow", capture(mock(AbstractArrow.class), owner).itemId());
    }

    @Test
    void changingEquipmentOrRefreshingTheOwnerDoesNotChangeAnAlreadyFlyingArrow() {
        AbstractArrow arrow = mock(AbstractArrow.class);
        LivingEntity owner = owner(new ItemStack(Items.BOW), ItemStack.EMPTY);
        ProjectileLaunchItem launch = capture(arrow, owner);
        when(owner.getMainHandItem()).thenReturn(new ItemStack(Items.CROSSBOW));

        launch.capture(arrow, owner);

        assertEquals("minecraft:bow", launch.itemId());
    }

    @Test
    void missingOwnerCanBeResolvedLaterWithoutFreezingAnEmptySnapshot() {
        AbstractArrow arrow = mock(AbstractArrow.class);
        ProjectileLaunchItem launch = capture(arrow, null);
        assertEquals("", launch.itemId());

        launch.capture(arrow, owner(ItemStack.EMPTY, new ItemStack(Items.CROSSBOW)));

        assertEquals("minecraft:crossbow", launch.itemId());
    }

    @Test
    void nonRangedLaunchesKeepTheirExistingItemIdentity() {
        LivingEntity owner = owner(new ItemStack(Items.TRIDENT), ItemStack.EMPTY);

        assertEquals("minecraft:trident", capture(mock(AbstractArrow.class), owner).itemId());
    }

    private static ProjectileLaunchItem capture(AbstractArrow arrow, LivingEntity owner) {
        ProjectileLaunchItem launch = new ProjectileLaunchItem();
        launch.capture(arrow, owner);
        return launch;
    }

    private static LivingEntity owner(ItemStack mainHand, ItemStack offHand) {
        LivingEntity owner = mock(LivingEntity.class);
        when(owner.getMainHandItem()).thenReturn(mainHand);
        when(owner.getOffhandItem()).thenReturn(offHand);
        when(owner.getUseItem()).thenReturn(ItemStack.EMPTY);
        return owner;
    }
}
