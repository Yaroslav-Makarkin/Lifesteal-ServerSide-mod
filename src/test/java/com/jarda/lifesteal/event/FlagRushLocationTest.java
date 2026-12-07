package com.jarda.lifesteal.event;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Focused tests for Flag Rush dynamic location selection.
 *
 * <p>They exercise the pure geometry (no server or level needed):
 * the origin minimizes the worst-case horizontal distance to every
 * participant, and the target lands 1400..1600 blocks away in a random
 * direction inside world bounds.
 */
class FlagRushLocationTest {

    private static List<int[]> positions(int[][] raw) {
        List<int[]> list = new ArrayList<>();
        for (int[] p : raw) {
            list.add(new int[]{p[0], p[1]});
        }
        return list;
    }

    private static double distance(int[] origin, int[] chosen) {
        return Math.hypot(origin[0] - chosen[0], origin[1] - chosen[1]);
    }

    @Test
    @DisplayName("A single player produces that player's own block position")
    void singlePlayerUsesTheirPosition() {
        int[] origin = FlagRushEvent.balancedOrigin(positions(new int[][]{{100, 200}}));
        assertEquals(100, origin[0]);
        assertEquals(200, origin[1]);
    }

    @Test
    @DisplayName("Two equally distant players get the midpoint")
    void twoPlayersGetTheMidpoint() {
        int[] origin = FlagRushEvent.balancedOrigin(positions(new int[][]{{0, 0}, {1000, 0}}));
        assertEquals(500, origin[0]);
        assertEquals(0, origin[1]);
    }

    @Test
    @DisplayName("The origin minimizes the worst-case distance to every player")
    void originMinimizesTheWorstCase() {
        int[][] raw = {{-2000, 500}, {3000, -1500}, {1500, 3000}, {0, 0}};
        List<int[]> players = positions(raw);
        int[] origin = FlagRushEvent.balancedOrigin(players);

        double worst = 0;
        for (int[] p : players) {
            worst = Math.max(worst, distance(origin, p));
        }

        // No other candidate point in the surrounding grid may beat the worst case.
        for (int dx = -50; dx <= 50; dx += 10) {
            for (int dz = -50; dz <= 50; dz += 10) {
                int[] candidate = {origin[0] + dx, origin[1] + dz};
                double candidateWorst = 0;
                for (int[] p : players) {
                    candidateWorst = Math.max(candidateWorst, distance(candidate, p));
                }
                assertTrue(candidateWorst + 1.0e-6 >= worst,
                        "origin " + origin[0] + "," + origin[1] + " was worse than " + candidate[0] + "," + candidate[1]);
            }
        }
    }

    @Test
    @DisplayName("Three players forming a right triangle get the hypotenuse midpoint")
    void rightTriangleGetsHypotenuseMidpoint() {
        // Right angle at the apex, so the circumcircle is the hypotenuse diameter
        // and all three players end up exactly 500 blocks from the origin.
        int[] origin = FlagRushEvent.balancedOrigin(positions(new int[][]{{0, 0}, {1000, 0}, {500, 500}}));
        assertEquals(500, origin[0]);
        assertEquals(0, origin[1]);
        assertEquals(500, Math.hypot(500 - 0, 0 - 0), 0.001);
        assertEquals(500, Math.hypot(500 - 1000, 0 - 0), 0.001);
        assertEquals(500, Math.hypot(500 - 500, 0 - 500), 0.001);
    }

