package com.jarda.lifesteal.event;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.jarda.lifesteal.config.LifeStealConfig;
import com.jarda.lifesteal.mixin.ServerPlayerListingAccessor;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.Team;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ghost Mode Weekly Event.
 * During this event:
 * - All online players' nametags are hidden above their heads
 * - All online players are hidden from the TAB player list
 * - Player names remain visible in chat
 * - Chat messages continue working normally
 * - Player models, armor, and held items are hidden from other players
 * - The ghost player still sees their own equipment
 * - No changes to collision, movement, damage, or other gameplay mechanics
 * - Restore covers all lifecycle transitions (join, respawn, dimension change, event end)
 */
public class GhostModeEvent implements WeeklyEvent {

    private static final Logger LOGGER = LoggerFactory.getLogger("lifesteal-ghostmode");

    // Event identification
    public static final String EVENT_ID = "ghost_mode";
    public static final String DISPLAY_NAME = "Ghost Mode";
    public static final String DESCRIPTION = "Skrývá jména nad hlavami a v seznamu hráčů (TAB) a skrývá modely hráčů, jejich brnění a předměty v rukou; chat zůstává beze změny.";

    // Default duration: 1 hour (3600 seconds = 72000 ticks)
    private static final long DEFAULT_DURATION_TICKS = 1L * 60L * 60L * 20L;

    // Team name for ghost mode — single source of truth in GhostVisibilityHelper
    private static final String GHOST_TEAM_NAME = GhostVisibilityHelper.GHOST_TEAM_NAME;

    // TAB hiding uses a compile-time mixin accessor for ServerPlayer#allowsListing,
    // which is remapped against the obfuscated runtime jar. Team nametag visibility
    // uses the public Team.Visibility API.
    private static boolean isListingAccessor(ServerPlayer player) {
        return player instanceof ServerPlayerListingAccessor;
    }

    // Configuration
    private volatile LifeStealConfig config;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    // Active state
    private UUID runId;
    private long eventStartTick;
    private final ConcurrentHashMap<UUID, Boolean> originalAllowsListing = new ConcurrentHashMap<>();

    public GhostModeEvent(LifeStealConfig config) {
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

    @Override
    public String getId() {
        return EVENT_ID;
    }

    @Override
    public String getDisplayName() {
        return DISPLAY_NAME;
    }

    @Override
    public String getDescription() {
        return DESCRIPTION;
    }

    @Override
    public long getDefaultDurationTicks() {
        return DEFAULT_DURATION_TICKS;
    }

    @Override
    public void initialize(MinecraftServer server) {
        LOGGER.info("Ghost Mode event initialized");
    }

    @Override
    public void onStart(MinecraftServer server, WeeklyEventContext context) {
        this.eventStartTick = context.getStartTick();
        this.runId = context.getRunId();
        this.originalAllowsListing.clear();

        // Create or get ghost mode team and configure it
        setupGhostTeam(server);

        // Apply ghost mode to all currently online players
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            applyGhostMode(player);
        }

        // Players joining during the event are handled by onPlayerJoin via the manager

        // Announce event start
        Component message = Component.literal("§6[Ghost Mode] §aEvent spuštěn! §7Jména nad hlavami a v TAB, modely hráčů, brnění a předměty v rukou jsou skryté do " + formatTimeRemaining(context.getDurationTicks()) + ".")
                .withStyle(ChatFormatting.GOLD);
        server.getPlayerList().broadcastSystemMessage(message, false);

        LOGGER.info("Ghost Mode event started (runId={})", runId);
    }

