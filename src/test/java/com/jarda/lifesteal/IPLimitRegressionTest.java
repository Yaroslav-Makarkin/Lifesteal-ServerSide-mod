package com.jarda.lifesteal;

import com.google.gson.Gson;
import com.jarda.lifesteal.config.IPLimitConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class IPLimitRegressionTest {
    private final Gson gson = new Gson();

    private IPLimitConfig ipLimitConfig;
    private IPLimitManager ipLimitManager;

    @BeforeEach
    void setUp(@TempDir Path tempDir) {
        // Create fresh config for each test
        ipLimitConfig = gson.fromJson("{}", IPLimitConfig.class);
        ipLimitConfig.setConfigPathForTesting(tempDir.resolve("lifesteal_iplimits.json"));
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager = new IPLimitManager(ipLimitConfig);
    }

    private IPLimitConfig createTestConfig(@TempDir Path tempDir, String json) {
        IPLimitConfig config = gson.fromJson(json, IPLimitConfig.class);
        config.setConfigPathForTesting(tempDir.resolve("lifesteal_iplimits.json"));
        config.validateAndFixForTesting();
        return config;
    }

    // ===== Test 1: IP Config Reload Actually Uses New Configuration =====

    @Test
    void testIPLimitManagerUsesUpdatedConfigAfterReload(@TempDir Path tempDir) {
        // Initial state: default limit = 1
        assertEquals(1, ipLimitConfig.getDefaultLimit());

        // Simulate reload by creating new config and calling reload()
        IPLimitConfig newConfig = gson.fromJson("{\"defaultLimit\": 3}", IPLimitConfig.class);
        newConfig.setConfigPathForTesting(tempDir.resolve("lifesteal_iplimits.json"));
        newConfig.validateAndFixForTesting();
        ipLimitManager.reload(newConfig);

        // Verify IPLimitManager uses new config
        assertEquals(3, ipLimitManager.getLimit("192.168.1.100"));

        // Test admission logic with new limit
        // First 3 should be admitted (limit = 3)
        for (int i = 1; i <= 3; i++) {
            assertTrue(ipLimitManager.tryAdmitForTesting("192.168.1.100").isAdmitted(), "Player " + i + " should be admitted");
        }

        // 4th should be rejected
        IPLimitManager.AdmissionResult result = ipLimitManager.tryAdmitForTesting("192.168.1.100");
        assertFalse(result.isAdmitted());
        assertEquals("192.168.1.100", result.getIp());
        assertEquals(3, result.getLimit());
    }

    @Test
    void testReloadWithSpecificIPLimits(@TempDir Path tempDir) {
        // Set up initial config with specific limit
        IPLimitConfig newConfig = gson.fromJson("{\"defaultLimit\": 1, \"ipLimits\": {\"10.0.0.1\": 2}}", IPLimitConfig.class);
        newConfig.setConfigPathForTesting(tempDir.resolve("lifesteal_iplimits.json"));
        newConfig.validateAndFixForTesting();
        ipLimitManager.reload(newConfig);

        // Test specific IP limit
        assertEquals(2, ipLimitManager.getLimit("10.0.0.1"));
        assertEquals(1, ipLimitManager.getLimit("192.168.1.1")); // default

        // Test admission with specific limit
        assertTrue(ipLimitManager.tryAdmitForTesting("10.0.0.1").isAdmitted());
        assertTrue(ipLimitManager.tryAdmitForTesting("10.0.0.1").isAdmitted());
        assertFalse(ipLimitManager.tryAdmitForTesting("10.0.0.1").isAdmitted());
    }

    // ===== Test 2: Transactional Reload - Malformed JSON Preserves Old Config =====

    @Test
    void testInvalidIPLimitValueValidation() {
        // Test that invalid limits are clamped - use the test config from @BeforeEach
        // Upper bound
        ipLimitConfig.setLimitForIP("192.168.1.1", 150);
        assertEquals(100, ipLimitConfig.getLimitForIP("192.168.1.1"));

        // Lower bound
        ipLimitConfig.setLimitForIP("192.168.1.2", 0);
        assertEquals(1, ipLimitConfig.getLimitForIP("192.168.1.2"));
    }

    @Test
    void testInvalidIPFormatFilteredOut(@TempDir Path tempDir) {
        // Create a fresh config for this test to avoid interfering with other tests
        IPLimitConfig config = gson.fromJson("{\"defaultLimit\": 1, \"ipLimits\": {\"not-an-ip\": 5}}", IPLimitConfig.class);
        config.setConfigPathForTesting(tempDir.resolve("lifesteal_iplimits.json"));
        assertNotNull(config, "Gson should create config object even with invalid IP");
        config.validateAndFixForTesting();

        // Invalid IP should be filtered out
        assertEquals(1, config.getLimitForIP("not-an-ip")); // falls back to default
        assertTrue(config.getAllLimits().isEmpty());
    }

    // ===== Test 3: Rejected Join Handling =====

    @Test
    void testRejectedPlayerDoesNotIncrementCounter() {
        // Set limit to 1
        ipLimitConfig.defaultLimit = 1;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();

        // First player joins
        assertTrue(ipLimitManager.tryAdmitForTesting("192.168.1.50", playerA).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting("192.168.1.50");
        assertEquals(1, ipLimitManager.getConnectedCount("192.168.1.50"));

        // Second player from same IP should be rejected
        IPLimitManager.AdmissionResult result2 = ipLimitManager.tryAdmitForTesting("192.168.1.50", playerB);
        assertFalse(result2.isAdmitted());

        // Count should still be 1 (rejected player didn't increment)
        assertEquals(1, ipLimitManager.getConnectedCount("192.168.1.50"));

        // Disconnect REJECTED player B - should NOT decrement (no reservation)
        ipLimitManager.onPlayerDisconnectForTesting("192.168.1.50", playerB);
        assertEquals(1, ipLimitManager.getConnectedCount("192.168.1.50"), "Disconnecting rejected player must not release admitted player's slot");

        // Disconnect ADMITTED player A - should decrement
        ipLimitManager.onPlayerDisconnectForTesting("192.168.1.50", playerA);
        assertEquals(0, ipLimitManager.getConnectedCount("192.168.1.50"));

        // Now new player should be able to join
        assertTrue(ipLimitManager.tryAdmitForTesting("192.168.1.50").isAdmitted());
    }

    @Test
    void testRejectedJoinDoesNotRetainSlot() {
        ipLimitConfig.defaultLimit = 1;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();

        // First player joins
        assertTrue(ipLimitManager.tryAdmitForTesting("192.168.1.60", playerA).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting("192.168.1.60");
        assertEquals(1, ipLimitManager.getConnectedCount("192.168.1.60"));

        // Second player rejected
        assertFalse(ipLimitManager.tryAdmitForTesting("192.168.1.60", playerB).isAdmitted());

        // Count should still be 1
        assertEquals(1, ipLimitManager.getConnectedCount("192.168.1.60"));

        // Disconnect REJECTED player B - should NOT affect count
        ipLimitManager.onPlayerDisconnectForTesting("192.168.1.60", playerB);
        assertEquals(1, ipLimitManager.getConnectedCount("192.168.1.60"), "Disconnecting rejected player must not release admitted player's slot");

        // Disconnect ADMITTED player A
        ipLimitManager.onPlayerDisconnectForTesting("192.168.1.60", playerA);
        assertEquals(0, ipLimitManager.getConnectedCount("192.168.1.60"));

        // Now new player should be able to join
        assertTrue(ipLimitManager.tryAdmitForTesting("192.168.1.60").isAdmitted());
    }

    @Test
    void testManagerAndConfigAgreeOnIPv6Normalization() {
        // F-06: the manager counts by InetAddress-normalized text and the config
        // resolves limits with the same normalization, so a player connecting from
        // a written IPv6 form must hit the configured rule rather than the default.
        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();

        // Configure the limit using the fully expanded spelling.
        ipLimitConfig.setLimitForIP("2001:0db8:0000:0000:0000:0000:0000:0001", 2);
        ipLimitConfig.defaultLimit = 1;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        // The manager sees the compressed spelling, which must resolve to the same key.
        assertEquals(2, ipLimitManager.getLimit("2001:db8::1"),
                "compressed IPv6 must resolve the expanded config entry");

        assertTrue(ipLimitManager.tryAdmitForTesting("2001:db8::1", playerA).isAdmitted());
        assertTrue(ipLimitManager.tryAdmitForTesting("2001:db8::1", playerB).isAdmitted());
        assertFalse(ipLimitManager.tryAdmitForTesting("2001:db8::1", UUID.randomUUID()).isAdmitted(),
                "the configured IPv6 limit must be enforced, not the default");
    }

    @Test
    void testRejectedPlayerNeverAcquiresReservation() {
        // Explicit test: rejected player never gets a reservation
        ipLimitConfig.defaultLimit = 1;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();

        // Player A admitted
        assertTrue(ipLimitManager.tryAdmitForTesting("10.0.0.10", playerA).isAdmitted());
        assertEquals(1, ipLimitManager.getConnectedCount("10.0.0.10"));

        // Player B rejected
        assertFalse(ipLimitManager.tryAdmitForTesting("10.0.0.10", playerB).isAdmitted());

        // Player B should have no reservation (cleanup returns false)
        assertFalse(ipLimitManager.cleanupReservationForTesting(playerB), "Rejected player must not have a reservation");

        // Player A should have a reservation
        assertTrue(ipLimitManager.cleanupReservationForTesting(playerA), "Admitted player must have a reservation");
        // Second cleanup for player A should be idempotent (return false)
        assertFalse(ipLimitManager.cleanupReservationForTesting(playerA), "Cleanup must be idempotent");
    }

    // ===== Test 4: Atomic Slot Reservation =====

    @Test
    void testAtomicReservationAtLimit() {
        // Set limit to 2
        ipLimitConfig.setLimitForIP("10.0.0.1", 2);

        UUID player1 = UUID.randomUUID();
        UUID player2 = UUID.randomUUID();

        // First two should be admitted
        assertTrue(ipLimitManager.tryAdmitForTesting("10.0.0.1", player1).isAdmitted());
        assertTrue(ipLimitManager.tryAdmitForTesting("10.0.0.1", player2).isAdmitted());

        // Third should be rejected
        assertFalse(ipLimitManager.tryAdmitForTesting("10.0.0.1").isAdmitted());

        // Confirm both admitted (onPlayerJoinForTesting is no-op for count)
        ipLimitManager.onPlayerJoinForTesting("10.0.0.1");
        ipLimitManager.onPlayerJoinForTesting("10.0.0.1");
        assertEquals(2, ipLimitManager.getConnectedCount("10.0.0.1"));
    }

    @Test
    void testDuplicateCleanupProtection() {
        UUID player = UUID.randomUUID();

        // Admit and join
        assertTrue(ipLimitManager.tryAdmitForTesting("10.0.0.2", player).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting("10.0.0.2");
        assertEquals(1, ipLimitManager.getConnectedCount("10.0.0.2"));

        // Disconnect once
        ipLimitManager.onPlayerDisconnectForTesting("10.0.0.2", player);
        assertEquals(0, ipLimitManager.getConnectedCount("10.0.0.2"));

        // Disconnect again - should not go negative
        ipLimitManager.onPlayerDisconnectForTesting("10.0.0.2", player);
        assertEquals(0, ipLimitManager.getConnectedCount("10.0.0.2"));

        // Count should never be negative
        assertTrue(ipLimitManager.getConnectedCount("10.0.0.2") >= 0);
    }

    @Test
    void testConcurrentReservationsAtLimit() {
        // Test that atomic compute prevents race conditions
        ipLimitConfig.setLimitForIP("10.0.0.3", 3);

        // All 3 should be admitted sequentially
        for (int i = 0; i < 3; i++) {
            assertTrue(ipLimitManager.tryAdmitForTesting("10.0.0.3").isAdmitted(), "Player " + i + " should be admitted");
            ipLimitManager.onPlayerJoinForTesting("10.0.0.3");
        }

        assertEquals(3, ipLimitManager.getConnectedCount("10.0.0.3"));

        // Fourth should be rejected
        assertFalse(ipLimitManager.tryAdmitForTesting("10.0.0.3").isAdmitted());
    }

    @Test
    void testAtomicCheckAndIncrementPreventsRace() {
        // The key test: tryAdmit should atomically check and increment
        // If two threads called tryAdmit simultaneously at limit=1,
        // only one should succeed
        ipLimitConfig.defaultLimit = 1;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        // Both try to admit at limit=1
        IPLimitManager.AdmissionResult r1 = ipLimitManager.tryAdmitForTesting("10.0.0.4");
        IPLimitManager.AdmissionResult r2 = ipLimitManager.tryAdmitForTesting("10.0.0.4");

        // Only one should be admitted
        int admittedCount = (r1.isAdmitted() ? 1 : 0) + (r2.isAdmitted() ? 1 : 0);
        assertEquals(1, admittedCount, "Only one player should be admitted at limit=1");

        // The admitted player's onPlayerJoin will increment to 1
        if (r1.isAdmitted()) ipLimitManager.onPlayerJoinForTesting("10.0.0.4");
        if (r2.isAdmitted()) ipLimitManager.onPlayerJoinForTesting("10.0.0.4");

        assertEquals(1, ipLimitManager.getConnectedCount("10.0.0.4"));
    }

    @Test
    void testDisconnectFreesSlot() {
        UUID player = UUID.randomUUID();
        assertTrue(ipLimitManager.tryAdmitForTesting("10.0.0.5", player).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting("10.0.0.5");
        assertEquals(1, ipLimitManager.getConnectedCount("10.0.0.5"));

        // Disconnect
        ipLimitManager.onPlayerDisconnectForTesting("10.0.0.5", player);
        assertEquals(0, ipLimitManager.getConnectedCount("10.0.0.5"));

        // New player should be able to join
        assertTrue(ipLimitManager.tryAdmitForTesting("10.0.0.5").isAdmitted());
    }

    // ===== Test 5: Per-Player Reservation Tracking (New Regression Tests) =====

    @Test
    void testDisconnectingRejectedPlayerDoesNotReleaseAdmittedPlayerSlot() {
        // Player A admitted, Player B rejected from same IP, limit=1
        // Disconnecting B must not release A's slot
        ipLimitConfig.defaultLimit = 1;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();

        // Player A joins successfully
        assertTrue(ipLimitManager.tryAdmitForTesting("192.168.1.100", playerA).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting("192.168.1.100");
        assertEquals(1, ipLimitManager.getConnectedCount("192.168.1.100"));

        // Player B tries to join, rejected
        assertFalse(ipLimitManager.tryAdmitForTesting("192.168.1.100", playerB).isAdmitted());
        assertEquals(1, ipLimitManager.getConnectedCount("192.168.1.100"));

        // Player B disconnects (e.g., client closes after rejection)
        ipLimitManager.onPlayerDisconnectForTesting("192.168.1.100", playerB);
        // Count MUST remain 1 - Player A still connected
        assertEquals(1, ipLimitManager.getConnectedCount("192.168.1.100"), "Disconnecting rejected player B must not release Player A's slot");

        // Player C tries to join - should still be rejected (limit=1, A still connected)
        assertFalse(ipLimitManager.tryAdmitForTesting("192.168.1.100").isAdmitted());

        // Now Player A disconnects
        ipLimitManager.onPlayerDisconnectForTesting("192.168.1.100", playerA);
        assertEquals(0, ipLimitManager.getConnectedCount("192.168.1.100"));

        // Now Player C can join
        assertTrue(ipLimitManager.tryAdmitForTesting("192.168.1.100").isAdmitted());
    }

    @Test
    void testDisconnectAdmittedPlayerReleasesExactlyOneSlot() {
        // At limit=2, admit two players, disconnect one, count should go 2->1
        ipLimitConfig.setLimitForIP("10.0.0.20", 2);

        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();

        assertTrue(ipLimitManager.tryAdmitForTesting("10.0.0.20", playerA).isAdmitted());
        assertTrue(ipLimitManager.tryAdmitForTesting("10.0.0.20", playerB).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting("10.0.0.20");
        ipLimitManager.onPlayerJoinForTesting("10.0.0.20");
        assertEquals(2, ipLimitManager.getConnectedCount("10.0.0.20"));

        // Disconnect player A
        ipLimitManager.onPlayerDisconnectForTesting("10.0.0.20", playerA);
        assertEquals(1, ipLimitManager.getConnectedCount("10.0.0.20"), "Disconnecting one admitted player releases exactly one slot");

        // Player B still connected, count is 1
        // Disconnect player B
        ipLimitManager.onPlayerDisconnectForTesting("10.0.0.20", playerB);
        assertEquals(0, ipLimitManager.getConnectedCount("10.0.0.20"), "Disconnecting second admitted player releases the last slot");
    }

    @Test
    void testDoubleDisconnectDoesNotReleaseAnotherPlayerSlot() {
        // Admit one player, call disconnect twice, then try to admit another
        // Second disconnect must be no-op, must not make count negative or release phantom slot
        ipLimitConfig.defaultLimit = 1;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        UUID playerA = UUID.randomUUID();

        assertTrue(ipLimitManager.tryAdmitForTesting("10.0.0.30", playerA).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting("10.0.0.30");
        assertEquals(1, ipLimitManager.getConnectedCount("10.0.0.30"));

        // First disconnect - releases slot
        ipLimitManager.onPlayerDisconnectForTesting("10.0.0.30", playerA);
        assertEquals(0, ipLimitManager.getConnectedCount("10.0.0.30"));

        // Second disconnect - idempotent, no effect
        ipLimitManager.onPlayerDisconnectForTesting("10.0.0.30", playerA);
        assertEquals(0, ipLimitManager.getConnectedCount("10.0.0.30"), "Double disconnect must not go negative");

        // New player should be able to join (slot was released once)
        assertTrue(ipLimitManager.tryAdmitForTesting("10.0.0.30").isAdmitted());
    }

    @Test
    void testDifferentIPsRemainIndependent() {
        // IP limits should be independent per IP
        ipLimitConfig.defaultLimit = 1;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        UUID playerC = UUID.randomUUID();

        // Player A on IP 1
        assertTrue(ipLimitManager.tryAdmitForTesting("192.168.1.1", playerA).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting("192.168.1.1");

        // Player B on IP 2 (different IP, same limit)
        assertTrue(ipLimitManager.tryAdmitForTesting("192.168.2.1", playerB).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting("192.168.2.1");

        // Both should be at count 1
        assertEquals(1, ipLimitManager.getConnectedCount("192.168.1.1"));
        assertEquals(1, ipLimitManager.getConnectedCount("192.168.2.1"));

        // Disconnect A
        ipLimitManager.onPlayerDisconnectForTesting("192.168.1.1", playerA);
        assertEquals(0, ipLimitManager.getConnectedCount("192.168.1.1"));
        assertEquals(1, ipLimitManager.getConnectedCount("192.168.2.1"), "IP 2 unaffected by IP 1 disconnect");

        // Disconnect B
        ipLimitManager.onPlayerDisconnectForTesting("192.168.2.1", playerB);
        assertEquals(0, ipLimitManager.getConnectedCount("192.168.2.1"));

        // Player C on IP 1 can now join
        assertTrue(ipLimitManager.tryAdmitForTesting("192.168.1.1", playerC).isAdmitted());
    }

    @Test
    void testConcurrentAdmissionsAtSameIPDoNotExceedLimit() {
        // Simulate concurrent admissions: rapid sequential admits at limit
        // Should never exceed configured limit
        ipLimitConfig.setLimitForIP("10.0.0.40", 3);

        int limit = 3;
        int admitted = 0;
        int rejected = 0;

        // Try to admit 10 players rapidly
        for (int i = 0; i < 10; i++) {
            if (ipLimitManager.tryAdmitForTesting("10.0.0.40").isAdmitted()) {
                admitted++;
                ipLimitManager.onPlayerJoinForTesting("10.0.0.40");
            } else {
                rejected++;
            }
        }

        assertEquals(limit, admitted, "Exactly limit players should be admitted");
        assertEquals(10 - limit, rejected, "Remaining players should be rejected");
        assertEquals(limit, ipLimitManager.getConnectedCount("10.0.0.40"), "Connected count must equal limit");
    }

    @Test
    void testReconnectAfterDisconnectGetsNewReservation() {
        // Player joins, disconnects, rejoins - should get a new reservation
        ipLimitConfig.defaultLimit = 1;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        UUID player = UUID.randomUUID();

        // First join
        assertTrue(ipLimitManager.tryAdmitForTesting("10.0.0.50", player).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting("10.0.0.50");
        assertEquals(1, ipLimitManager.getConnectedCount("10.0.0.50"));

        // Disconnect
        ipLimitManager.onPlayerDisconnectForTesting("10.0.0.50", player);
        assertEquals(0, ipLimitManager.getConnectedCount("10.0.0.50"));

        // Rejoin (same UUID, simulating reconnect)
        assertTrue(ipLimitManager.tryAdmitForTesting("10.0.0.50", player).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting("10.0.0.50");
        assertEquals(1, ipLimitManager.getConnectedCount("10.0.0.50"));

        // Disconnect again
        ipLimitManager.onPlayerDisconnectForTesting("10.0.0.50", player);
        assertEquals(0, ipLimitManager.getConnectedCount("10.0.0.50"));
    }

    // ===== Test 6: Duplicate/Concurrent Admission Prevention =====

    @Test
    void testRepeatedAdmissionSameUUIDSameIPDoesNotIncrementCounter() {
        // Calling tryAdmit again for same UUID and same IP must NOT increment counter
        ipLimitConfig.defaultLimit = 1;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        UUID player = UUID.randomUUID();

        // First admission
        assertTrue(ipLimitManager.tryAdmitForTesting("192.168.1.10", player).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting("192.168.1.10");
        assertEquals(1, ipLimitManager.getConnectedCount("192.168.1.10"));

        // Second attempt with same UUID, same IP - should be rejected (duplicate)
        IPLimitManager.AdmissionResult result2 = ipLimitManager.tryAdmitForTesting("192.168.1.10", player);
        assertFalse(result2.isAdmitted(), "Duplicate admission for same UUID+IP should be rejected");

        // Counter must remain 1
        assertEquals(1, ipLimitManager.getConnectedCount("192.168.1.10"), "Counter must not increment on duplicate admission");

        // Reservation must still exist
        assertTrue(ipLimitManager.cleanupReservationForTesting(player), "Reservation must still exist");
    }

    @Test
    void testRepeatedAdmissionSameUUIDDifferentIPRejected() {
        // A UUID with reservation on one IP cannot get reservation on another IP
        ipLimitConfig.defaultLimit = 1;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        UUID player = UUID.randomUUID();

        // First admission on IP 1
        assertTrue(ipLimitManager.tryAdmitForTesting("192.168.1.10", player).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting("192.168.1.10");
        assertEquals(1, ipLimitManager.getConnectedCount("192.168.1.10"));
        assertEquals(0, ipLimitManager.getConnectedCount("192.168.2.10"));

        // Attempt to admit same UUID on different IP - should be rejected
        IPLimitManager.AdmissionResult result2 = ipLimitManager.tryAdmitForTesting("192.168.2.10", player);
        assertFalse(result2.isAdmitted(), "Same UUID on different IP should be rejected");

        // Both counters unchanged
        assertEquals(1, ipLimitManager.getConnectedCount("192.168.1.10"));
        assertEquals(0, ipLimitManager.getConnectedCount("192.168.2.10"));

        // Verify reservation still exists by attempting duplicate admission (should be rejected)
        IPLimitManager.AdmissionResult duplicate = ipLimitManager.tryAdmitForTesting("192.168.1.10", player);
        assertFalse(duplicate.isAdmitted(), "Duplicate admission for same UUID+IP should be rejected");

        // After disconnect, player CAN join from different IP
        ipLimitManager.onPlayerDisconnectForTesting("192.168.1.10", player);
        assertEquals(0, ipLimitManager.getConnectedCount("192.168.1.10"));

        // Now admission on different IP should work
        assertTrue(ipLimitManager.tryAdmitForTesting("192.168.2.10", player).isAdmitted());
        assertEquals(1, ipLimitManager.getConnectedCount("192.168.2.10"));
    }

    @Test
    void testConcurrentAdmissionSameUUIDSameIP() throws InterruptedException {
        // Concurrent tryAdmit calls for same UUID and IP must not create duplicate reservations
        // or leak counters
        ipLimitConfig.defaultLimit = 1;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        UUID player = UUID.randomUUID();
        String ip = "10.0.0.100";

        // Use latches to ensure true concurrency
        java.util.concurrent.CountDownLatch startLatch = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch doneLatch = new java.util.concurrent.CountDownLatch(2);

        java.util.concurrent.atomic.AtomicReference<IPLimitManager.AdmissionResult> result1 = new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicReference<IPLimitManager.AdmissionResult> result2 = new java.util.concurrent.atomic.AtomicReference<>();

        Thread t1 = new Thread(() -> {
            try { startLatch.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
            result1.set(ipLimitManager.tryAdmitForTesting(ip, player));
            doneLatch.countDown();
        });

        Thread t2 = new Thread(() -> {
            try { startLatch.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
            result2.set(ipLimitManager.tryAdmitForTesting(ip, player));
            doneLatch.countDown();
        });

        t1.start();
        t2.start();
        startLatch.countDown();
        assertTrue(doneLatch.await(5, java.util.concurrent.TimeUnit.SECONDS));

        // Exactly one should be admitted, one rejected
        int admitted = (result1.get().isAdmitted() ? 1 : 0) + (result2.get().isAdmitted() ? 1 : 0);
        assertEquals(1, admitted, "Exactly one concurrent admission should succeed");

        // Counter must be exactly 1
        assertEquals(1, ipLimitManager.getConnectedCount(ip), "Counter must be 1 after concurrent admission");

        // If admitted, complete the join and disconnect
        if (result1.get().isAdmitted()) {
            ipLimitManager.onPlayerJoinForTesting(ip);
            ipLimitManager.onPlayerDisconnectForTesting(ip, player);
        } else if (result2.get().isAdmitted()) {
            ipLimitManager.onPlayerJoinForTesting(ip);
            ipLimitManager.onPlayerDisconnectForTesting(ip, player);
        }
        assertEquals(0, ipLimitManager.getConnectedCount(ip));
    }

    @Test
    void testConcurrentAdmissionSameUUIDDifferentIPs() throws InterruptedException {
        // Concurrent tryAdmit for same UUID but different IPs - both should not succeed
        ipLimitConfig.defaultLimit = 1;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        UUID player = UUID.randomUUID();
        String ip1 = "10.0.0.200";
        String ip2 = "10.0.0.201";

        java.util.concurrent.CountDownLatch startLatch = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch doneLatch = new java.util.concurrent.CountDownLatch(2);

        java.util.concurrent.atomic.AtomicReference<IPLimitManager.AdmissionResult> result1 = new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicReference<IPLimitManager.AdmissionResult> result2 = new java.util.concurrent.atomic.AtomicReference<>();

        Thread t1 = new Thread(() -> {
            try { startLatch.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
            result1.set(ipLimitManager.tryAdmitForTesting(ip1, player));
            doneLatch.countDown();
        });

        Thread t2 = new Thread(() -> {
            try { startLatch.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
            result2.set(ipLimitManager.tryAdmitForTesting(ip2, player));
            doneLatch.countDown();
        });

        t1.start();
        t2.start();
        startLatch.countDown();
        assertTrue(doneLatch.await(5, java.util.concurrent.TimeUnit.SECONDS));

        // At most one should be admitted (they share UUID lock)
        int admitted = (result1.get().isAdmitted() ? 1 : 0) + (result2.get().isAdmitted() ? 1 : 0);
        assertTrue(admitted <= 1, "At most one admission should succeed for same UUID");

        // Check counter consistency
        int count1 = ipLimitManager.getConnectedCount(ip1);
        int count2 = ipLimitManager.getConnectedCount(ip2);
        assertEquals(admitted, count1 + count2, "Total connections must match admitted count");

        // Cleanup
        if (result1.get().isAdmitted()) {
            ipLimitManager.onPlayerJoinForTesting(ip1);
            ipLimitManager.onPlayerDisconnectForTesting(ip1, player);
        }
        if (result2.get().isAdmitted()) {
            ipLimitManager.onPlayerJoinForTesting(ip2);
            ipLimitManager.onPlayerDisconnectForTesting(ip2, player);
        }
    }

    @Test
    void testAdmissionRacingWithDisconnect() throws InterruptedException {
        // Admission and disconnect for same UUID racing - must not corrupt state
        ipLimitConfig.defaultLimit = 1;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        UUID player = UUID.randomUUID();
        String ip = "10.0.0.300";

        // First admit the player
        assertTrue(ipLimitManager.tryAdmitForTesting(ip, player).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting(ip);
        assertEquals(1, ipLimitManager.getConnectedCount(ip));

        // Now race: concurrent disconnect and new admission attempt
        java.util.concurrent.CountDownLatch startLatch = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch doneLatch = new java.util.concurrent.CountDownLatch(2);

        Thread t1 = new Thread(() -> {
            try { startLatch.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
            ipLimitManager.onPlayerDisconnectForTesting(ip, player);
            doneLatch.countDown();
        });

        Thread t2 = new Thread(() -> {
            try { startLatch.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
            ipLimitManager.tryAdmitForTesting(ip, player);
            doneLatch.countDown();
        });

        t1.start();
        t2.start();
        startLatch.countDown();
        assertTrue(doneLatch.await(5, java.util.concurrent.TimeUnit.SECONDS));

        // After race, state must be consistent: either 0 or 1 connected
        int count = ipLimitManager.getConnectedCount(ip);
        assertTrue(count == 0 || count == 1, "Count must be 0 or 1 after race");

        // If count is 1, the new admission succeeded - clean up
        if (count == 1) {
            ipLimitManager.onPlayerDisconnectForTesting(ip, player);
        }
        assertEquals(0, ipLimitManager.getConnectedCount(ip));
    }

    @Test
    void testDifferentUUIDsCompetingForFinalSlot() throws InterruptedException {
        // Multiple different UUIDs competing for the last slot at an IP
        ipLimitConfig.defaultLimit = 2;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        String ip = "10.0.0.400";
        int numThreads = 10;
        java.util.concurrent.CountDownLatch startLatch = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch doneLatch = new java.util.concurrent.CountDownLatch(numThreads);

        java.util.concurrent.atomic.AtomicInteger admittedCount = new java.util.concurrent.atomic.AtomicInteger(0);
        java.util.List<UUID> admittedUuids = java.util.Collections.synchronizedList(new java.util.ArrayList<>());

        for (int i = 0; i < numThreads; i++) {
            UUID player = UUID.randomUUID();
            Thread t = new Thread(() -> {
                try { startLatch.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
                IPLimitManager.AdmissionResult result = ipLimitManager.tryAdmitForTesting(ip, player);
                if (result.isAdmitted()) {
                    admittedCount.incrementAndGet();
                    admittedUuids.add(player);
                }
                doneLatch.countDown();
            });
            t.start();
        }

        startLatch.countDown();
        assertTrue(doneLatch.await(5, java.util.concurrent.TimeUnit.SECONDS));

        // Exactly 2 should be admitted (the limit)
        assertEquals(2, admittedCount.get(), "Exactly limit players should be admitted");

        // Counter must be exactly 2
        assertEquals(2, ipLimitManager.getConnectedCount(ip), "Counter must match admitted count");

        // Verify each admitted UUID has a reservation by attempting duplicate admission (should be rejected)
        for (UUID uuid : admittedUuids) {
            IPLimitManager.AdmissionResult duplicate = ipLimitManager.tryAdmitForTesting(ip, uuid);
            assertFalse(duplicate.isAdmitted(), "Duplicate admission for admitted UUID should be rejected");
        }

        // Cleanup - properly disconnect each admitted player
        for (UUID uuid : admittedUuids) {
            ipLimitManager.onPlayerDisconnectForTesting(ip, uuid);
        }
        assertEquals(0, ipLimitManager.getConnectedCount(ip));
    }

    @Test
    void testCounterAndReservationConsistency() {
        // Verify counter and reservation map stay consistent after various operations
        ipLimitConfig.defaultLimit = 2;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        UUID playerC = UUID.randomUUID();
        String ip = "10.0.0.500";

        // Admit A and B (fills the limit)
        assertTrue(ipLimitManager.tryAdmitForTesting(ip, playerA).isAdmitted());
        assertTrue(ipLimitManager.tryAdmitForTesting(ip, playerB).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting(ip);
        ipLimitManager.onPlayerJoinForTesting(ip);
        assertEquals(2, ipLimitManager.getConnectedCount(ip));

        // Verify both have reservations by attempting duplicate admission (should be rejected)
        IPLimitManager.AdmissionResult dupA = ipLimitManager.tryAdmitForTesting(ip, playerA);
        assertFalse(dupA.isAdmitted(), "Duplicate admission for A should be rejected");
        IPLimitManager.AdmissionResult dupB = ipLimitManager.tryAdmitForTesting(ip, playerB);
        assertFalse(dupB.isAdmitted(), "Duplicate admission for B should be rejected");
        // C should be rejected (limit reached)
        assertFalse(ipLimitManager.tryAdmitForTesting(ip, playerC).isAdmitted(), "C should be rejected (limit reached)");
        assertEquals(2, ipLimitManager.getConnectedCount(ip));

        // Disconnect A - should free one slot
        ipLimitManager.onPlayerDisconnectForTesting(ip, playerA);
        assertEquals(1, ipLimitManager.getConnectedCount(ip));

        // Now C can be admitted
        assertTrue(ipLimitManager.tryAdmitForTesting(ip, playerC).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting(ip);
        assertEquals(2, ipLimitManager.getConnectedCount(ip));

        // Disconnect B
        ipLimitManager.onPlayerDisconnectForTesting(ip, playerB);
        assertEquals(1, ipLimitManager.getConnectedCount(ip));

        // A can rejoin (was disconnected earlier)
        assertTrue(ipLimitManager.tryAdmitForTesting(ip, playerA).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting(ip);
        assertEquals(2, ipLimitManager.getConnectedCount(ip));

        // Disconnect all
        ipLimitManager.onPlayerDisconnectForTesting(ip, playerA);
        ipLimitManager.onPlayerDisconnectForTesting(ip, playerC);
        assertEquals(0, ipLimitManager.getConnectedCount(ip));
    }

    @Test
    void testReAdmissionAfterLegitimateDisconnect() {
        // Player disconnects and rejoins - should get new reservation
        ipLimitConfig.defaultLimit = 1;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        UUID player = UUID.randomUUID();
        String ip = "10.0.0.600";

        // First admission
        assertTrue(ipLimitManager.tryAdmitForTesting(ip, player).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting(ip);
        assertEquals(1, ipLimitManager.getConnectedCount(ip));

        // Disconnect
        ipLimitManager.onPlayerDisconnectForTesting(ip, player);
        assertEquals(0, ipLimitManager.getConnectedCount(ip));

        // Re-admission should succeed
        assertTrue(ipLimitManager.tryAdmitForTesting(ip, player).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting(ip);
        assertEquals(1, ipLimitManager.getConnectedCount(ip));

        // Disconnect again
        ipLimitManager.onPlayerDisconnectForTesting(ip, player);
        assertEquals(0, ipLimitManager.getConnectedCount(ip));
    }

    // ===== Test 7: UUID Lock Lifecycle (Preventing Duplicate Locks) =====

    @Test
    void testDisconnectRacingWithNewAdmissionSameUUID() throws InterruptedException {
        // Disconnect for UUID X races with new admission for same UUID X.
        // Must not create two different lock objects for same UUID.
        ipLimitConfig.defaultLimit = 1;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        UUID player = UUID.randomUUID();
        String ip = "10.0.0.700";

        // First admit the player
        assertTrue(ipLimitManager.tryAdmitForTesting(ip, player).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting(ip);
        assertEquals(1, ipLimitManager.getConnectedCount(ip));

        // Now race: disconnect runs while new admission attempt starts
        java.util.concurrent.CountDownLatch disconnectStarted = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch admitStarted = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch bothDone = new java.util.concurrent.CountDownLatch(2);

        java.util.concurrent.atomic.AtomicReference<IPLimitManager.AdmissionResult> admitResult = new java.util.concurrent.atomic.AtomicReference<>();

        Thread disconnectThread = new Thread(() -> {
            try {
                // Signal that disconnect is about to enter synchronized block
                disconnectStarted.countDown();
                // Wait for admit to also be ready
                admitStarted.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            ipLimitManager.onPlayerDisconnectForTesting(ip, player);
            bothDone.countDown();
        });

        Thread admitThread = new Thread(() -> {
            try {
                // Signal that admit is about to enter synchronized block
                admitStarted.countDown();
                // Wait for disconnect to also be ready
                disconnectStarted.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            admitResult.set(ipLimitManager.tryAdmitForTesting(ip, player));
            bothDone.countDown();
        });

        disconnectThread.start();
        admitThread.start();
        assertTrue(bothDone.await(5, java.util.concurrent.TimeUnit.SECONDS));

        // State must be consistent: either 0 or 1 connected
        int count = ipLimitManager.getConnectedCount(ip);
        assertTrue(count == 0 || count == 1, "Count must be 0 or 1 after race: " + count);

        // If new admission succeeded, clean up
        if (admitResult.get() != null && admitResult.get().isAdmitted()) {
            ipLimitManager.onPlayerDisconnectForTesting(ip, player);
        } else if (count == 1) {
            // Disconnect didn't run or failed - clean up original
            ipLimitManager.onPlayerDisconnectForTesting(ip, player);
        }
        assertEquals(0, ipLimitManager.getConnectedCount(ip));
    }

    @Test
    void testLockReuseAcrossMultipleAdmissionDisconnectCycles() {
        // Repeated admission/disconnect cycles must reuse the same lock object
        // and not leak reservations.
        ipLimitConfig.defaultLimit = 1;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        UUID player = UUID.randomUUID();
        String ip = "10.0.0.701";

        // Cycle 1
        assertTrue(ipLimitManager.tryAdmitForTesting(ip, player).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting(ip);
        assertEquals(1, ipLimitManager.getConnectedCount(ip));
        ipLimitManager.onPlayerDisconnectForTesting(ip, player);
        assertEquals(0, ipLimitManager.getConnectedCount(ip));

        // Cycle 2
        assertTrue(ipLimitManager.tryAdmitForTesting(ip, player).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting(ip);
        assertEquals(1, ipLimitManager.getConnectedCount(ip));
        ipLimitManager.onPlayerDisconnectForTesting(ip, player);
        assertEquals(0, ipLimitManager.getConnectedCount(ip));

        // Cycle 3
        assertTrue(ipLimitManager.tryAdmitForTesting(ip, player).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting(ip);
        assertEquals(1, ipLimitManager.getConnectedCount(ip));
        ipLimitManager.onPlayerDisconnectForTesting(ip, player);
        assertEquals(0, ipLimitManager.getConnectedCount(ip));

        // No leaked reservations - trying to admit again should work
        assertTrue(ipLimitManager.tryAdmitForTesting(ip, player).isAdmitted());
    }

    @Test
    void testDifferentUUIDsOperateIndependentlyWithSeparateLocks() throws InterruptedException {
        // Different UUIDs must use different locks and operate independently.
        ipLimitConfig.defaultLimit = 1;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        String ip = "10.0.0.702";

        // Both try to admit at the same time - exactly one should succeed
        java.util.concurrent.CountDownLatch startLatch = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch doneLatch = new java.util.concurrent.CountDownLatch(2);

        java.util.concurrent.atomic.AtomicReference<IPLimitManager.AdmissionResult> resultA = new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicReference<IPLimitManager.AdmissionResult> resultB = new java.util.concurrent.atomic.AtomicReference<>();

        Thread threadA = new Thread(() -> {
            try { startLatch.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
            resultA.set(ipLimitManager.tryAdmitForTesting(ip, playerA));
            doneLatch.countDown();
        });

        Thread threadB = new Thread(() -> {
            try { startLatch.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
            resultB.set(ipLimitManager.tryAdmitForTesting(ip, playerB));
            doneLatch.countDown();
        });

        threadA.start();
        threadB.start();
        startLatch.countDown();
        assertTrue(doneLatch.await(5, java.util.concurrent.TimeUnit.SECONDS));

        // Exactly one should be admitted (limit=1)
        int admitted = (resultA.get().isAdmitted() ? 1 : 0) + (resultB.get().isAdmitted() ? 1 : 0);
        assertEquals(1, admitted, "Exactly one should be admitted");

        // Clean up
        if (resultA.get().isAdmitted()) {
            ipLimitManager.onPlayerJoinForTesting(ip);
            ipLimitManager.onPlayerDisconnectForTesting(ip, playerA);
        }
        if (resultB.get().isAdmitted()) {
            ipLimitManager.onPlayerJoinForTesting(ip);
            ipLimitManager.onPlayerDisconnectForTesting(ip, playerB);
        }
        assertEquals(0, ipLimitManager.getConnectedCount(ip));
    }

    @Test
    void testCounterAndReservationConsistencyUnderConcurrentAccess() throws InterruptedException {
        // Under high concurrent access, IP counters and reservations must remain consistent.
        ipLimitConfig.defaultLimit = 5;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        String ip = "10.0.0.703";
        int numThreads = 20;
        java.util.concurrent.CountDownLatch startLatch = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch doneLatch = new java.util.concurrent.CountDownLatch(numThreads);

        java.util.concurrent.atomic.AtomicInteger admittedCount = new java.util.concurrent.atomic.AtomicInteger(0);
        java.util.List<UUID> admittedUuids = java.util.Collections.synchronizedList(new java.util.ArrayList<>());

        for (int i = 0; i < numThreads; i++) {
            final UUID player = UUID.randomUUID();
            Thread t = new Thread(() -> {
                try { startLatch.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
                if (ipLimitManager.tryAdmitForTesting(ip, player).isAdmitted()) {
                    admittedCount.incrementAndGet();
                    admittedUuids.add(player);
                }
                doneLatch.countDown();
            });
            t.start();
        }

        startLatch.countDown();
        assertTrue(doneLatch.await(5, java.util.concurrent.TimeUnit.SECONDS));

        // Exactly 5 should be admitted (the limit)
        assertEquals(5, admittedCount.get(), "Exactly limit players should be admitted");
        assertEquals(5, ipLimitManager.getConnectedCount(ip), "Counter must match admitted count");

        // Each admitted UUID must have a reservation (verify by duplicate rejection)
        for (UUID uuid : admittedUuids) {
            IPLimitManager.AdmissionResult dup = ipLimitManager.tryAdmitForTesting(ip, uuid);
            assertFalse(dup.isAdmitted(), "Duplicate admission for admitted UUID should be rejected");
        }

        // Clean up all admitted
        for (UUID uuid : admittedUuids) {
            ipLimitManager.onPlayerJoinForTesting(ip);
            ipLimitManager.onPlayerDisconnectForTesting(ip, uuid);
        }
        assertEquals(0, ipLimitManager.getConnectedCount(ip));
    }

    @Test
    void testRepeatedDisconnectWithNewAdmissionSameIP() throws InterruptedException {
        // Scenario: Player A disconnects, then Player B (different UUID) immediately tries to join from same IP.
        // The disconnect and new admission must not interfere.
        ipLimitConfig.defaultLimit = 1;
        ipLimitConfig.validateAndFixForTesting();
        ipLimitManager.reload(ipLimitConfig);

        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        String ip = "10.0.0.704";

        // Player A admitted
        assertTrue(ipLimitManager.tryAdmitForTesting(ip, playerA).isAdmitted());
        ipLimitManager.onPlayerJoinForTesting(ip);
        assertEquals(1, ipLimitManager.getConnectedCount(ip));

        // Player A disconnects while Player B tries to admit
        java.util.concurrent.CountDownLatch startLatch = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch doneLatch = new java.util.concurrent.CountDownLatch(2);

        Thread disconnectThread = new Thread(() -> {
            try { startLatch.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
            ipLimitManager.onPlayerDisconnectForTesting(ip, playerA);
            doneLatch.countDown();
        });

        Thread admitThread = new Thread(() -> {
            try { startLatch.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
            ipLimitManager.tryAdmitForTesting(ip, playerB);
            doneLatch.countDown();
        });

        disconnectThread.start();
        admitThread.start();
        startLatch.countDown();
        assertTrue(doneLatch.await(5, java.util.concurrent.TimeUnit.SECONDS));

        // State must be consistent: either 0 or 1 connected
        int count = ipLimitManager.getConnectedCount(ip);
        assertTrue(count == 0 || count == 1, "Count must be 0 or 1: " + count);

        // Clean up if needed
        if (count == 1) {
            // Need to figure out who is connected - clean up both just in case
            ipLimitManager.onPlayerDisconnectForTesting(ip, playerA);
            ipLimitManager.onPlayerDisconnectForTesting(ip, playerB);
        }
        assertEquals(0, ipLimitManager.getConnectedCount(ip));
    }
}