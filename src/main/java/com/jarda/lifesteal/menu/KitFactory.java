package com.jarda.lifesteal.menu;

import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.component.DataComponents;

/**
 * Pomocné metody pro rozpoznání předmětů PvP sady.
 */
public class KitFactory {
    
    /**
     * Zkontroluje, zda předmět patří do sady.
     */
    public static boolean isKitItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        var customData = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        if (customData != null) {
            CompoundTag nbt = customData.copyTag();
            return nbt.getBoolean("lifesteal_kit") != null && nbt.getBoolean("lifesteal_kit").orElse(false);
        }
        return false;
    }
}
