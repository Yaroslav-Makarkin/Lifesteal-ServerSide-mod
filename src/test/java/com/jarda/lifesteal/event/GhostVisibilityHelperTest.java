package com.jarda.lifesteal.event;

import com.mojang.datafixers.util.Pair;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class GhostVisibilityHelperTest {

    @Test
    void testIsGhostModePlayer_WithNullPlayer_ReturnsFalse() {
        assertFalse(GhostVisibilityHelper.isGhostModePlayer(null));
    }

    @Test
    void testIsGhostTeamName_MatchesGhostTeam_ReturnsTrue() {
        assertTrue(GhostVisibilityHelper.isGhostTeamName(GhostVisibilityHelper.GHOST_TEAM_NAME));
    }

    @Test
    void testIsGhostTeamName_WithOtherOrNullName_ReturnsFalse() {
        assertFalse(GhostVisibilityHelper.isGhostTeamName("some_other_team"));
        assertFalse(GhostVisibilityHelper.isGhostTeamName(null));
    }

    @Test
    void testEmptyEquipmentList_HasSixEntriesAllEmpty() {
        List<Pair<EquipmentSlot, ItemStack>> list = GhostVisibilityHelper.emptyEquipmentList();

        assertEquals(6, list.size());
        for (Pair<EquipmentSlot, ItemStack> pair : list) {
            assertEquals(ItemStack.EMPTY, pair.getSecond());
        }
        // Verify all 6 slots are present
        assertTrue(list.stream().anyMatch(p -> p.getFirst() == EquipmentSlot.MAINHAND));
        assertTrue(list.stream().anyMatch(p -> p.getFirst() == EquipmentSlot.OFFHAND));
        assertTrue(list.stream().anyMatch(p -> p.getFirst() == EquipmentSlot.HEAD));
        assertTrue(list.stream().anyMatch(p -> p.getFirst() == EquipmentSlot.CHEST));
        assertTrue(list.stream().anyMatch(p -> p.getFirst() == EquipmentSlot.LEGS));
        assertTrue(list.stream().anyMatch(p -> p.getFirst() == EquipmentSlot.FEET));
    }

    @Test
    void testEmptyChangedSlots_KeepsSlotsAndEmptiesStacks() {
        List<Pair<EquipmentSlot, ItemStack>> changed = List.of(
                Pair.of(EquipmentSlot.MAINHAND, ItemStack.EMPTY),
                Pair.of(EquipmentSlot.HEAD, ItemStack.EMPTY),
                Pair.of(EquipmentSlot.FEET, ItemStack.EMPTY));

        List<Pair<EquipmentSlot, ItemStack>> result =
                GhostVisibilityHelper.emptyChangedSlots(changed);

        assertEquals(3, result.size());
        for (Pair<EquipmentSlot, ItemStack> pair : result) {
            assertEquals(ItemStack.EMPTY, pair.getSecond());
        }
        assertEquals(changed.stream().map(Pair::getFirst).toList(),
                result.stream().map(Pair::getFirst).toList());
    }

    @Test
    void testGhostTeamNameConstant() {
        assertEquals("lifesteal_ghost_mode", GhostVisibilityHelper.GHOST_TEAM_NAME);
    }

    @Test
    void testEmptyChangedSlots_NullInput_ReturnsEmptyList() {
        assertTrue(GhostVisibilityHelper.emptyChangedSlots(null).isEmpty());
    }

    @Test
    void testEquipmentPayloads_AreAcceptedByEquipmentPacket() {
        // Both hiding paths hand these payloads to ClientboundSetEquipmentPacket,
        // so the constructor signature and payload shape must hold on 26.3.
        assertNotNull(new ClientboundSetEquipmentPacket(7, GhostVisibilityHelper.emptyEquipmentList()));
        List<Pair<EquipmentSlot, ItemStack>> changed = GhostVisibilityHelper.emptyChangedSlots(List.of(
                Pair.of(EquipmentSlot.MAINHAND, ItemStack.EMPTY),
                Pair.of(EquipmentSlot.HEAD, ItemStack.EMPTY)));
        assertEquals(2, changed.size());
        assertNotNull(new ClientboundSetEquipmentPacket(7, changed));
    }
}