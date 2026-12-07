package com.jarda.lifesteal.item;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Pure Smithing Table upgrade logic for the two custom upgrade stages.
 * Kept free of menu/player access so the rules are unit-testable.
 *
 * <p>Stage 1: netherite upgrade template + diamond armor + concentrated lava ball
 *           -> reinforced diamond armor (burns the wearer).
 * <p>Stage 2: firenegrit upgrade template + reinforced diamond armor + firenegrit ingot
 *           -> firenegrit armor.
 */
public final class SmithingUpgrades {

    private SmithingUpgrades() {}

    /**
     * @return the upgrade result stack, or {@link ItemStack#EMPTY} when the inputs are not a custom upgrade.
     */
    public static ItemStack smithingResult(ItemStack template, ItemStack base, ItemStack addition) {
        if (template == null || base == null || addition == null
                || template.isEmpty() || base.isEmpty() || addition.isEmpty()) {
            return ItemStack.EMPTY;
        }

        if (isVanillaNetheriteTemplate(template) && LavaFishingItems.isConcentratedLavaBall(addition)) {
            return reinforcedFromDiamond(base);
        }

        if (LavaFishingItems.isFireNegritUpgradeSmithingTemplate(template) && LavaFishingItems.isFireNegritIngot(addition)) {
            return fireNegritFromReinforced(base);
        }

        return ItemStack.EMPTY;
    }

    /** Vanilla template (no custom data) so vanilla netherite upgrades keep working. */
    private static boolean isVanillaNetheriteTemplate(ItemStack template) {
        return template.is(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE)
                && !LavaFishingItems.isLavaFishingItem(template);
    }

    private static ItemStack reinforcedFromDiamond(ItemStack base) {
        if (base.is(Items.DIAMOND_HELMET)) return LavaFishingItems.createReinforcedDiamondHelmet();
        if (base.is(Items.DIAMOND_CHESTPLATE)) return LavaFishingItems.createReinforcedDiamondChestplate();
        if (base.is(Items.DIAMOND_LEGGINGS)) return LavaFishingItems.createReinforcedDiamondLeggings();
        if (base.is(Items.DIAMOND_BOOTS)) return LavaFishingItems.createReinforcedDiamondBoots();
        return ItemStack.EMPTY;
    }

    private static ItemStack fireNegritFromReinforced(ItemStack base) {
        if (LavaFishingItems.isReinforcedDiamondHelmet(base)) return LavaFishingItems.createFireNegritHelmet();
        if (LavaFishingItems.isReinforcedDiamondChestplate(base)) return LavaFishingItems.createFireNegritChestplate();
        if (LavaFishingItems.isReinforcedDiamondLeggings(base)) return LavaFishingItems.createFireNegritLeggings();
        if (LavaFishingItems.isReinforcedDiamondBoots(base)) return LavaFishingItems.createFireNegritBoots();
        return ItemStack.EMPTY;
    }
}