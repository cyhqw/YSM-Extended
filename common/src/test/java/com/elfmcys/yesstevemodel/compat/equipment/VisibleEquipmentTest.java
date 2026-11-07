package com.elfmcys.yesstevemodel.compat.equipment;

import com.elfmcys.yesstevemodel.testing.MinecraftTestBootstrap;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import com.elfmcys.yesstevemodel.compat.cosmeticarmorreworked.CosmeticArmorIntegration;
import com.elfmcys.yesstevemodel.compat.curios.CuriosIntegration;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class VisibleEquipmentTest {
    @BeforeAll
    static void bootstrap() {
        MinecraftTestBootstrap.initialize();
    }

    @Test
    void cosmeticSlotReplacesFunctionalEquipment() {
        ItemStack functional = new ItemStack(Items.ELYTRA);
        ItemStack cosmetic = new ItemStack(Items.CARVED_PUMPKIN);
        ItemStack visible = VisibleEquipment.visibleStack(0, true, 1, index -> functional, 1, index -> cosmetic);
        assertSame(cosmetic, visible, "A cosmetic item suppresses the base item even when it is a different item type");
    }

    @Test
    void hiddenSlotNeverFallsBackToEitherInventory() {
        assertSame(ItemStack.EMPTY, VisibleEquipment.visibleStack(0, false, 1,
                index -> fail("Hidden functional item must not be read"), 1,
                index -> fail("Hidden cosmetic item must not be read")));
    }

    @Test
    void missingCosmeticSlotFallsBackWithoutReadingOutOfBounds() {
        ItemStack functional = new ItemStack(Items.ELYTRA);
        assertSame(functional, VisibleEquipment.visibleStack(1, true, 2, index -> functional, 1,
                index -> fail("Slot count may differ while client inventories synchronize")));
        assertSame(ItemStack.EMPTY, VisibleEquipment.visibleStack(2, true, 2,
                index -> fail("Missing functional slot"), 3, index -> new ItemStack(Items.STONE)));
    }

    @Test
    void emptyCosmeticUsesFunctionalEquipment() {
        ItemStack functional = new ItemStack(Items.ELYTRA);
        assertSame(functional, VisibleEquipment.visibleStack(0, true, 1, index -> functional, 1, index -> ItemStack.EMPTY));
    }

    @Test
    void curiosCosmeticRemainsVisibleWhenOnlyTheFunctionalRenderIsDisabled() throws Exception {
        ItemStack cosmetic = new ItemStack(Items.CARVED_PUMPKIN);
        assertSame(cosmetic, VisibleEquipment.curiosStack(0, true, false, 1,
                index -> fail("A hidden functional stack must not be read"), 1, index -> cosmetic));
    }

    @Test
    void curiosFunctionalFallbackRequiresItsRenderToggle() throws Exception {
        ItemStack functional = new ItemStack(Items.ELYTRA);
        assertSame(functional, VisibleEquipment.curiosStack(0, true, true, 1,
                index -> functional, 1, index -> ItemStack.EMPTY));
        assertSame(ItemStack.EMPTY, VisibleEquipment.curiosStack(0, true, false, 1,
                index -> fail("Hidden functional fallback"), 0, index -> fail("Missing cosmetic slot")));
    }

    @Test
    void inactiveCuriosSlotsHideBothInventories() throws Exception {
        assertSame(ItemStack.EMPTY, VisibleEquipment.curiosStack(0, false, true, 1,
                index -> fail("Inactive functional item"), 1, index -> fail("Inactive cosmetic item")));
    }

    @Test
    void trinketsIdsAcceptTheFullSlotOrItsGroupWithoutPrefixCollisions() {
        assertTrue(VisibleEquipment.matchesSlot("head", "head/hat"));
        assertTrue(VisibleEquipment.matchesSlot("hat", "head/hat"));
        assertTrue(VisibleEquipment.matchesSlot("head/hat", "head/hat"));
        assertFalse(VisibleEquipment.matchesSlot("head", "forehead/hat"));
        assertFalse(VisibleEquipment.matchesSlot("ring", "head/hat"));
    }

    @Test
    void optionalIntegrationsDoNotReadServerOrMissingEntities() {
        LivingEntity entity = mock(LivingEntity.class);
        assertTrue(VisibleEquipment.items(null).isEmpty());
        assertTrue(VisibleEquipment.items(entity).isEmpty());
        assertFalse(CuriosIntegration.hasItemInSlot(entity, "head", new ReferenceOpenHashSet<>()));
        assertFalse(CuriosIntegration.hasNoTaggedItemInSlot(entity, "head", List.of()));
        verify(entity, never()).getItemBySlot(any());
    }

    @Test
    void absentCosmeticArmorKeepsVanillaArmorAndElytra() {
        LivingEntity entity = mock(LivingEntity.class);
        ItemStack elytra = new ItemStack(Items.ELYTRA);
        when(entity.getItemBySlot(EquipmentSlot.CHEST)).thenReturn(elytra);
        assertSame(elytra, CosmeticArmorIntegration.getArmorItem(entity, EquipmentSlot.CHEST));
        assertSame(elytra, CosmeticArmorIntegration.getElytraItem(entity));
        ItemStack chestplate = new ItemStack(Items.DIAMOND_CHESTPLATE);
        when(entity.getItemBySlot(EquipmentSlot.CHEST)).thenReturn(chestplate);
        assertTrue(CosmeticArmorIntegration.getElytraItem(entity).isEmpty());
    }
}
