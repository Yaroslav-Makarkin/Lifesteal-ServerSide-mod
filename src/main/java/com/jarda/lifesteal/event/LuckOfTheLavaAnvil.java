package com.jarda.lifesteal.event;

import com.jarda.lifesteal.item.LavaFishingItems;
import net.minecraft.world.item.ItemStack;

/**
 * Pure matcher for the vanilla anvil recipes of the Luck of the Lava book:
 * fishing rod + book -> rod with the book level, book + book of the same level -> book of the next level.
 */
public final class LuckOfTheLavaAnvil {
    private LuckOfTheLavaAnvil() {
    }

    /** Result stack, or {@link ItemStack#EMPTY} when the pair is not a valid combination. */
    public static ItemStack anvilResult(ItemStack left, ItemStack right) {
        if (left == null || right == null || left.isEmpty() || right.isEmpty()) {
            return ItemStack.EMPTY;
        }

        ItemStack book = LavaFishingItems.isLuckOfTheLavaBook(left) ? left
                : LavaFishingItems.isLuckOfTheLavaBook(right) ? right : null;
        if (book == null) {
            return ItemStack.EMPTY;
        }
        ItemStack other = book == left ? right : left;

        int bookLevel = LuckOfTheLavaEnchantment.getLevel(book);
        if (bookLevel <= 0 || bookLevel > LuckOfTheLavaEnchantment.getMaxLevel()) {
            return ItemStack.EMPTY;
        }

        // book + fishing rod -> rod carrying the book level
        if (LuckOfTheLavaEnchantment.isFishingRod(other)) {
            if (LuckOfTheLavaEnchantment.getLevel(other) >= bookLevel) {
                return ItemStack.EMPTY;
            }
            ItemStack result = other.copy();
            LuckOfTheLavaEnchantment.setLevel(result, bookLevel);
            return result;
        }

        // book + book of the same level -> book of the next level
        if (LavaFishingItems.isLuckOfTheLavaBook(other)) {
            if (LuckOfTheLavaEnchantment.getLevel(other) != bookLevel) {
                return ItemStack.EMPTY;
            }
            int nextLevel = bookLevel + 1;
            if (nextLevel > LuckOfTheLavaEnchantment.getMaxLevel()) {
                return ItemStack.EMPTY;
            }
            ItemStack result = book.copy();
            result.setCount(1);
            LuckOfTheLavaEnchantment.setLevel(result, nextLevel);
            return result;
        }

        return ItemStack.EMPTY;
    }

    /** Anvil level cost for the produced enchantment level. */
    public static int anvilCost(int level) {
        return LuckOfTheLavaEnchantment.getMaxCost(level);
    }

    /** Level produced for a pair of inputs, or 0 when the pair is not a valid combination. */
    public static int producedLevel(ItemStack left, ItemStack right) {
        ItemStack result = anvilResult(left, right);
        return LuckOfTheLavaEnchantment.getLevel(result);
    }
}