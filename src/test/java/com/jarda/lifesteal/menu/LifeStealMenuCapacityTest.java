package com.jarda.lifesteal.menu;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LifeStealMenuCapacityTest {
    @BeforeAll
    static void initializeItems() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        for (Item item : new Item[]{Items.IRON_INGOT, Items.DIAMOND_ORE, Items.DEEPSLATE_DIAMOND_ORE, Items.STONE, Items.DIRT,
                Items.IRON_HELMET, Items.IRON_CHESTPLATE, Items.IRON_LEGGINGS, Items.IRON_BOOTS,
                Items.DIAMOND_SWORD, Items.GOLDEN_APPLE, Items.ENDER_PEARL}) {
            ((Holder.Reference<Item>) item.builtInRegistryHolder()).bindComponents(DataComponents.COMMON_ITEM_COMPONENTS);
        }
    }

    @Test
    void fullyConsumedMainInventoryPaymentCreatesDeliverySpaceWithoutMutatingInput() {
        ItemStack[] inventory = fullInventory();
        inventory[0] = new ItemStack(Items.DIAMOND_ORE, 1);

        PurchasePlan plan = PurchasePlan.create(inventory, ItemStack.EMPTY, 1, List.of(new ItemStack(Items.STONE, 64)));

        assertNotNull(plan);
        assertEquals(1, inventory[0].getCount());
        assertEquals(Items.STONE, plan.storageResult()[0].getItem());
        assertEquals(64, plan.storageResult()[0].getCount());
    }

    @Test
    void partialPaymentDoesNotCreateSpaceAndFailureLeavesInputUntouched() {
        ItemStack[] inventory = fullInventory();
        inventory[0] = new ItemStack(Items.DIAMOND_ORE, 2);

        assertNull(PurchasePlan.create(inventory, ItemStack.EMPTY, 1, List.of(new ItemStack(Items.STONE))));
        assertEquals(2, inventory[0].getCount());
    }

    @Test
    void offhandPaymentIsAcceptedButNeverCountsAsDeliverySpace() {
        ItemStack[] inventory = fullInventory();
        ItemStack offhand = new ItemStack(Items.DEEPSLATE_DIAMOND_ORE, 1);

        assertNull(PurchasePlan.create(inventory, offhand, 1, List.of(new ItemStack(Items.STONE))));
        assertEquals(1, offhand.getCount());
    }

    @Test
    void exactPaymentAndMultipleDistinctKitItemsFitAfterPayment() {
        ItemStack[] inventory = fullInventory();
        inventory[0] = ItemStack.EMPTY;
        inventory[1] = ItemStack.EMPTY;
        inventory[2] = ItemStack.EMPTY;
        inventory[3] = ItemStack.EMPTY;
        inventory[4] = ItemStack.EMPTY;
        inventory[5] = ItemStack.EMPTY;
        inventory[6] = new ItemStack(Items.DIAMOND_ORE, 1);
        List<ItemStack> kit = List.of(new ItemStack(Items.IRON_HELMET), new ItemStack(Items.IRON_CHESTPLATE),
                new ItemStack(Items.IRON_LEGGINGS), new ItemStack(Items.IRON_BOOTS), new ItemStack(Items.DIAMOND_SWORD),
                new ItemStack(Items.GOLDEN_APPLE), new ItemStack(Items.ENDER_PEARL, 2));

        PurchasePlan plan = PurchasePlan.create(inventory, ItemStack.EMPTY, 1, kit);

        assertNotNull(plan);
        assertEquals(Items.IRON_HELMET, plan.storageResult()[0].getItem());
        assertEquals(Items.ENDER_PEARL, plan.storageResult()[6].getItem());
        assertEquals(Items.IRON_INGOT, plan.storageResult()[7].getItem());
        assertEquals(64, plan.storageResult()[7].getCount());
    }

    @Test
    void matchingPartialStackIsUsedWithinItsStackLimit() {
        ItemStack[] inventory = fullInventory();
        inventory[0] = new ItemStack(Items.STONE, 63);
        assertNotNull(PurchasePlan.create(inventory, ItemStack.EMPTY, 0, List.of(new ItemStack(Items.STONE))));
        assertNull(PurchasePlan.create(inventory, ItemStack.EMPTY, 0, List.of(new ItemStack(Items.STONE, 2))));
    }

    private ItemStack[] fullInventory() {
        ItemStack[] inventory = new ItemStack[36];
        Arrays.fill(inventory, new ItemStack(Items.IRON_INGOT, 64));
        return inventory;
    }
}
