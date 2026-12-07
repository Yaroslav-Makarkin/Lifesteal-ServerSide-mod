package com.jarda.lifesteal.item;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Reinforced Diamond Armor burns its wearer.
 *
 * <p>Pure, player-only logic so it can be unit-tested without a running server.
 * The server tick re-applies fire on every tick, so joining, respawning, or
 * re-equipping an armor piece cannot bypass the burning, and the burn stops as
 * soon as the piece is removed (the last applied fire ticks just expire).
 * Vanilla fire sources are never extinguished.
 */
public final class ReinforcedArmorBurner {

    /** Fire ticks re-applied per server tick while the armor is worn (1 second). */
    public static final int FIRE_TICKS_PER_TICK = 20;

    private ReinforcedArmorBurner() {}

    /** @return true when the player wears any Reinforced Diamond Armor piece. */
    public static boolean isBurningFromArmor(Player player) {
        for (ItemStack stack : armorSlots(player)) {
            if (LavaFishingItems.isReinforcedDiamondArmor(stack)) {
                return true;
            }
        }
        return false;
    }

    /** Applies/keeps the burning state of one player. */
    public static void tickPlayer(ServerPlayer player) {
        if (player == null || !player.isAlive()) {
            return;
        }
        if (isBurningFromArmor(player) && player.getRemainingFireTicks() < FIRE_TICKS_PER_TICK) {
            // Never reduce vanilla fire duration (lava, fire aspect, ...);
            // once the piece is gone the last tick just expires within a second.
            player.setRemainingFireTicks(FIRE_TICKS_PER_TICK);
        }
    }

    private static ItemStack[] armorSlots(Player player) {
        return new ItemStack[] {
                player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD),
                player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST),
                player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.LEGS),
                player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.FEET),
        };
    }
}