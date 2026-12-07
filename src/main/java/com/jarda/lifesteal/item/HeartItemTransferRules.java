package com.jarda.lifesteal.item;

import net.minecraft.world.item.ItemStack;

public final class HeartItemTransferRules {
    private HeartItemTransferRules() {}

    public static boolean mayEnterSlot(ItemStack stack, boolean playerInventory) {
        return mayEnterContainer(stack) || playerInventory;
    }

    public static boolean mayEnterHopper(ItemStack stack) {
        return mayEnterContainer(stack);
    }

    /** Flag Rush flags are non-transferable through containers/hoppers, like hearts. */
    private static boolean mayEnterContainer(ItemStack stack) {
        return !HeartItemUtil.isHeart(stack) && !FlagRushItems.isFlag(stack);
    }
}
