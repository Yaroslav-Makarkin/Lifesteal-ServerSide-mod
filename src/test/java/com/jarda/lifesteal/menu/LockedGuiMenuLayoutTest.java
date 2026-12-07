package com.jarda.lifesteal.menu;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LockedGuiMenuLayoutTest {
    @Test
    void threeRowChestAndPlayerSlotsUseDistinctVanillaCoordinates() {
        Set<String> coordinates = new HashSet<>();
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                int x = LockedGuiMenu.containerSlotX(column);
                assertTrue(coordinates.add(x + "," + LockedGuiMenu.containerSlotY(row)));
                assertTrue(coordinates.add(x + "," + LockedGuiMenu.playerInventoryY(3, row)));
            }
        }
        for (int column = 0; column < 9; column++) {
            assertTrue(coordinates.add(LockedGuiMenu.containerSlotX(column) + "," + LockedGuiMenu.hotbarY(3)));
        }

        assertEquals(63, coordinates.size());
        assertEquals(8, LockedGuiMenu.containerSlotX(0));
        assertEquals(152, LockedGuiMenu.containerSlotX(8));
        assertEquals(18, LockedGuiMenu.containerSlotY(0));
        assertEquals(54, LockedGuiMenu.containerSlotY(2));
        assertEquals(85, LockedGuiMenu.playerInventoryY(3, 0));
        assertEquals(121, LockedGuiMenu.playerInventoryY(3, 2));
        assertEquals(143, LockedGuiMenu.hotbarY(3));
    }
}
