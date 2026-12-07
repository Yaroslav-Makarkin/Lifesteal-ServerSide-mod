package com.jarda.lifesteal;

import com.jarda.lifesteal.config.IPLimitConfig;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Manages per-IP concurrent player limits.
 * Tracks connected players by IP and enforces limits on join.
 */
public class IPLimitManager {

    private static final Logger LOGGER = LoggerFactory.getLogger("lifesteal-iplimit");

    // Number of lock stripes - must be power of 2 for efficient indexing
    // 128 stripes provides good concurrency while bounding memory
    private static final int LOCK_STRIPES = 128;

    private final AtomicReference<IPLimitConfig> config;
    // Package-private for testing
    // Tracks IP -> count of admitted players
    final Map<String, Integer> connectedPlayersByIP = new ConcurrentHashMap<>();
    // Tracks player UUID -> IP they reserved (for idempotent disconnect)
    final Map<UUID, String> playerReservations = new ConcurrentHashMap<>();
    // Striped locks for UUID synchronization - bounds memory while providing good concurrency
    final Object[] uuidLocks = new Object[LOCK_STRIPES];

    public IPLimitManager(IPLimitConfig config) {
        this.config = new AtomicReference<>(config);
        // Initialize lock stripes
        for (int i = 0; i < LOCK_STRIPES; i++) {
            uuidLocks[i] = new Object();
        }
    }

    /**
     * Spreads the hash to improve distribution across lock stripes.
     * Standard Java hash spreading technique (used in ConcurrentHashMap).
     */
    private static int spreadHash(int h) {
        h ^= (h >>> 20) ^ (h >>> 12);
        return h ^ (h >>> 7) ^ (h >>> 4);
    }

    /**
     * Checks if a player with the given IP can join.
     * Called before the player is fully added to the server.
     *
     * @param player the player attempting to join
     * @return true if allowed, false if limit exceeded
     */
    public boolean canJoin(ServerPlayer player) {
        String ip = getPlayerIP(player);
        if (ip == null) {
            LOGGER.warn("Nelze určit IP adresu hráče {}, připojení povoleno", player.getName().getString());
            return true; // Fail open if we can't determine IP
        }

        int currentCount = connectedPlayersByIP.getOrDefault(ip, 0);
        int limit = config.get().getLimitForIP(ip);

        if (currentCount >= limit) {
            LOGGER.warn("Hráč {} (IP: {}) odmítnut - překročen limit {}/{}", player.getName().getString(), ip, currentCount, limit);
            return false;
        }

        return true;
    }

    /**
     * Atomically checks if a player can join and reserves a slot.
     * Returns an AdmissionResult indicating whether the player was admitted,
     * rejected, or if there was an error.
     *
     * @param player the player attempting to join
     * @return AdmissionResult with the admission decision
     */
    public AdmissionResult tryAdmit(ServerPlayer player) {
        String ip = getPlayerIP(player);
        if (ip == null) {
            LOGGER.warn("Nelze určit IP adresu hráče {}, připojení povoleno", player.getName().getString());
            return AdmissionResult.admitted();
        }

        IPLimitConfig currentConfig = config.get();
        int limit = currentConfig.getLimitForIP(ip);
        UUID playerUuid = player.getUUID();

        // Get the striped lock for this UUID
        Object uuidLock = uuidLocks[spreadHash(playerUuid.hashCode()) & (LOCK_STRIPES - 1)];

        synchronized (uuidLock) {
            // Check if this UUID already has a reservation
            String existingReservation = playerReservations.get(playerUuid);
            if (existingReservation != null) {
                if (existingReservation.equals(ip)) {
                    // Same UUID, same IP - already admitted, reject duplicate attempt
                    // (Don't increment counter, don't create new reservation)
                    LOGGER.debug("Hráč {} (UUID: {}) se pokouší znovu připojit ze stejné IP: {}, odmítnuto duplicitní",
                            player.getName().getString(), playerUuid, ip);
                    return AdmissionResult.rejected(ip, limit);
                } else {
                    // Same UUID, different IP - cannot hold reservations on two IPs
                    LOGGER.warn("Hráč {} (UUID: {}) se pokouší připojit z jiné IP: {} (má rezervaci na: {}), odmítnuto",
                            player.getName().getString(), playerUuid, ip, existingReservation);
                    return AdmissionResult.rejected(ip, limit);
                }
            }

            // No existing reservation - try to atomically increment IP counter
            final int[] oldCount = new int[1];
            Integer newCount = connectedPlayersByIP.compute(ip, (key, count) -> {
                int current = (count == null ? 0 : count);
                oldCount[0] = current;
                if (current >= limit) {
                    return current; // Return unchanged to signal rejection
                }
                return current + 1; // Increment and admit
            });

            // If count didn't change, we were at or over limit
            if (newCount == oldCount[0]) {
                return AdmissionResult.rejected(ip, limit);
            }

            // Successfully incremented IP counter, now record reservation
            playerReservations.put(playerUuid, ip);
            return AdmissionResult.admitted();
        }
    }

