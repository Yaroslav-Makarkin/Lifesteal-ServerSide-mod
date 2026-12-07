package com.jarda.lifesteal.event;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

/**
 * Luck of the Lava Enchantment.
 * This is a server-side only enchantment that modifies loot probabilities for the Lava Fishing event.
 * Maximum level III.
 * Does not affect vanilla fishing - only works with Lava Fishing event.
 * 
 * The enchantment is stored as custom data on the fishing rod, not as a vanilla registry enchantment.
 * This allows vanilla clients to join without needing the mod installed.
 */
public final class LuckOfTheLavaEnchantment {

    private static final String LUCK_OF_THE_LAVA_KEY = "lifesteal:luck_of_the_lava";
    private static final String LUCK_OF_THE_LAVA_LEVEL_KEY = "lifesteal:luck_of_the_lava_level";

    private LuckOfTheLavaEnchantment() {}

    /**
     * Get the level of Luck of the Lava enchantment on the fishing rod.
     * Reads from custom data tag on the item stack.
     */
    public static int getLevel(ItemStack rod) {
        if (rod.isEmpty()) return 0;
        
        var customData = rod.get(DataComponents.CUSTOM_DATA);
        if (customData == null) return 0;
        
        CompoundTag tag = customData.copyTag();
        if (!tag.contains(LUCK_OF_THE_LAVA_KEY)) return 0;
        
        return tag.getIntOr(LUCK_OF_THE_LAVA_LEVEL_KEY, 0);
    }

    /**
     * Get the level of Luck of the Lava enchantment on the fishing rod.
     * Convenience overload using player's inventory.
     */
    public static int getLevel(net.minecraft.server.level.ServerPlayer player, ItemStack rod) {
        return getLevel(rod);
    }

    /**
     * Get the level of Luck of the Lava enchantment on the fishing rod.
     * Convenience overload using level's registry access.
     */
    public static int getLevel(net.minecraft.world.level.Level level, ItemStack rod) {
        return getLevel(rod);
    }

    /**
     * Set the level of Luck of the Lava enchantment on the fishing rod.
     * Stores in custom data tag on the item stack.
     */
    public static void setLevel(ItemStack rod, int level) {
        if (rod.isEmpty()) return;

        int clampedLevel = Math.max(0, Math.min(3, level));
        
        CompoundTag tag = rod.get(DataComponents.CUSTOM_DATA) == null
                ? new CompoundTag()
                : rod.get(DataComponents.CUSTOM_DATA).copyTag();
        
        if (clampedLevel == 0) {
            // Remove enchantment
            tag.remove(LUCK_OF_THE_LAVA_KEY);
            tag.remove(LUCK_OF_THE_LAVA_LEVEL_KEY);
        } else {
            // Apply enchantment
            tag.putString(LUCK_OF_THE_LAVA_KEY, "true");
            tag.putInt(LUCK_OF_THE_LAVA_LEVEL_KEY, clampedLevel);
        }
        
        rod.set(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
    }

    /**
     * Set the level of Luck of the Lava enchantment on the fishing rod.
     * Convenience overload using player's registry access.
     */
    public static void setLevel(net.minecraft.server.level.ServerPlayer player, ItemStack rod, int level) {
        setLevel(rod, level);
    }

    /**
     * Set the level of Luck of the Lava enchantment on the fishing rod.
     * Convenience overload using level's registry access.
     */
    public static void setLevel(net.minecraft.world.level.Level lvl, ItemStack rod, int lvl2) {
        setLevel(rod, lvl2);
    }

    /**
     * Check if the rod has the Luck of the Lava enchantment.
     */
    public static boolean hasEnchantment(ItemStack rod) {
        return getLevel(rod) > 0;
    }

    /**
     * Check if the rod has the Luck of the Lava enchantment.
     * Convenience overload using player's registry access.
     */
    public static boolean hasEnchantment(net.minecraft.server.level.ServerPlayer player, ItemStack rod) {
        return hasEnchantment(rod);
    }

    /**
     * Get the maximum level of the enchantment.
     */
    public static int getMaxLevel() {
        return 3;
    }

    /**
     * Get the enchantment ID for display/registration purposes.
     */
    public static String getEnchantmentId() {
        return "lifesteal:luck_of_the_lava";
    }

    /**
     * Get the display name for the enchantment.
     */
    public static String getDisplayName() {
        return "Luck of the Lava";
    }

    /**
     * Check if the item is a fishing rod.
     */
    public static boolean isFishingRod(ItemStack stack) {
        return stack.is(Items.FISHING_ROD);
    }

    /**
     * Check if the enchantment can be applied to the item.
     */
    public static boolean canApply(ItemStack stack) {
        return isFishingRod(stack) && getLevel(stack) < getMaxLevel();
    }

    /**
     * Check if the enchantment can be applied to the item.
     * Convenience overload using player's registry access.
     */
    public static boolean canApply(net.minecraft.server.level.ServerPlayer player, ItemStack stack) {
        return canApply(stack);
    }

    /**
     * Get the minimum cost for enchanting at a given level.
     */
    public static int getMinCost(int level) {
        return 15 + (level - 1) * 9;
    }

    /**
     * Get the maximum cost for enchanting at a given level.
     */
    public static int getMaxCost(int level) {
        return getMinCost(level) + 25;
    }
}