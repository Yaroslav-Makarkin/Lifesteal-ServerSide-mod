package com.jarda.lifesteal.combat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DamageAttributionTest {

    private UUID victim;
    private UUID attacker1;
    private UUID attacker2;

    @BeforeEach
    void setUp() {
        victim = UUID.randomUUID();
        attacker1 = UUID.randomUUID();
        attacker2 = UUID.randomUUID();
        DamageAttribution.clearAllRecords();
    }

    @AfterEach
    void tearDown() {
        DamageAttribution.clearAllRecords();
    }

    @Test
    void testRecordAndGetDirectPlayer() {
        DamageAttribution.DamageContext ctx = new DamageAttribution.DamageContext(
                victim,
                DamageAttribution.DamageSourceType.DIRECT_PLAYER,
                attacker1,    // directAttacker
                null,
                null,
                null
        );

        DamageAttribution.recordDamage(ctx, 1000L);

        Optional<UUID> result = DamageAttribution.getLastAttacker(victim, 1000L, 200L);

        assertTrue(result.isPresent());
        assertEquals(attacker1, result.get());
    }

    @Test
    void testRecordAndGetProjectileArrow() {
        DamageAttribution.DamageContext ctx = new DamageAttribution.DamageContext(
                victim,
                DamageAttribution.DamageSourceType.PROJECTILE_ARROW,
                null,
                attacker1,    // projectileOwner
                null,
                null
        );

        DamageAttribution.recordDamage(ctx, 1000L);

        Optional<UUID> result = DamageAttribution.getLastAttacker(victim, 1000L, 200L);

        assertTrue(result.isPresent());
        assertEquals(attacker1, result.get());
    }

    @Test
    void testRecordAndGetProjectileTrident() {
        DamageAttribution.DamageContext ctx = new DamageAttribution.DamageContext(
                victim,
                DamageAttribution.DamageSourceType.PROJECTILE_TRIDENT,
                null,
                attacker1,    // projectileOwner
                null,
                null
        );

        DamageAttribution.recordDamage(ctx, 1000L);

        Optional<UUID> result = DamageAttribution.getLastAttacker(victim, 1000L, 200L);

        assertTrue(result.isPresent());
        assertEquals(attacker1, result.get());
    }

    @Test
    void testRecordAndGetOtherProjectile() {
        DamageAttribution.DamageContext ctx = new DamageAttribution.DamageContext(
                victim,
                DamageAttribution.DamageSourceType.PROJECTILE_OTHER,
                null,
                attacker1,
                null,
                null
        );

        DamageAttribution.recordDamage(ctx, 1000L);

        assertEquals(Optional.of(attacker1), DamageAttribution.getLastAttacker(victim, 1000L, 200L));
    }

    @Test
    void testRecordAndGetExplosionTnt() {
        DamageAttribution.DamageContext ctx = new DamageAttribution.DamageContext(
                victim,
                DamageAttribution.DamageSourceType.EXPLOSION_TNT,
                null,
                null,
                attacker1,    // explosionOwner
                null
        );

        DamageAttribution.recordDamage(ctx, 1000L);

        Optional<UUID> result = DamageAttribution.getLastAttacker(victim, 1000L, 200L);

        assertTrue(result.isPresent());
        assertEquals(attacker1, result.get());
    }

    @Test
    void testRecordAndGetExplosionPlayer() {
        DamageAttribution.DamageContext ctx = new DamageAttribution.DamageContext(
                victim,
                DamageAttribution.DamageSourceType.EXPLOSION_PLAYER,
                null,
                null,
                null,
                attacker1     // otherPlayerAttacker
        );

        DamageAttribution.recordDamage(ctx, 1000L);

        Optional<UUID> result = DamageAttribution.getLastAttacker(victim, 1000L, 200L);

        assertTrue(result.isPresent());
        assertEquals(attacker1, result.get());
    }

    @Test
    void testNoRecordForSuicide() {
        DamageAttribution.DamageContext ctx = new DamageAttribution.DamageContext(
                victim,
                DamageAttribution.DamageSourceType.DIRECT_PLAYER,
                victim,       // directAttacker is victim (suicide)
                null,
                null,
                null
        );

        DamageAttribution.recordDamage(ctx, 1000L);

        Optional<UUID> result = DamageAttribution.getLastAttacker(victim, 1000L, 200L);

        assertFalse(result.isPresent());
    }

    @Test
    void testNoRecordForNullAttacker() {
        DamageAttribution.DamageContext ctx = new DamageAttribution.DamageContext(
                victim,
                DamageAttribution.DamageSourceType.OTHER,
                null,
                null,
                null,
                null
        );

        DamageAttribution.recordDamage(ctx, 1000L);

        Optional<UUID> result = DamageAttribution.getLastAttacker(victim, 1000L, 200L);

        assertFalse(result.isPresent());
    }

    @Test
    void testWindowExpiration() {
        DamageAttribution.DamageContext ctx = new DamageAttribution.DamageContext(
                victim,
                DamageAttribution.DamageSourceType.DIRECT_PLAYER,
                attacker1,
                null,
                null,
                null
        );

        DamageAttribution.recordDamage(ctx, 1000L);

        // Within window
        Optional<UUID> result1 = DamageAttribution.getLastAttacker(victim, 1100L, 200L);
        assertTrue(result1.isPresent());
        assertEquals(attacker1, result1.get());

        // Outside window (1000 + 200 = 1200, current = 1300 > 1200)
        Optional<UUID> result2 = DamageAttribution.getLastAttacker(victim, 1300L, 200L);
        assertFalse(result2.isPresent());
    }

    @Test
    void testClearRecord() {
        DamageAttribution.DamageContext ctx = new DamageAttribution.DamageContext(
                victim,
                DamageAttribution.DamageSourceType.DIRECT_PLAYER,
                attacker1,
                null,
                null,
                null
        );

        DamageAttribution.recordDamage(ctx, 1000L);
        DamageAttribution.clearRecord(victim);

        Optional<UUID> result = DamageAttribution.getLastAttacker(victim, 1000L, 200L);

        assertFalse(result.isPresent());
    }

    @Test
    void testMultipleVictimsIndependent() {
        UUID victim2 = UUID.randomUUID();

        DamageAttribution.DamageContext ctx1 = new DamageAttribution.DamageContext(
                victim,
                DamageAttribution.DamageSourceType.DIRECT_PLAYER,
                attacker1,
                null, null, null
        );
        DamageAttribution.DamageContext ctx2 = new DamageAttribution.DamageContext(
                victim2,
                DamageAttribution.DamageSourceType.DIRECT_PLAYER,
                attacker2,
                null, null, null
        );

        DamageAttribution.recordDamage(ctx1, 1000L);
        DamageAttribution.recordDamage(ctx2, 1000L);

        Optional<UUID> result1 = DamageAttribution.getLastAttacker(victim, 1000L, 200L);
        Optional<UUID> result2 = DamageAttribution.getLastAttacker(victim2, 1000L, 200L);

        assertTrue(result1.isPresent());
        assertEquals(attacker1, result1.get());

        assertTrue(result2.isPresent());
        assertEquals(attacker2, result2.get());
    }

    @Test
    void testNewDamageOverwritesOld() {
        DamageAttribution.DamageContext ctx1 = new DamageAttribution.DamageContext(
                victim,
                DamageAttribution.DamageSourceType.DIRECT_PLAYER,
                attacker1,
                null, null, null
        );
        DamageAttribution.DamageContext ctx2 = new DamageAttribution.DamageContext(
                victim,
                DamageAttribution.DamageSourceType.DIRECT_PLAYER,
                attacker2,
                null, null, null
        );

        DamageAttribution.recordDamage(ctx1, 1000L);
        DamageAttribution.recordDamage(ctx2, 1100L); // Later damage

        Optional<UUID> result = DamageAttribution.getLastAttacker(victim, 1100L, 200L);

        assertTrue(result.isPresent());
        assertEquals(attacker2, result.get()); // Latest attacker wins
    }
}