    /**
     * Confirms a player join after successful admission.
     * Must be called after tryAdmit returns admitted.
     */
    public void onPlayerJoin(ServerPlayer player) {
        String ip = getPlayerIP(player);
        if (ip == null) {
            return;
        }

        // Count was already incremented by tryAdmit, just log
        int newCount = connectedPlayersByIP.getOrDefault(ip, 0);
        int limit = config.get().getLimitForIP(ip);
        LOGGER.debug("Hráč {} (IP: {}) připojen, počet z IP: {}/{}", player.getName().getString(), ip, newCount, limit);
    }

    /**
     * Unregisters a player on disconnect.
     * Frees a slot for the IP only if that player had a reservation.
     * Idempotent: repeated calls for the same player release at most one slot.
     */
    public void onPlayerDisconnect(ServerPlayer player) {
        String ip = getPlayerIP(player);
        UUID playerUuid = player.getUUID();

        // Get the striped lock for this UUID
        Object uuidLock = uuidLocks[spreadHash(playerUuid.hashCode()) & (LOCK_STRIPES - 1)];

        synchronized (uuidLock) {
            boolean hadReservation;
            if (ip == null) {
                // Even if IP is null, try to clean up reservation by UUID
                hadReservation = cleanupReservation(playerUuid);
            } else {
                // Only release slot if this player had a reservation for this IP
                hadReservation = cleanupReservation(playerUuid, ip);
                if (hadReservation) {
                    connectedPlayersByIP.compute(ip, (key, count) -> {
                        if (count == null || count <= 1) {
                            return null;
                        }
                        return count - 1;
                    });
                }
            }

            if (hadReservation) {
                if (ip != null) {
                    Integer newCount = connectedPlayersByIP.get(ip);
                    LOGGER.debug("Hráč {} (IP: {}) odpojen, uvolněn slot, zbývající z IP: {}", player.getName().getString(), ip, newCount != null ? newCount : 0);
                } else {
                    LOGGER.debug("Hráč {} (UUID: {}) odpojen, uvolněn slot (IP neznámé)", player.getName().getString(), playerUuid);
                }
            } else {
                if (ip != null) {
                    LOGGER.debug("Hráč {} (IP: {}) odpojen, neměl rezervaci, počet z IP beze změny: {}", player.getName().getString(), ip, connectedPlayersByIP.getOrDefault(ip, 0));
                } else {
                    LOGGER.debug("Hráč {} (UUID: {}) odpojen, neměl rezervaci", player.getName().getString(), playerUuid);
                }
            }
        }
    }

    /**
     * Removes a player's reservation atomically.
     * Returns true if the player had a reservation for the given IP (or any IP if ip is null).
     * Idempotent: repeated calls return false after the first successful cleanup.
     */
    private boolean cleanupReservation(UUID playerUuid, String expectedIp) {
        String reservedIp = playerReservations.remove(playerUuid);
        return reservedIp != null && (expectedIp == null || reservedIp.equals(expectedIp));
    }

    /**
     * Removes a player's reservation by UUID only (used when IP is unknown).
     * Returns true if the player had a reservation.
     */
    private boolean cleanupReservation(UUID playerUuid) {
        return playerReservations.remove(playerUuid) != null;
    }

    /**
     * Gets the IP address of a player as a normalized string.
     */
    public String getPlayerIP(ServerPlayer player) {
        ServerGamePacketListenerImpl connection = player.connection;
        if (connection == null) {
            return null;
        }

        try {
            return connection.getRemoteAddress() instanceof java.net.InetSocketAddress addr
                    ? InetAddress.getByName(addr.getAddress().getHostAddress()).getHostAddress()
                    : null;
        } catch (UnknownHostException e) {
            LOGGER.warn("Nelze převést IP adresu hráče {}: {}", player.getName().getString(), e.getMessage());
            return null;
        }
    }

    /**
     * Gets the current number of connected players for an IP.
     */
    public int getConnectedCount(String ip) {
        String normalized;
        try {
            normalized = InetAddress.getByName(ip).getHostAddress();
        } catch (UnknownHostException e) {
            normalized = ip;
        }
        return connectedPlayersByIP.getOrDefault(normalized, 0);
    }

    /**
     * Gets the limit for an IP.
     */
    public int getLimit(String ip) {
        return config.get().getLimitForIP(ip);
    }