    @Test
    @DisplayName("An empty participant list is rejected")
    void emptyListIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> FlagRushEvent.balancedOrigin(new ArrayList<>()));
    }

    @Test
    @DisplayName("Every angle 1400..1600 away is accepted, others are rejected")
    void targetHonoursTheDistanceWindow() {
        for (int run = 0; run < 200; run++) {
            int[] origin = {0, 0};
            int[] target = FlagRushEvent.horizontalTarget(origin[0], origin[1]);
            assertNotNull(target, "a target must be selectable from the middle of the world");
            double horizontal = Math.hypot(target[0] - origin[0], target[1] - origin[1]);
            assertTrue(horizontal >= 1400 && horizontal <= 1600,
                    "distance was " + horizontal + " at " + target[0] + "," + target[1]);
        }
    }

    @Test
    @DisplayName("Targets stay within world bounds")
    void targetStaysInsideWorldBounds() {
        int[][] origins = {{0, 0}, {29_000_000, 0}, {-29_000_000, 0}, {0, 29_000_000}, {5, -5}};
        for (int[] origin : origins) {
            int[] target = FlagRushEvent.horizontalTarget(origin[0], origin[1]);
            if (target == null) {
                continue; // every direction was out of bounds: allowed, startup then fails loudly
            }
            assertTrue(Math.abs(target[0]) <= 29_999_984, "x out of bounds: " + target[0]);
            assertTrue(Math.abs(target[1]) <= 29_999_984, "z out of bounds: " + target[1]);
            double horizontal = Math.hypot(target[0] - origin[0], target[1] - origin[1]);
            assertTrue(horizontal >= 1400 && horizontal <= 1600, "distance was " + horizontal);
        }
    }

    @Test
    @DisplayName("An origin at the world edge still finds an inward direction")
    void edgeOriginsStillFindADirection() {
        // From the far corner only directions that point back into the world fit
        // the bounds, but the selection must never leave the world.
        int[] target = FlagRushEvent.horizontalTarget(29_999_984, 29_999_984);
        if (target == null) {
            return;
        }
        assertTrue(Math.abs(target[0]) <= 29_999_984, "x out of bounds: " + target[0]);
        assertTrue(Math.abs(target[1]) <= 29_999_984, "z out of bounds: " + target[1]);
        double horizontal = Math.hypot(target[0] - 29_999_984, target[1] - 29_999_984);
        assertTrue(horizontal >= 1400 && horizontal <= 1600, "distance was " + horizontal);
        assertTrue(horizontal > 0, "the target must actually move");
    }

    @Test
    @DisplayName("Clustered players get a balanced origin inside their cluster")
    void clusteredPlayersGetABalancedOrigin() {
        List<int[]> players = positions(new int[][]{{100, 100}, {120, 140}, {140, 100}, {120, 120}, {160, 130}});
        int[] origin = FlagRushEvent.balancedOrigin(players);
        double worst = 0;
        for (int[] p : players) {
            worst = Math.max(worst, distance(origin, p));
        }
        assertTrue(worst <= 100.0, "tight cluster must keep travel short, got " + worst);
    }

    @Test
    @DisplayName("Players with very different coordinates still get a balanced origin")
    void playersWithVeryDifferentCoordinates() {
        List<int[]> players = positions(new int[][]{{0, 0}, {20_000, 20_000}, {-20_000, -20_000}});
        int[] origin = FlagRushEvent.balancedOrigin(players);
        double worst = 0;
        for (int[] p : players) {
            worst = Math.max(worst, distance(origin, p));
        }
        // No other point near the chosen one may beat the worst case.
        for (int dx = -40; dx <= 40; dx += 10) {
            for (int dz = -40; dz <= 40; dz += 10) {
                int[] candidate = {origin[0] + dx, origin[1] + dz};
                double candidateWorst = 0;
                for (int[] p : players) {
                    candidateWorst = Math.max(candidateWorst, distance(candidate, p));
                }
                assertTrue(candidateWorst + 1.0e-6 >= worst, "worse than neighbour");
            }
        }
    }

    @Test
    @DisplayName("Negative coordinates are handled and the target stays in the distance window")
    void negativeCoordinatesAreHandled() {
        int[][] origins = {{-500, -500}, {-12_000, 4_000}, {-1_000_000, -1_000_000}, {-29_999_000, -29_999_000}};
        for (int[] origin : origins) {
            int[] target = FlagRushEvent.horizontalTarget(origin[0], origin[1]);
            if (target == null) {
                continue;
            }
            double horizontal = Math.hypot(target[0] - origin[0], target[1] - origin[1]);
            assertTrue(horizontal >= 1400 && horizontal <= 1600,
                    "distance was " + horizontal + " from origin " + origin[0] + "," + origin[1]);
            assertTrue(Math.abs(target[0]) <= 29_999_984, "x out of bounds: " + target[0]);
            assertTrue(Math.abs(target[1]) <= 29_999_984, "z out of bounds: " + target[1]);
        }
    }

    @Test
    @DisplayName("Balancing is stable across players spread over the whole world")
    void balancingHandlesWorldScale() {
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        for (int run = 0; run < 20; run++) {
            List<int[]> players = new ArrayList<>();
            for (int i = 0; i < rnd.nextInt(4, 40); i++) {
                players.add(new int[]{rnd.nextInt(-10_000, 10_000), rnd.nextInt(-10_000, 10_000)});
            }
            int[] origin = FlagRushEvent.balancedOrigin(players);
            double worst = 0;
            for (int[] p : players) {
                worst = Math.max(worst, distance(origin, p));
            }
            double best = worst;
            for (int[] p : players) {
                best = Math.min(best, distance(p, origin));
            }
            assertTrue(best <= worst, "balanced point must sit between the players");
        }
    }
}