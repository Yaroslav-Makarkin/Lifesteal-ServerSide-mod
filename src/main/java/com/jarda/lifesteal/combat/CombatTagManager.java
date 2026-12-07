package com.jarda.lifesteal.combat;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;
import com.jarda.lifesteal.config.LifeStealConfig;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.bossevents.CustomBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.storage.LevelResource;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * Manages combat tag state for players.
 * Handles combat tag timers, opponent tracking, and BossBar display.
 */
public class CombatTagManager {

    private static final Logger LOGGER = LoggerFactory.getLogger("lifesteal-combattag");

    // Combat tag duration: 15 seconds = 300 ticks
    private static final int COMBAT_TAG_DURATION_TICKS = 15 * 20;
    // Warning threshold: 5 seconds = 100 ticks
    private static final int WARNING_THRESHOLD_TICKS = 5 * 20;

    private final MinecraftServer server;
    private volatile LifeStealConfig config;

    // Player UUID -> CombatTagData
    private final java.util.Map<UUID, CombatTagData> combatTags = new ConcurrentHashMap<>();

    // Player UUID -> CustomBossEvent
    private final java.util.Map<UUID, CustomBossEvent> bossBars = new ConcurrentHashMap<>();

    // Player UUID (victim) -> UUID (primary opponent) for combat logout attribution
    private final java.util.Map<UUID, UUID> pendingCombatLogoutAttribution = new ConcurrentHashMap<>();

    // Flag to track server shutdown - prevents combat logout death during server shutdown
    private final AtomicBoolean serverShuttingDown = new AtomicBoolean(false);

    public CombatTagManager(MinecraftServer server, LifeStealConfig config) {
        this.server = server;
        this.config = config;
    }

