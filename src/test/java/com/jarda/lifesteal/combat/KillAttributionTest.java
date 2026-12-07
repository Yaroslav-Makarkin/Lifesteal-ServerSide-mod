package com.jarda.lifesteal.combat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class KillAttributionTest {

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

    @Test
    void testRule1_DirectMelee() {
        KillAttribution.AttackContext ctx = new KillAttribution.AttackContext(
                KillAttribution.AttackType.DIRECT_MELEE,
                victim,
                attacker1,    // directAttacker
                null,         // projectileOwner
                null,         // explosionOwner
                null,         // lastAttacker
                false         // lastAttackerInWindow
        );

        Optional<UUID> result = KillAttribution.resolve(ctx);

        assertTrue(result.isPresent());
        assertEquals(attacker1, result.get());
    }

    @Test
    void testRule1_DirectMelee_Suicide() {
        KillAttribution.AttackContext ctx = new KillAttribution.AttackContext(
                KillAttribution.AttackType.DIRECT_MELEE,
                victim,
                victim,       // directAttacker is victim (suicide)
                null,
                null,
                null,
                false
        );

        Optional<UUID> result = KillAttribution.resolve(ctx);

        assertFalse(result.isPresent());
    }

    @Test
    void testSuicideDoesNotFallBackToEarlierAttacker() {
        KillAttribution.AttackContext ctx = new KillAttribution.AttackContext(
                KillAttribution.AttackType.DIRECT_MELEE,
                victim,
                victim,
                null,
                null,
                attacker1,
                true
        );

        assertTrue(KillAttribution.resolve(ctx).isEmpty());
    }

    @Test
    void testRule2_ProjectileArrow() {
        KillAttribution.AttackContext ctx = new KillAttribution.AttackContext(
                KillAttribution.AttackType.PROJECTILE_ARROW,
                victim,
                null,
                attacker1,    // projectileOwner
                null,
                null,
                false
        );

        Optional<UUID> result = KillAttribution.resolve(ctx);

        assertTrue(result.isPresent());
        assertEquals(attacker1, result.get());
    }

    @Test
    void testRule2_ProjectileTrident() {
        KillAttribution.AttackContext ctx = new KillAttribution.AttackContext(
                KillAttribution.AttackType.PROJECTILE_TRIDENT,
                victim,
                null,
                attacker1,    // projectileOwner
                null,
                null,
                false
        );

        Optional<UUID> result = KillAttribution.resolve(ctx);

        assertTrue(result.isPresent());
        assertEquals(attacker1, result.get());
    }

    @Test
    void testRule2_OtherProjectile() {
        KillAttribution.AttackContext ctx = new KillAttribution.AttackContext(
                KillAttribution.AttackType.PROJECTILE_OTHER,
                victim,
                null,
                attacker1,
                null,
                null,
                false
        );

        assertEquals(Optional.of(attacker1), KillAttribution.resolve(ctx));
    }

    @Test
    void testRule2_Projectile_Suicide() {
        KillAttribution.AttackContext ctx = new KillAttribution.AttackContext(
                KillAttribution.AttackType.PROJECTILE_ARROW,
                victim,
                null,
                victim,       // projectileOwner is victim
                null,
                null,
                false
        );

        Optional<UUID> result = KillAttribution.resolve(ctx);

        assertFalse(result.isPresent());
    }

    @Test
    void testRule3_ExplosionTnt() {
        KillAttribution.AttackContext ctx = new KillAttribution.AttackContext(
                KillAttribution.AttackType.EXPLOSION_TNT,
                victim,
                null,
                null,
                attacker1,    // explosionOwner
                null,
                false
        );

        Optional<UUID> result = KillAttribution.resolve(ctx);

        assertTrue(result.isPresent());
        assertEquals(attacker1, result.get());
    }

    @Test
    void testRule3_ExplosionOther() {
        KillAttribution.AttackContext ctx = new KillAttribution.AttackContext(
                KillAttribution.AttackType.EXPLOSION_OTHER,
                victim,
                null,
                null,
                attacker1,    // explosionOwner
                null,
                false
        );

        Optional<UUID> result = KillAttribution.resolve(ctx);

        assertTrue(result.isPresent());
        assertEquals(attacker1, result.get());
    }

    @Test
    void testRule3_Explosion_Suicide() {
        KillAttribution.AttackContext ctx = new KillAttribution.AttackContext(
                KillAttribution.AttackType.EXPLOSION_TNT,
                victim,
                null,
                null,
                victim,       // explosionOwner is victim
                null,
                false
        );

        Optional<UUID> result = KillAttribution.resolve(ctx);

        assertFalse(result.isPresent());
    }

    @Test
    void testRule4_IndirectWithinWindow() {
        KillAttribution.AttackContext ctx = new KillAttribution.AttackContext(
                KillAttribution.AttackType.INDIRECT,
                victim,
                null,
                null,
                null,
                attacker1,    // lastAttacker
                true          // lastAttackerInWindow
        );

        Optional<UUID> result = KillAttribution.resolve(ctx);

        assertTrue(result.isPresent());
        assertEquals(attacker1, result.get());
    }

    @Test
    void testRule4_IndirectOutsideWindow() {
        KillAttribution.AttackContext ctx = new KillAttribution.AttackContext(
                KillAttribution.AttackType.INDIRECT,
                victim,
                null,
                null,
                null,
                attacker1,    // lastAttacker
                false         // lastAttackerInWindow = false
        );

        Optional<UUID> result = KillAttribution.resolve(ctx);

        assertFalse(result.isPresent());
    }

    @Test
    void testRule4_Indirect_Suicide() {
        KillAttribution.AttackContext ctx = new KillAttribution.AttackContext(
                KillAttribution.AttackType.INDIRECT,
                victim,
                null,
                null,
                null,
                victim,       // lastAttacker is victim
                true
        );

        Optional<UUID> result = KillAttribution.resolve(ctx);

        assertFalse(result.isPresent());
    }

    @Test
    void testRule5_NoPlayer() {
        KillAttribution.AttackContext ctx = new KillAttribution.AttackContext(
                KillAttribution.AttackType.NONE,
                victim,
                null,
                null,
                null,
                null,
                false
        );

        Optional<UUID> result = KillAttribution.resolve(ctx);

        assertFalse(result.isPresent());
    }

    @Test
    void genericCommandOrEnvironmentalDeathDoesNotUseStaleAttacker() {
        KillAttribution.AttackContext ctx = new KillAttribution.AttackContext(
                KillAttribution.AttackType.NONE,
                victim,
                null,
                null,
                null,
                attacker1,
                true
        );

        assertTrue(KillAttribution.resolve(ctx).isEmpty());
    }

    @Test
    void delayedFireDamageUsesRecentAttacker() {
        KillAttribution.AttackContext ctx = new KillAttribution.AttackContext(
                KillAttribution.AttackType.INDIRECT_FIRE,
                victim,
                null,
                null,
                null,
                attacker1,
                true
        );

        assertEquals(Optional.of(attacker1), KillAttribution.resolve(ctx));
    }

    @Test
    void delayedFallDamageUsesRecentAttacker() {
        KillAttribution.AttackContext ctx = new KillAttribution.AttackContext(
                KillAttribution.AttackType.INDIRECT_FALL,
                victim,
                null,
                null,
                null,
                attacker1,
                true
        );

        assertEquals(Optional.of(attacker1), KillAttribution.resolve(ctx));
    }

    @Test
    void explicitSuicideNeverUsesStaleAttacker() {
        KillAttribution.AttackContext ctx = new KillAttribution.AttackContext(
                KillAttribution.AttackType.SUICIDE,
                victim,
                null,
                null,
                null,
                attacker1,
                true
        );

        assertTrue(KillAttribution.resolve(ctx).isEmpty());
    }

    @Test
    void testPriority_DirectOverProjectile() {
        // Direct melee should take precedence over projectile
        KillAttribution.AttackContext ctx = new KillAttribution.AttackContext(
                KillAttribution.AttackType.DIRECT_MELEE,
                victim,
                attacker1,    // directAttacker
                attacker2,    // projectileOwner (different)
                null,
                null,
                false
        );

        Optional<UUID> result = KillAttribution.resolve(ctx);

        assertTrue(result.isPresent());
        assertEquals(attacker1, result.get()); // Direct melee wins
    }

    @Test
    void testPriority_ProjectileOverExplosion() {
        KillAttribution.AttackContext ctx = new KillAttribution.AttackContext(
                KillAttribution.AttackType.PROJECTILE_ARROW,
                victim,
                null,
                attacker1,    // projectileOwner
                attacker2,    // explosionOwner (different)
                null,
                false
        );

        Optional<UUID> result = KillAttribution.resolve(ctx);

        assertTrue(result.isPresent());
        assertEquals(attacker1, result.get()); // Projectile wins
    }

    @Test
    void testPriority_ExplosionOverIndirect() {
        KillAttribution.AttackContext ctx = new KillAttribution.AttackContext(
                KillAttribution.AttackType.EXPLOSION_TNT,
                victim,
                null,
                null,
                attacker1,    // explosionOwner
                attacker2,    // lastAttacker (different)
                true
        );

        Optional<UUID> result = KillAttribution.resolve(ctx);

        assertTrue(result.isPresent());
        assertEquals(attacker1, result.get()); // Explosion wins
    }
}
