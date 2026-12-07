package com.jarda.lifesteal.event;

import com.mojang.datafixers.util.Pair;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Helper for Ghost Mode visibility — pure server-side, no mixin logic.
 * All methods are static and side-effect-free except {@link #sendEquipmentToObservers}
 * and {@link #sendEmptyEquipmentToObserver} which send packets.
 */
public final class GhostVisibilityHelper {

    // Single source of truth for the ghost team name — GhostModeEvent references this.
    public static final String GHOST_TEAM_NAME = "lifesteal_ghost_mode";

    // The 6 slots observers render on a player (hands + armor). EquipmentSlot.values()
    // also holds BODY/SADDLE (8 total in 26.3), which are not part of player display.
    private static final EquipmentSlot[] DISPLAY_SLOTS = {
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    private GhostVisibilityHelper() {
        // Static utility
    }

    /**
     * Returns true iff {@code teamName} is the ghost mode team name.
     */
    public static boolean isGhostTeamName(String teamName) {
        return GHOST_TEAM_NAME.equals(teamName);
    }

    /**
     * Returns true iff {@code player} is currently a ghost mode participant.
     * Uses scoreboard team membership as the authoritative guard.
     */
    public static boolean isGhostModePlayer(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        var team = player.getTeam();
        return team != null && isGhostTeamName(team.getName());
    }

    /**
     * Returns a list of all 6 equipment slots paired with {@link ItemStack#EMPTY}.
     * Used to clear a ghost player's visible equipment from other clients.
     */
    public static List<Pair<EquipmentSlot, ItemStack>> emptyEquipmentList() {
        List<Pair<EquipmentSlot, ItemStack>> list = new ArrayList<>(6);
        for (EquipmentSlot slot : DISPLAY_SLOTS) {
            list.add(Pair.of(slot, ItemStack.EMPTY));
        }
        return list;
    }

    /**
     * Maps a changed-slot list to the same slots with {@link ItemStack#EMPTY},
     * so observers re-learn empty equipment for the slots they just updated.
     */
    public static List<Pair<EquipmentSlot, ItemStack>> emptyChangedSlots(
            List<Pair<EquipmentSlot, ItemStack>> changed) {
        if (changed == null) {
            return List.of();
        }
        List<Pair<EquipmentSlot, ItemStack>> list = new ArrayList<>(changed.size());
        for (Pair<EquipmentSlot, ItemStack> pair : changed) {
            list.add(Pair.of(pair.getFirst(), ItemStack.EMPTY));
        }
        return list;
    }

    /**
     * Returns the ghost player's current real equipment for all 6 slots.
     * Used when the event ends to re-sync observers to the actual equipment.
     */
    public static List<Pair<EquipmentSlot, ItemStack>> realEquipmentList(ServerPlayer ghost) {
        List<Pair<EquipmentSlot, ItemStack>> list = new ArrayList<>(6);
        for (EquipmentSlot slot : DISPLAY_SLOTS) {
            list.add(Pair.of(slot, ghost.getItemBySlot(slot)));
        }
        return list;
    }

    /**
     * Sends a {@code ClientboundSetEquipmentPacket} with the given slots to every
     * online player except the ghost player themselves.
     * No-op if the server is null or there are no observers.
     */
    public static void sendEquipmentToObservers(ServerPlayer ghost, List<Pair<EquipmentSlot, ItemStack>> slots) {
        var server = ghost.level().getServer();
        if (server == null || slots.isEmpty()) {
            return;
        }
        var packet = new net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket(ghost.getId(), slots);
        for (ServerPlayer observer : server.getPlayerList().getPlayers()) {
            if (observer != ghost) {
                observer.connection.send(packet);
            }
        }
    }

    /**
     * Sends an empty equipment packet to a single observer.
     * Used by the pairing mixin when a new observer starts tracking the ghost.
     */
    public static void sendEmptyEquipmentToObserver(ServerPlayer ghost, ServerPlayer observer) {
        if (observer == ghost) {
            return;
        }
        var packet = new net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket(
                ghost.getId(), emptyEquipmentList());
        observer.connection.send(packet);
    }
}