    /**
     * Test helper: simulates the atomic tryAdmit logic for a given IP without a ServerPlayer.
     * Uses a synthetic UUID to track per-player reservations.
     * Package-private for testing.
     */
    AdmissionResult tryAdmitForTesting(String ip) {
        return tryAdmitForTesting(ip, UUID.randomUUID());
    }

    /**
     * Test helper: simulates the atomic tryAdmit logic for a given IP with a specific player UUID.
     * Package-private for testing.
     */
    AdmissionResult tryAdmitForTesting(String ip, UUID playerUuid) {
        IPLimitConfig currentConfig = config.get();
        int limit = currentConfig.getLimitForIP(ip);

        // Get the striped lock for this UUID (same as production code)
        Object uuidLock = uuidLocks[spreadHash(playerUuid.hashCode()) & (LOCK_STRIPES - 1)];

        synchronized (uuidLock) {
            // Check if this UUID already has a reservation
            String existingReservation = playerReservations.get(playerUuid);
            if (existingReservation != null) {
                if (existingReservation.equals(ip)) {
                    // Same UUID, same IP - already admitted, reject duplicate attempt
                    return AdmissionResult.rejected(ip, limit);
                } else {
                    // Same UUID, different IP - cannot hold reservations on two IPs
                    return AdmissionResult.rejected(ip, limit);
                }
            }

            // No existing reservation - try to atomically increment IP counter
            final int[] oldCount = new int[1];
            Integer newCount = connectedPlayersByIP.compute(ip, (key, count) -> {
                int current = (count == null ? 0 : count);
                oldCount[0] = current;
                if (current >= limit) {
                    return current;
                }
                return current + 1;
            });

            if (newCount == oldCount[0]) {
                return AdmissionResult.rejected(ip, limit);
            }

            playerReservations.put(playerUuid, ip);
            return AdmissionResult.admitted();
        }
    }

    /**
     * Test helper: simulates onPlayerJoin for a given IP without a ServerPlayer.
     * Package-private for testing.
     */
    void onPlayerJoinForTesting(String ip) {
        // No-op for testing - the count was already incremented by tryAdmitForTesting
    }

    /**
     * Test helper: simulates onPlayerDisconnect for a given IP without a ServerPlayer.
     * Uses a synthetic UUID to track per-player reservations.
     * Package-private for testing.
     */
    void onPlayerDisconnectForTesting(String ip) {
        onPlayerDisconnectForTesting(ip, UUID.randomUUID());
    }

    /**
     * Test helper: simulates onPlayerDisconnect for a given IP with a specific player UUID.
     * Package-private for testing.
     */
    void onPlayerDisconnectForTesting(String ip, UUID playerUuid) {
        // Get the striped lock for this UUID
        Object uuidLock = uuidLocks[spreadHash(playerUuid.hashCode()) & (LOCK_STRIPES - 1)];

        synchronized (uuidLock) {
            if (cleanupReservation(playerUuid, ip)) {
                connectedPlayersByIP.compute(ip, (key, count) -> {
                    if (count == null || count <= 1) {
                        return null;
                    }
                    return count - 1;
                });
            }
        }
    }

    /**
     * Test helper: checks if a player has a reservation and removes it.
     * Package-private for testing.
     */
    boolean cleanupReservationForTesting(UUID playerUuid) {
        return cleanupReservation(playerUuid);
    }

    /**
     * Reloads the configuration.
     * This does not affect already connected players.
     */
    public void reload(IPLimitConfig newConfig) {
        config.set(newConfig);
        LOGGER.info("IP limit konfigurace znovunačtena");
    }

    /**
     * Creates a rejection component for when a player is denied due to IP limit.
     */
    public static Component createRejectionMessage(String ip, int limit) {
        return Component.literal("§cPřipojení zamítnuto: IP adresa " + ip + " již dosáhla limitu " + limit + " souběžných hráčů. §7Kontaktujte administrátora.")
                .withStyle(net.minecraft.ChatFormatting.RED);
    }

    /**
     * Result of an admission attempt.
     */
    public static class AdmissionResult {
        private final boolean admitted;
        private final String ip;
        private final int limit;

        private AdmissionResult(boolean admitted, String ip, int limit) {
            this.admitted = admitted;
            this.ip = ip;
            this.limit = limit;
        }

        public static AdmissionResult admitted() {
            return new AdmissionResult(true, null, 0);
        }

        public static AdmissionResult rejected(String ip, int limit) {
            return new AdmissionResult(false, ip, limit);
        }

        public boolean isAdmitted() {
            return admitted;
        }

        public String getIp() {
            return ip;
        }

        public int getLimit() {
            return limit;
        }
    }
}