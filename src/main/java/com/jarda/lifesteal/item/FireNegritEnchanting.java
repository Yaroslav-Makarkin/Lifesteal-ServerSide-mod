package com.jarda.lifesteal.item;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

/**
 * Fire Protection on every FireNegrit armor piece: level II by default, upgradeable to IV.
 *
 * <p>The level lives in CustomData so anvil upgrades, item copying, smithing and tests all see the
 * same server-side value, and the matching vanilla enchantment component is applied whenever a
 * server registry is available (requests outside a running server only store the level).
 */
public final class FireNegritEnchanting {
    public static final String LEVEL_KEY = "firenegrit_fire_protection";
    public static final String PROTECTION_LEVEL_KEY = "firenegrit_protection";
    public static final int DEFAULT_LEVEL = 2; // Fire Protection II
    public static final int MAX_LEVEL = 4;     // upgradeable to IV

    private static HolderGetter<Enchantment> ENCHANTMENTS = null;

    private FireNegritEnchanting() {
    }

    public static void setRegistryAccess(RegistryAccess access) {
        ENCHANTMENTS = access == null ? null : access.lookupOrThrow(Registries.ENCHANTMENT);
    }

    /**
     * Normal enchantment progression: a stronger book replaces the current level, a book of the
     * same level upgrades it by one (II + II = III, III + III = IV), a weaker book keeps it.
     * Capped at IV, because that is what both enchantments allow on an armor piece.
     */
    public static int nextLevel(int currentLevel, int bookLevel) {
        if (bookLevel <= 0) {
            return 0;
        }
        int current = Math.max(currentLevel, 0);
        int next = bookLevel > current ? bookLevel : (bookLevel == current ? current + 1 : current);
        return Math.min(next, MAX_LEVEL);
    }

    public static int storedLevel(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return 0;
        }
        return data.copyTag().getIntOr(LEVEL_KEY, 0);
    }

    /** Stores the level in CustomData and mirrors it as the Fire Protection enchantment. */
    public static void storeLevel(ItemStack stack, int level) {
        CustomData existing = stack.get(DataComponents.CUSTOM_DATA);
        CompoundTag tag = existing == null ? new CompoundTag() : existing.copyTag();
        tag.putInt(LEVEL_KEY, Math.min(level, MAX_LEVEL));
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        applyEnchantment(stack, level);
    }

    /** Gives a freshly created piece its default level (never overwrites an existing level). */
    public static void applyDefault(ItemStack stack) {
        if (storedLevel(stack) > 0) {
            return;
        }
        storeLevel(stack, DEFAULT_LEVEL);
    }

    /** Applies/updates only the enchantment component (in-game path). */
    public static void applyEnchantment(ItemStack stack, int level) {
        if (level <= 0) {
            return;
        }
        HolderGetter<Enchantment> lookup = ENCHANTMENTS;
        if (lookup == null) {
            return;
        }
        lookup.get(Enchantments.FIRE_PROTECTION).ifPresent(holder ->
                EnchantmentHelper.updateEnchantments(stack, mutable -> mutable.set(holder, Math.min(level, MAX_LEVEL))));
    }

    /**
     * Anvil result for FireNegrit armor combined with an enchanted book carrying Fire Protection
     * and/or regular Protection. Both enchantments coexist on the same piece: vanilla makes them
     * mutually exclusive, so this custom anvil result is the only way to apply them together and
     * neither is discarded. Returns an empty stack when nothing improves.
     */
    public static ItemStack anvilUpgrade(ItemStack piece, ItemStack book, int bookFireProtectionLevel,
            int bookProtectionLevel) {
        if (piece.isEmpty() || book.isEmpty()) {
            return ItemStack.EMPTY;
        }
        int fireLevel = bookFireProtectionLevel > 0
                ? nextLevel(storedLevel(piece), bookFireProtectionLevel) : 0;
        int protectionLevel = bookProtectionLevel > 0
                ? nextLevel(storedProtectionLevel(piece), bookProtectionLevel) : 0;
        if (fireLevel <= storedLevel(piece) && protectionLevel <= storedProtectionLevel(piece)) {
            return ItemStack.EMPTY;
        }
        ItemStack result = piece.copy();
        result.setCount(1);
        if (fireLevel > 0) {
            storeLevel(result, fireLevel);
        }
        if (protectionLevel > 0) {
            storeProtectionLevel(result, protectionLevel);
        }
        return result;
    }

    public static int storedProtectionLevel(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return 0;
        }
        return data.copyTag().getIntOr(PROTECTION_LEVEL_KEY, 0);
    }

    /** Stores the regular Protection level in CustomData and mirrors it as the enchantment. */
    public static void storeProtectionLevel(ItemStack stack, int level) {
        CustomData existing = stack.get(DataComponents.CUSTOM_DATA);
        CompoundTag tag = existing == null ? new CompoundTag() : existing.copyTag();
        tag.putInt(PROTECTION_LEVEL_KEY, Math.min(level, MAX_LEVEL));
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        applyProtectionEnchantment(stack, level);
    }

    /** Applies/updates only the Protection enchantment component (in-game path). */
    public static void applyProtectionEnchantment(ItemStack stack, int level) {
        if (level <= 0) {
            return;
        }
        HolderGetter<Enchantment> lookup = ENCHANTMENTS;
        if (lookup == null) {
            return;
        }
        lookup.get(Enchantments.PROTECTION).ifPresent(holder ->
                EnchantmentHelper.updateEnchantments(stack, mutable -> mutable.set(holder, Math.min(level, MAX_LEVEL))));
    }

    /** Reads a book's enchantment level for the given key from a server enchantment registry. */
    public static int bookEnchantmentLevel(ItemStack book, RegistryAccess access, ResourceKey<Enchantment> key) {
        if (book.isEmpty() || access == null || key == null) {
            return 0;
        }
        Holder.Reference<Enchantment> holder = access.lookupOrThrow(Registries.ENCHANTMENT).get(key).orElse(null);
        if (holder == null) {
            return 0;
        }
        return EnchantmentHelper.getItemEnchantmentLevel(holder, book);
    }

    public static int bookFireProtectionLevel(ItemStack book, RegistryAccess access) {
        return bookEnchantmentLevel(book, access, Enchantments.FIRE_PROTECTION);
    }

    public static int bookProtectionLevel(ItemStack book, RegistryAccess access) {
        return bookEnchantmentLevel(book, access, Enchantments.PROTECTION);
    }

    /** Test/api helper mirroring {@link Enchantments} keys without needing the server registry. */
    public static ResourceKey<Enchantment> fireProtectionKey() {
        return Enchantments.FIRE_PROTECTION;
    }

    public static ResourceKey<Enchantment> protectionKey() {
        return Enchantments.PROTECTION;
    }
}