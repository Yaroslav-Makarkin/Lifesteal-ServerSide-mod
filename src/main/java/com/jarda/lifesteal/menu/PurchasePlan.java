package com.jarda.lifesteal.menu;

import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

final class PurchasePlan {
    private final ItemStack[] storage;
    private final ItemStack offhand;

    private PurchasePlan(ItemStack[] storage, ItemStack offhand) {
        this.storage = storage;
        this.offhand = offhand;
    }

    static PurchasePlan create(ItemStack[] currentStorage, ItemStack currentOffhand, int price, List<ItemStack> rewards) {
        if (currentStorage.length != 36 || price < 0) return null;

        ItemStack[] storage = copy(currentStorage);
        ItemStack offhand = currentOffhand.copy();
        int remaining = remove(storage, offhand, Items.DIAMOND_ORE, price);
        remaining = remove(storage, offhand, Items.DEEPSLATE_DIAMOND_ORE, remaining);
        if (remaining != 0) return null;

        for (ItemStack reward : rewards) {
            if (!insert(storage, reward.copy())) return null;
        }
        return new PurchasePlan(storage, offhand);
    }

    void apply(Inventory inventory) {
        for (int i = 0; i < storage.length; i++) inventory.setItem(i, storage[i]);
        inventory.setItem(Inventory.SLOT_OFFHAND, offhand);
    }

    ItemStack[] storageResult() {
        return copy(storage);
    }

    private static int remove(ItemStack[] storage, ItemStack offhand, net.minecraft.world.item.Item item, int amount) {
        for (ItemStack stack : storage) {
            if (amount == 0) break;
            if (stack.is(item)) {
                int removed = Math.min(amount, stack.getCount());
                stack.shrink(removed);
                amount -= removed;
            }
        }
        if (amount > 0 && offhand.is(item)) {
            int removed = Math.min(amount, offhand.getCount());
            offhand.shrink(removed);
            amount -= removed;
        }
        return amount;
    }

    private static boolean insert(ItemStack[] storage, ItemStack reward) {
        for (ItemStack stack : storage) {
            if (!reward.isEmpty() && ItemStack.isSameItemSameComponents(stack, reward)) {
                int moved = Math.min(reward.getCount(), stack.getMaxStackSize() - stack.getCount());
                stack.grow(moved);
                reward.shrink(moved);
            }
        }
        for (int i = 0; i < storage.length && !reward.isEmpty(); i++) {
            if (storage[i].isEmpty()) {
                int moved = Math.min(reward.getCount(), reward.getMaxStackSize());
                storage[i] = reward.copyWithCount(moved);
                reward.shrink(moved);
            }
        }
        return reward.isEmpty();
    }

    private static ItemStack[] copy(ItemStack[] items) {
        ItemStack[] result = new ItemStack[items.length];
        for (int i = 0; i < items.length; i++) result[i] = items[i].copy();
        return result;
    }
}
