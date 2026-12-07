package com.jarda.lifesteal.item;

import com.jarda.lifesteal.config.LifeStealConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

import java.util.List;
import java.util.Optional;

/**
 * Flag Rush items: the round flag and the winner's champion sword.
 * Identity is a server-side {@link CustomData} marker (never the display name), so the event
 * can validate a stack anywhere: inventory, ground, container, or another item frame.
 */
public final class FlagRushItems {
    private FlagRushItems() {
    }

    public static final String FLAG_MARKER_KEY = "lifesteal_flag_rush_flag";
    public static final String SWORD_MARKER_KEY = "lifesteal_flag_rush_sword";

    /** @return true when the stack is the Flag Rush flag. */
    public static boolean isFlag(ItemStack stack) {
        return stack != null && !stack.isEmpty() && marker(stack, FLAG_MARKER_KEY);
    }

    /** @return true when the stack is the Flag Champion sword. */
    public static boolean isChampionSword(ItemStack stack) {
        return stack != null && !stack.isEmpty() && marker(stack, SWORD_MARKER_KEY);
    }

    private static boolean marker(ItemStack stack, String key) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return false;
        }
        CompoundTag tag = data.copyTag();
        return tag.getBooleanOr(key, false)
                || key.equals(tag.getStringOr(key, ""));
    }

    /** Creates the round flag on the configured base item (vanilla-textured, no resource-pack change). */
    public static ItemStack createFlag(LifeStealConfig config) {
        ItemStack flag = baseStack(config.flagRushFlagItem, Items.BANNER.pick(DyeColor.WHITE));
        flag.set(DataComponents.CUSTOM_NAME, CustomItemStyling.name("Flag Rush Flag", ChatFormatting.GOLD));
        flag.set(DataComponents.LORE, new ItemLore(List.of(
                CustomItemStyling.lore("Vlajka události Flag Rush – doprav ji do cíle."),
                CustomItemStyling.lore("Nelze vyložit ani dát do kontejnerů."))));
        flag.set(DataComponents.CUSTOM_DATA, tagWithMarker(FLAG_MARKER_KEY));
        return flag;
    }

    /** Creates the exclusive winner sword: vanilla netherite sword, Curse of Vanishing only. */
    public static ItemStack createChampionSword() {
        ItemStack sword = new ItemStack(Items.NETHERITE_SWORD);
        sword.set(DataComponents.CUSTOM_NAME, CustomItemStyling.name("Flag Champion Sword", ChatFormatting.AQUA));
        sword.set(DataComponents.LORE, new ItemLore(List.of(
                CustomItemStyling.lore("Ocenění za vítězství v Flag Rush."))));
        sword.set(DataComponents.CUSTOM_DATA, tagWithMarker(SWORD_MARKER_KEY));
        return sword;
    }

    private static CustomData tagWithMarker(String key) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean(key, true);
        return CustomData.of(tag);
    }

    private static ItemStack baseStack(String id, Item fallback) {
        Identifier parsed = Identifier.tryParse(id == null ? "" : id.trim());
        if (parsed == null) {
            return new ItemStack(fallback);
        }
        Optional<Item> itemOpt = BuiltInRegistries.ITEM.getOptional(parsed);
        if (itemOpt.isEmpty()) {
            return new ItemStack(fallback);
        }
        return new ItemStack(itemOpt.get());
    }

    /** The champion sword's display name (used for the winner announcement). */
    public static Component championName() {
        return CustomItemStyling.name("Flag Champion Sword", ChatFormatting.AQUA);
    }
}