    @Override
    public void onTick(MinecraftServer server, WeeklyEventContext context, long currentTick) {
        if (runId == null) {
            return;
        }
        // Joining players lose their invisibility flag (the client resets shared
        // entity flags on join) even though they are added to the ghost team, so
        // re-apply ghost mode to team members here until they get a new instance.
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!GhostVisibilityHelper.isGhostModePlayer(player) || player.isInvisible()) {
                continue;
            }
            applyGhostMode(player);
        }
    }

    @Override
    public void onRestore(MinecraftServer server) {
        // The team and every player's team membership belong to the previous
        // server process, so re-create both. Without this a restored event hides
        // players from TAB but leaves their nametags visible.
        setupGhostTeam(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            applyGhostMode(player);
        }
    }

    /**
     * Applies ghost mode to a player who joins while the event is running.
     * Invoked by the weekly event manager on every join, so only players on the
     * team roster stay hidden once the event ends.
     */
    public void onPlayerJoin(ServerPlayer player) {
        if (runId != null && !player.hasDisconnected()) {
            applyGhostMode(player);
        }
    }

    /**
     * Re-applies ghost mode after a respawn or dimension change.
     *
     * {@code allowsListing} lives on the ServerPlayer instance, and MC creates a
     * new instance for the new dimension, so TAB hiding would otherwise be lost
     * while the team (server-wide scoreboard state) would survive. The saved
     * original value is keyed by UUID and is deliberately not overwritten here.
     */
    public void onPlayerRespawn(ServerPlayer player) {
        if (runId != null && !player.hasDisconnected()) {
            applyGhostMode(player);
        }
    }

    @Override
    public void onStop(MinecraftServer server, WeeklyEventContext context, StopReason reason) {
        // Restore all currently online players
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            restorePlayer(player);
        }

        // Clean up ghost team
        cleanupGhostTeam(server);

        // Clear runId to prevent join handler from applying ghost mode
        this.runId = null;

        // Announce event end
        String reasonText = switch (reason) {
            case COMPLETED -> "doba trvání vypršela";
            case CANCELLED -> "byl zrušen adminem";
            case SERVER_SHUTDOWN -> "server se vypíná";
            case ERROR -> "došlo k chybě";
            case SUPERSEDED -> "byl spuštěn jiný event";
        };

        Component message = Component.literal("§6[Ghost Mode] §cEvent ukončen: §7" + reasonText + ".")
                .withStyle(ChatFormatting.RED);
        server.getPlayerList().broadcastSystemMessage(message, false);

        LOGGER.info("Ghost Mode event stopped (runId={}, reason={})", context.getRunId(), reason);
    }

    @Override
    public boolean canStart(MinecraftServer server, WeeklyEventContext context) {
        return true;
    }

    @Override
    public Object saveState() {
        JsonObject state = new JsonObject();
        state.addProperty("eventStartTick", eventStartTick);
        if (runId != null) {
            state.addProperty("runId", runId.toString());
        }

        // Save original allowsListing values for players who were online when event started
        JsonObject playersJson = new JsonObject();
        for (var entry : originalAllowsListing.entrySet()) {
            playersJson.addProperty(entry.getKey().toString(), entry.getValue());
        }
        state.add("originalAllowsListing", playersJson);

        return state;
    }

    @Override
    public void loadState(Object state) {
        if (state == null) return;

        JsonObject stateObj = (JsonObject) state;
        if (stateObj.has("eventStartTick")) {
            this.eventStartTick = stateObj.get("eventStartTick").getAsLong();
        }
        if (stateObj.has("runId")) {
            this.runId = UUID.fromString(stateObj.get("runId").getAsString());
        }
        if (stateObj.has("originalAllowsListing")) {
            JsonObject playersJson = stateObj.getAsJsonObject("originalAllowsListing");
            for (var entry : playersJson.entrySet()) {
                try {
                    UUID uuid = UUID.fromString(entry.getKey());
                    originalAllowsListing.put(uuid, entry.getValue().getAsBoolean());
                } catch (IllegalArgumentException e) {
                    LOGGER.warn("Invalid UUID in saved ghost mode state: {}", entry.getKey());
                }
            }
        }
    }

    /**
     * Sets up the ghost mode team with nametag visibility set to NEVER.
     * Uses the public Team.Visibility API available in MC 26.3.
     */
    private void setupGhostTeam(MinecraftServer server) {
        Scoreboard scoreboard = server.getScoreboard();
        PlayerTeam team = scoreboard.getPlayerTeam(GHOST_TEAM_NAME);
        if (team == null) {
            team = scoreboard.addPlayerTeam(GHOST_TEAM_NAME);
            LOGGER.debug("Created ghost mode team: {}", GHOST_TEAM_NAME);
        }
        // Nametag visibility NEVER hides nametags above heads completely.
        team.setNameTagVisibility(Team.Visibility.NEVER);
        // Also hide death messages from other teams (consistent with the ghost theme).
        team.setDeathMessageVisibility(Team.Visibility.NEVER);
        // Allow friendly fire (vanilla default).
        team.setAllowFriendlyFire(true);
        // Don't see invisible teammates (they are not invisible anyway).
        team.setSeeFriendlyInvisibles(false);
    }

    /**
     * Removes the ghost mode team.
     */
    private void cleanupGhostTeam(MinecraftServer server) {
        Scoreboard scoreboard = server.getScoreboard();
        PlayerTeam team = scoreboard.getPlayerTeam(GHOST_TEAM_NAME);
        if (team != null) {
            // Remove all players from the team first
            for (String playerName : team.getPlayers()) {
                scoreboard.removePlayerFromTeam(playerName, team);
            }
            scoreboard.removePlayerTeam(team);
            LOGGER.debug("Removed ghost mode team: {}", GHOST_TEAM_NAME);
        }
    }

    /**
     * Applies ghost mode to a single player.
     * - Hides from TAB list (allowsListing = false via reflection - no public setter)
     * - Adds to ghost team (hides nametag)
     * - Sets invisible flag (synced to all current and future observers)
     * - Sends empty equipment to all current observers
     */
    private void applyGhostMode(ServerPlayer player) {
        UUID uuid = player.getUUID();

        // Save original allowsListing value if not already saved
        if (!originalAllowsListing.containsKey(uuid)) {
            boolean original = getAllowsListing(player);
            originalAllowsListing.put(uuid, original);
        }

        // Set allowsListing to false to hide from TAB list
        setAllowsListing(player, false);

        // Add to ghost team to hide nametag
        Scoreboard scoreboard = player.level().getServer().getScoreboard();
        PlayerTeam team = scoreboard.getPlayerTeam(GHOST_TEAM_NAME);
        if (team != null) {
            scoreboard.addPlayerToTeam(player.getScoreboardName(), team);
        }

        // Hide model, armor, and held items from other players
        player.setInvisible(true);
        GhostVisibilityHelper.sendEquipmentToObservers(player, GhostVisibilityHelper.emptyEquipmentList());

        LOGGER.debug("Applied ghost mode to player: {}", player.getName().getString());
    }

    /**
     * Restores a player to normal visibility.
     * - Restores allowsListing to original value
     * - Removes from ghost team
     * - Clears invisible flag
     * - Re-sends real equipment to all current observers (clients cache stale empty values)
     */
    private void restorePlayer(ServerPlayer player) {
        UUID uuid = player.getUUID();

        // Restore original allowsListing value
        Boolean original = originalAllowsListing.remove(uuid);
        if (original != null) {
            setAllowsListing(player, original);
        } else {
            // Default to true if no saved value
            setAllowsListing(player, true);
        }

        // Remove from ghost team
        Scoreboard scoreboard = player.level().getServer().getScoreboard();
        PlayerTeam team = scoreboard.getPlayerTeam(GHOST_TEAM_NAME);
        if (team != null) {
            scoreboard.removePlayerFromTeam(player.getScoreboardName(), team);
        }

        // Restore model, armor, and held items visibility
        player.setInvisible(false);
        GhostVisibilityHelper.sendEquipmentToObservers(player, GhostVisibilityHelper.realEquipmentList(player));

        LOGGER.debug("Restored player from ghost mode: {}", player.getName().getString());
    }

    /**
     * Reads the current allowsListing value. MC 26.3 exposes this as a public getter.
     */
    private boolean getAllowsListing(ServerPlayer player) {
        return player.allowsListing();
    }

    /**
     * Writes allowsListing to control TAB list visibility. MC 26.3 exposes only a
     * public getter, so this uses the compile-time mixin accessor, which is
     * remapped against the obfuscated runtime jar (a hardcoded field name is not).
     *
     * Afterwards a {@link ClientboundPlayerInfoUpdatePacket} with the
     * {@code UPDATE_LISTED} action is broadcast to every client, which is what
     * actually tells the clients to add/remove this player from the TAB list.
     * {@code PlayerList#sendAllPlayerInfo} only re-sends the player's own
     * inventory and held slot, so it cannot be used here.
     */
    private void setAllowsListing(ServerPlayer player, boolean value) {
        if (!isListingAccessor(player)) {
            LOGGER.warn("Cannot set allowsListing for {}: mixin accessor unavailable, TAB hiding disabled",
                    player.getName().getString());
            return;
        }

        ((ServerPlayerListingAccessor) player).lifesteal$setAllowsListing(value);

        MinecraftServer server = player.level().getServer();
        if (server != null) {
            server.getPlayerList().broadcastAll(new ClientboundPlayerInfoUpdatePacket(
                    EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED),
                    List.of(player)));
        }
    }

    /**
     * Formats remaining time for display.
     */
    private String formatTimeRemaining(long ticks) {
        long seconds = ticks / 20;
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        if (hours > 0) {
            return hours + "h " + minutes + "m";
        }
        return minutes + "m";
    }
}