    /**
     * Applies a reloaded configuration without restarting the server.
     */
    public void setConfig(LifeStealConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("Konfigurace nesmí být null");
        }
        this.config = config;
    }

    /**
     * Checks if the server is shutting down.
     * Used to prevent combat logout death during server shutdown.
     */
    public boolean isServerShuttingDown() {
        return serverShuttingDown.get();
    }

    /**
     * Sets the server shutting down flag.
     * Called during SERVER_STOPPING event to prevent combat logout deaths during shutdown.
     */
    public void setServerShuttingDown(boolean shuttingDown) {
        serverShuttingDown.set(shuttingDown);
    }

    /**
     * Checks if a damage source represents valid PvP combat.
     * Returns the attacker UUID if this is valid PvP combat, empty otherwise.
     */
    public Optional<UUID> getPvPAttacker(ServerPlayer victim, DamageSource source) {
        // Use existing DamageSourceClassifier to determine if this is valid PvP combat
        DamageSourceClassifier.Classification classification = DamageSourceClassifier.classify(source);

        // Valid PvP combat types
        DamageAttribution.DamageSourceType sourceType = classification.sourceType();
        if (sourceType == DamageAttribution.DamageSourceType.DIRECT_PLAYER ||
            sourceType == DamageAttribution.DamageSourceType.PROJECTILE_ARROW ||
            sourceType == DamageAttribution.DamageSourceType.PROJECTILE_TRIDENT ||
            sourceType == DamageAttribution.DamageSourceType.PROJECTILE_OTHER ||
            sourceType == DamageAttribution.DamageSourceType.EXPLOSION_TNT ||
            sourceType == DamageAttribution.DamageSourceType.EXPLOSION_PLAYER) {

            // Get the attacker UUID from the classification
            UUID attacker = classification.directAttacker();
            if (attacker == null) attacker = classification.projectileOwner();
            if (attacker == null) attacker = classification.explosionOwner();
            if (attacker == null) attacker = classification.otherPlayerAttacker();

            if (attacker != null && !attacker.equals(victim.getUUID())) {
                return Optional.of(attacker);
            }
        }
        return Optional.empty();
    }

    /**
     * Called when a player deals damage to another player (PvP).
     * Applies/refreshes combat tag for both players.
     */
    public void onPvPDamage(ServerPlayer victim, ServerPlayer attacker, float damage) {
        long currentTick = server.getTickCount();

        // Tag the victim with actual damage dealt
        tagPlayer(victim, attacker.getUUID(), currentTick, damage);

        // Tag the attacker (they're also in combat) - attacker gets 0 damage recorded for this interaction
        // since they didn't take damage, but the combat tag is still refreshed
        tagPlayer(attacker, victim.getUUID(), currentTick, 0f);
    }

    /**
     * Applies or refreshes combat tag for a player.
     * @param damage The actual damage dealt (post-reduction, pre-absorption). Use 0 for attacker who didn't take damage.
     */
    private void tagPlayer(ServerPlayer player, UUID opponent, long currentTick, float damage) {
        CombatTagData data = combatTags.computeIfAbsent(player.getUUID(),
            k -> new CombatTagData(player.getUUID()));

        // Add opponent with actual damage dealt (only if damage > 0)
        if (damage > 0f) {
            data.addDamage(opponent, damage);
        } else if (!data.hasOpponent(opponent)) {
            // Ensure opponent is tracked even with 0 damage (for attacker who didn't take damage)
            // This ensures both players are tagged in combat
            data.addDamage(opponent, 0f);
        }

        // Refresh timer
        data.lastCombatTick = server.getTickCount();
        data.combatEndTick = server.getTickCount() + COMBAT_TAG_DURATION_TICKS;

        // Show/update BossBar
        showBossBar(player);

        // Send combat start message if this is a new combat
        if (!data.wasInCombat) {
            data.wasInCombat = true;
            player.sendSystemMessage(Component.literal("§cJsi v boji! §7Neodhlášej se, jinak zemřeš.").withStyle(net.minecraft.ChatFormatting.RED));
        }
    }

    /**
     * Updates all combat tags (called each tick).
     * Removes expired tags and updates BossBars.
     */
    public void tick() {
        long currentTick = server.getTickCount();

        // Remove expired combat tags
        java.util.Set<java.util.Map.Entry<UUID, CombatTagData>> entries = combatTags.entrySet();
        for (java.util.Map.Entry<UUID, CombatTagData> entry : entries) {
            CombatTagData data = entry.getValue();

            if (currentTick >= data.combatEndTick) {
                // Combat ended
                UUID playerUuid = entry.getKey();
                combatTags.remove(playerUuid);

                ServerPlayer player = server.getPlayerList().getPlayer(playerUuid);
                if (player != null) {
                    removeBossBar(player);
                    player.sendSystemMessage(Component.literal("§aUkončil jsi boj.").withStyle(net.minecraft.ChatFormatting.GREEN));
                } else {
                    // Player offline, remove BossBar if exists
                    removeBossBar(playerUuid);
                }
            } else {
                // Update BossBar progress
                ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
                if (player != null) {
                    updateBossBar(player);
                }
            }
        }
    }

    /**
     * Checks if a player is currently combat-tagged.
     */
    public boolean isTagged(UUID playerUuid) {
        CombatTagData data = combatTags.get(playerUuid);
        if (data == null) return false;

        long currentTick = server.getTickCount();
        if (currentTick >= data.combatEndTick) {
            combatTags.remove(playerUuid);
            return false;
        }
        return true;
    }

    /**
     * Gets the combat tag data for a player.
     */
    public CombatTagData getCombatData(UUID playerUuid) {
        CombatTagData data = combatTags.get(playerUuid);
        if (data == null) return null;

        long currentTick = server.getTickCount();
        if (currentTick >= data.combatEndTick) {
            combatTags.remove(playerUuid);
            return null;
        }
        return data;
    }

    /**
     * Clears the combat tag for a player (used on death).
     */
    public void clearRecord(UUID playerUuid) {
        combatTags.remove(playerUuid);
        removeBossBar(playerUuid);
        // Also clear any pending combat logout attribution
        pendingCombatLogoutAttribution.remove(playerUuid);
    }

    /**
     * Retrieves and clears the pending combat logout attribution for a player.
     * Returns the primary opponent UUID if this was a combat logout, empty otherwise.
     */
    public Optional<UUID> takePendingCombatLogoutAttribution(UUID playerUuid) {
        UUID opponent = pendingCombatLogoutAttribution.remove(playerUuid);
        return opponent != null ? Optional.of(opponent) : Optional.empty();
    }

    /**
     * Gets the primary opponent responsible for this player's combat tag.
     * Returns the opponent who dealt the most damage.
     * Filters out opponents who are no longer online.
     */
    public Optional<UUID> getPrimaryOpponent(UUID playerUuid) {
        CombatTagData data = getCombatData(playerUuid);
        if (data == null) {
            return Optional.empty();
        }
        // Filter out offline opponents
        UUID primary = data.getHighestDamageOpponentOnline(server);
        return primary != null ? Optional.of(primary) : Optional.empty();
    }

    /**
     * Handles player disconnect while combat-tagged.
     * Stores attribution for the death event to ensure correct kill credit.
     * Does NOT apply combat logout death during server shutdown.
     */
    public void onPlayerDisconnect(ServerPlayer player) {
        // Skip combat logout death during server shutdown
        if (serverShuttingDown.get()) {
            if (config.isDebugLogging()) {
                LOGGER.info("Hráč {} se odhlásil během vypínání serveru - combat logout death se nepoužije",
                    player.getName().getString());
            }
            return;
        }

        CombatTagData data = combatTags.get(player.getUUID());
        if (data == null) return;

        // Get primary opponent for attribution
        Optional<UUID> opponent = getPrimaryOpponent(player.getUUID());

        if (opponent.isPresent()) {
            UUID opponentUuid = opponent.get();
            LOGGER.info("Hráč {} se odhlásil během boje, zabíjí ho {}",
                player.getName().getString(), opponentUuid);

            // Notify about combat logout death
            player.sendSystemMessage(Component.literal("§cOdhlásil jsi se během boje! §7Zemřel jsi a tvé srdce získal soupeř.").withStyle(net.minecraft.ChatFormatting.RED));

            // Store attribution for the death event to ensure correct kill credit
            // This bypasses the unreliable GENERIC_KILL damage source attribution
            pendingCombatLogoutAttribution.put(player.getUUID(), opponentUuid);

            // Kill the player through existing LifeSteal death pipeline
            player.kill(player.level());
        } else {
            // No opponent tracked, just kill normally
            player.kill(player.level());
        }
        // Note: Combat tag cleanup is handled by AFTER_DEATH handler calling clearRecord()
    }

    /**
     * Shows or updates the BossBar for a combat-tagged player.
     */
    private void showBossBar(ServerPlayer player) {
        UUID playerUuid = player.getUUID();
        // Remove any existing BossBar for this player to prevent duplicates on join/respawn
        CustomBossEvent existingBossBar = bossBars.remove(playerUuid);
        if (existingBossBar != null) {
            existingBossBar.removePlayer(player);
        }

        // Create new BossBar with Czech title
        Identifier id = Identifier.tryParse("lifesteal:combat_tag_" + playerUuid);
        CustomBossEvent bossBar = new CustomBossEvent(
                java.util.UUID.randomUUID(),
                id,
                Component.literal("§cBoj: 15 s"),
                () -> {} // callback
        );
        bossBar.setColor(BossEvent.BossBarColor.RED);
        bossBar.setOverlay(BossEvent.BossBarOverlay.PROGRESS);
        bossBar.setDarkenScreen(false);
        bossBars.put(playerUuid, bossBar);

        bossBar.addPlayer(player);
        updateBossBar(player);
    }

    /**
     * Updates the BossBar progress and color based on remaining time.
     */
    private void updateBossBar(ServerPlayer player) {
        CustomBossEvent bossBar = bossBars.get(player.getUUID());
        if (bossBar == null) return;

        CombatTagData data = combatTags.get(player.getUUID());
        if (data == null) return;

        long currentTick = server.getTickCount();
        int remainingTicks = (int) Math.max(0, data.combatEndTick - currentTick);
        float progress = (float) remainingTicks / COMBAT_TAG_DURATION_TICKS;
        int remainingSeconds = remainingTicks / 20;

        bossBar.setProgress(progress);

        // Change color to yellow when below 5 seconds
        if (remainingTicks <= WARNING_THRESHOLD_TICKS) {
            bossBar.setColor(BossEvent.BossBarColor.YELLOW);
            bossBar.setName(Component.literal("§eBoj: " + remainingSeconds + " s"));
        } else {
            bossBar.setColor(BossEvent.BossBarColor.RED);
            bossBar.setName(Component.literal("§cBoj: " + remainingSeconds + " s"));
        }
    }

    /**
     * Removes the BossBar for a player.
     */
    private void removeBossBar(ServerPlayer player) {
        CustomBossEvent bossBar = bossBars.remove(player.getUUID());
        if (bossBar != null) {
            bossBar.removePlayer(player);
        }
    }

    private void removeBossBar(UUID playerUuid) {
        CustomBossEvent bossBar = bossBars.remove(playerUuid);
        if (bossBar != null) {
            // Try to find player and remove from BossBar
            ServerPlayer player = server.getPlayerList().getPlayer(playerUuid);
            if (player != null) {
                bossBar.removePlayer(player);
            }
        }
    }

    /**
     * Called when a player joins - restore BossBar if they were in combat.
     */
    public void onPlayerJoin(ServerPlayer player) {
        CombatTagData data = combatTags.get(player.getUUID());
        if (data != null && server.getTickCount() < data.combatEndTick) {
            // Restore BossBar
            showBossBar(player);
        }
    }

    /**
     * Called when a player respawns - restore BossBar if they were in combat.
     */
    public void onPlayerRespawn(ServerPlayer player) {
        CombatTagData data = combatTags.get(player.getUUID());
        if (data != null && server.getTickCount() < data.combatEndTick) {
            showBossBar(player);
        }
    }

    /**
     * Clears all combat tags (used on server shutdown).
     */
    public void clearAll() {
        for (CustomBossEvent bossBar : bossBars.values()) {
            bossBar.removeAllPlayers();
        }
        bossBars.clear();
        combatTags.clear();
    }

    /**
     * Loads combat tag data from disk.
     */
    public synchronized void load(MinecraftServer server) {
        try {
            dataPath = server.getWorldPath(LevelResource.ROOT).resolve("lifesteal").resolve("lifesteal_combattags.json");
        } catch (Exception e) {
            LOGGER.warn("Nelze určit cestu k combat tag datům: {}", e.getMessage());
            return;
        }
        load();
    }

    synchronized void load() {
        if (dataPath == null || !Files.exists(dataPath)) {
            return;
        }

        try {
            String json = Files.readString(dataPath);
            JsonElement rawRoot = JsonParser.parseString(json);
            if (!rawRoot.isJsonObject()) {
                LOGGER.warn("Combat tag data není JSON objekt, ignoruje se");
                return;
            }
            JsonObject rawRecords = rawRoot.getAsJsonObject();

            long currentTick = server.getTickCount();
            for (Map.Entry<String, JsonElement> entry : rawRecords.entrySet()) {
                UUID playerUuid;
                try {
                    playerUuid = UUID.fromString(entry.getKey());
                } catch (IllegalArgumentException e) {
                    LOGGER.warn("Neplatné UUID v combat tag datech: {}", entry.getKey());
                    continue;
                }

                JsonObject rawData = entry.getValue().getAsJsonObject();
                CombatTagData data = new CombatTagData(playerUuid);
                data.lastCombatTick = rawData.has("lastCombatTick") ? rawData.get("lastCombatTick").getAsLong() : 0;
                data.combatEndTick = rawData.has("combatEndTick") ? rawData.get("combatEndTick").getAsLong() : 0;
                data.wasInCombat = rawData.has("wasInCombat") && rawData.get("wasInCombat").getAsBoolean();

                // Only restore if combat hasn't expired
                if (currentTick < data.combatEndTick) {
                    if (rawData.has("opponents")) {
                        JsonElement opponentsElement = rawData.get("opponents");
                        if (opponentsElement.isJsonArray()) {
                            for (JsonElement oppElement : opponentsElement.getAsJsonArray()) {
                                if (oppElement.isJsonObject()) {
                                    JsonObject oppObj = oppElement.getAsJsonObject();
                                    if (oppObj.has("uuid") && oppObj.has("damage")) {
                                        try {
                                            UUID oppUuid = UUID.fromString(oppObj.get("uuid").getAsString());
                                            float damage = oppObj.get("damage").getAsFloat();
                                            data.opponentDamage.put(oppUuid, damage);
                                            // Restore sequence for tie-breaking persistence
                                            if (oppObj.has("sequence")) {
                                                long seq = oppObj.get("sequence").getAsLong();
                                                data.opponentSequence.put(oppUuid, seq);
                                            }
                                        } catch (IllegalArgumentException e) {
                                            LOGGER.warn("Neplatné opponent UUID: {}", oppObj.get("uuid").getAsString());
                                        }
                                    }
                                } else if (oppElement.isJsonPrimitive()) {
                                    // Backward compatibility: old format with just UUIDs
                                    try {
                                        data.opponentDamage.put(UUID.fromString(oppElement.getAsString()), 1f);
                                    } catch (IllegalArgumentException e) {
                                        LOGGER.warn("Neplatné opponent UUID: {}", oppElement.getAsString());
                                    }
                                }
                            }
                        }
                    }
                    // Restore nextSequence for continued sequence numbering
                    if (rawData.has("nextSequence")) {
                        data.nextSequence = rawData.get("nextSequence").getAsLong();
                    }
                    combatTags.put(playerUuid, data);
                }
            }
            LOGGER.info("Načtena combat tag data pro {} hráčů", combatTags.size());
        } catch (IOException e) {
            LOGGER.error("Nepodařilo se načíst combat tag data", e);
        }
    }

    /**
     * Saves combat tag data to disk.
     */
    public synchronized void save() {
        if (dataPath == null) {
            return;
        }
        try {
            JsonObject root = new JsonObject();
            long currentTick = server.getTickCount();

            for (Map.Entry<UUID, CombatTagData> entry : combatTags.entrySet()) {
                CombatTagData data = entry.getValue();
                // Only save active combat tags
                if (currentTick < data.combatEndTick) {
                    JsonObject playerData = new JsonObject();
                    playerData.addProperty("lastCombatTick", data.lastCombatTick);
                    playerData.addProperty("combatEndTick", data.combatEndTick);
                    playerData.addProperty("wasInCombat", data.wasInCombat);

                    com.google.gson.JsonArray opponentsArray = new com.google.gson.JsonArray();
                    for (Map.Entry<UUID, Float> oppEntry : data.opponentDamage.entrySet()) {
                        JsonObject oppObj = new JsonObject();
                        oppObj.addProperty("uuid", oppEntry.getKey().toString());
                        oppObj.addProperty("damage", oppEntry.getValue());
                        // Save sequence for deterministic tie-breaking persistence
                        long seq = data.opponentSequence.getOrDefault(oppEntry.getKey(), Long.MAX_VALUE);
                        if (seq != Long.MAX_VALUE) {
                            oppObj.addProperty("sequence", seq);
                        }
                        opponentsArray.add(oppObj);
                    }
                    playerData.add("opponents", opponentsArray);
                    // Save nextSequence to continue sequence numbering after load
                    playerData.addProperty("nextSequence", data.nextSequence);

                    root.add(entry.getKey().toString(), playerData);
                }
            }

            String json = GSON.toJson(root);
            Path parent = dataPath.getParent();
            if (parent != null) Files.createDirectories(parent);
            Path tempPath = dataPath.resolveSibling(dataPath.getFileName() + ".tmp");
            Files.writeString(tempPath, json);
            try {
                Files.move(tempPath, dataPath, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tempPath, dataPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            LOGGER.debug("Combat tag data uložena pro {} hráčů", combatTags.size());
        } catch (IOException e) {
            LOGGER.error("Nepodařilo se uložit combat tag data", e);
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private Path dataPath;

    /**
     * Internal data class for combat tag state.
     */
    public static class CombatTagData {
        final UUID playerUuid;
        // Opponent UUID -> damage dealt (float for precision)
        final Map<UUID, Float> opponentDamage = new HashMap<>();
        // Opponent UUID -> sequence number when they first reached their current damage total
        // Used for deterministic tie-breaking: lower sequence = reached total first
        final Map<UUID, Long> opponentSequence = new HashMap<>();
        private long nextSequence = 0;
        long lastCombatTick = 0;
        long combatEndTick = 0;
        boolean wasInCombat = false;

        CombatTagData(UUID playerUuid) {
            this.playerUuid = playerUuid;
        }

        /**
         * Adds damage dealt by an opponent.
         * Tracks the sequence when the opponent first reaches their new total for tie-breaking.
         */
        void addDamage(UUID opponent, float damage) {
            // Zero or negative damage does not record the opponent or increase damage
            if (damage <= 0f) {
                return;
            }
            float previousDamage = opponentDamage.getOrDefault(opponent, 0f);
            float newDamage = previousDamage + damage;
            opponentDamage.put(opponent, newDamage);
            
            // If this is a new opponent or they've reached a new total, assign a sequence number
            // This ensures first-to-reach-tied-total wins
            if (!opponentSequence.containsKey(opponent) || newDamage > previousDamage) {
                opponentSequence.put(opponent, nextSequence++);
            }
        }

        public Set<UUID> getOpponents() {
            return Collections.unmodifiableSet(opponentDamage.keySet());
        }

        public boolean hasOpponent(UUID opponent) {
            return opponentDamage.containsKey(opponent);
        }

        /**
         * Gets the opponent who dealt the most damage.
         * Tie-break: opponent who FIRST reached the tied total wins.
         * Returns empty if no opponents tracked.
         */
        public Optional<UUID> getHighestDamageOpponent() {
            if (opponentDamage.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(opponentDamage.entrySet().stream()
                .max(Comparator
                    .comparingDouble((Map.Entry<UUID, Float> e) -> e.getValue())
                    .thenComparingLong(e -> -opponentSequence.getOrDefault(e.getKey(), Long.MAX_VALUE)))
                .map(Map.Entry::getKey)
                .orElse(null));
        }

        /**
         * Gets the opponent who dealt the most damage and is currently online.
         * Tie-break: opponent who FIRST reached the tied total wins.
         * Returns null if no online opponents.
         */
        public UUID getHighestDamageOpponentOnline(MinecraftServer server) {
            return opponentDamage.entrySet().stream()
                .filter(entry -> server.getPlayerList().getPlayer(entry.getKey()) != null)
                .max(Comparator
                    .comparingDouble((Map.Entry<UUID, Float> e) -> e.getValue())
                    .thenComparingLong(e -> -opponentSequence.getOrDefault(e.getKey(), Long.MAX_VALUE)))
                .map(Map.Entry::getKey)
                .orElse(null);
        }

        public long getRemainingTicks(MinecraftServer server) {
            return Math.max(0, combatEndTick - server.getTickCount());
        }

        public int getRemainingSeconds(MinecraftServer server) {
            return (int) Math.ceil(getRemainingTicks(server) / 20.0);
        }

        /**
         * Gets the damage dealt by a specific opponent.
         */
        public float getDamage(UUID opponent) {
            return opponentDamage.getOrDefault(opponent, 0f);
        }

        /**
         * Gets the sequence number for an opponent (for tie-breaking).
         */
        public long getSequence(UUID opponent) {
            return opponentSequence.getOrDefault(opponent, Long.MAX_VALUE);
        }
    }
}