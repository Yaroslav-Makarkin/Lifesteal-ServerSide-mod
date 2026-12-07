package com.jarda.lifesteal.combat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * F-07: an attribution record must not survive a logout. Without cleanup the
 * entry stays in the static map forever, so a returning player could be credited
 * with a death against a stale attacker (or the map grows without bound).
 */
class DamageAttributionCleanupTest {

    private UUID victim;
    private UUID attacker;

    @BeforeEach
    void setUp() {
        victim = UUID.randomUUID();
        attacker = UUID.randomUUID();
        DamageAttribution.clearAllRecords();
    }

    @AfterEach
    void tearDown() {
        DamageAttribution.clearAllRecords();
    }

    @Test
    void recordIsReadableInsideTheWindow() {
        record(500L);

        assertTrue(DamageAttribution.getLastAttacker(victim, 500L, 200L).isPresent());
    }

    @Test
    void recordExpiresOutsideTheWindow() {
        record(500L);

        // 500 + 200 lands exactly on the boundary, which is still inside the
        // inclusive window; one tick further the record must be gone.
        Optional<UUID> boundary = DamageAttribution.getLastAttacker(victim, 500L + 200L, 200L);
        assertTrue(boundary.isPresent(), "the window boundary itself must still attribute");

        Optional<UUID> expired = DamageAttribution.getLastAttacker(victim, 500L + 200L + 1L, 200L);

        assertTrue(expired.isEmpty(), "an expired record must not attribute a kill");
    }

    @Test
    void expiredRecordIsDroppedRatherThanRetained() {
        record(500L);

        // First read past the window removes the entry.
        assertTrue(DamageAttribution.getLastAttacker(victim, 500L + 200L + 1L, 200L).isEmpty());
        // A later read must not resurrect it.
        assertTrue(DamageAttribution.getLastAttacker(victim, 500L + 10_000L, 200L).isEmpty());
    }

    @Test
    void clearRecordRemovesTheEntry() {
        record(500L);

        DamageAttribution.clearRecord(victim);

        assertTrue(DamageAttribution.getLastAttacker(victim, 500L, 200L).isEmpty(),
                "a cleared record must not attribute a kill");
    }

    @Test
    void clearRecordIsSafeWhenNothingWasRecorded() {
        assertDoesNotThrow(() -> DamageAttribution.clearRecord(UUID.randomUUID()));
    }

    @Test
    void recordsAreIndependentPerVictim() {
        UUID otherVictim = UUID.randomUUID();
        record(victim, attacker, 500L);
        DamageAttribution.recordDamage(
                new DamageAttribution.DamageContext(otherVictim,
                        DamageAttribution.DamageSourceType.DIRECT_PLAYER,
                        UUID.randomUUID(), null, null, null),
                500L);

        DamageAttribution.clearRecord(victim);

        assertTrue(DamageAttribution.getLastAttacker(victim, 500L, 200L).isEmpty());
        assertTrue(DamageAttribution.getLastAttacker(otherVictim, 500L, 200L).isPresent(),
                "clearing one victim must not clear another");
    }

    private void record(long tick) {
        record(victim, attacker, tick);
    }

    private void record(UUID victim, UUID attacker, long tick) {
        DamageAttribution.recordDamage(
                new DamageAttribution.DamageContext(victim,
                        DamageAttribution.DamageSourceType.DIRECT_PLAYER,
                        attacker, null, null, null),
                tick);
    }
}