package com.jarda.lifesteal.event;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jarda.lifesteal.config.LifeStealConfig;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundClearTitlesPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.bossevents.CustomBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Implementation of WeeklyEventManager.
 * Manages event registration, lifecycle, and persistence.
 */
public final class WeeklyEventManagerImpl implements WeeklyEventManager {

    private static final Logger LOGGER = LoggerFactory.getLogger("lifesteal-weeklyevent-manager");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Map<String, WeeklyEvent> registeredEvents = new ConcurrentHashMap<>();
    private final AtomicReference<ActiveEventImpl> activeEvent = new AtomicReference<>();
    private volatile LifeStealConfig config;
    private Path statePath;
    private boolean serverShuttingDown = false;

    // Event BossBar (single BossBar for all players during active event)
    private CustomBossEvent eventBossBar;

    public WeeklyEventManagerImpl(LifeStealConfig config) {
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
    public void registerEvent(WeeklyEvent event) {
        String id = event.getId();
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Event ID cannot be null or blank");
        }
        WeeklyEvent existing = registeredEvents.putIfAbsent(id, event);
        if (existing != null) {
            throw new IllegalStateException("Event with ID '" + id + "' is already registered: " + existing.getClass().getName());
        }
        LOGGER.info("Registered weekly event: {} ({})", id, event.getDisplayName());
    }

    @Override
    public boolean unregisterEvent(String eventId) {
        if (activeEvent.get() != null && activeEvent.get().getEvent().getId().equals(eventId)) {
            throw new IllegalStateException("Cannot unregister event '" + eventId + "' while it is running");
        }
        return registeredEvents.remove(eventId) != null;
    }

    @Override
    public Optional<WeeklyEvent> getEvent(String eventId) {
        return Optional.ofNullable(registeredEvents.get(eventId));
    }

    @Override
    public Collection<WeeklyEvent> getAllEvents() {
        return registeredEvents.values();
    }

    @Override
    public Optional<UUID> startEvent(MinecraftServer server, String eventId, Long durationTicks) {
        WeeklyEvent event = registeredEvents.get(eventId);
        if (event == null) {
            LOGGER.warn("Attempted to start unknown event: {}", eventId);
            return Optional.empty();
        }

        // Check if event can start
        WeeklyEventContextImpl context = new WeeklyEventContextImpl(event, durationTicks != null ? durationTicks : event.getDefaultDurationTicks(), server.getTickCount(), UUID.randomUUID(), server);
        if (!event.canStart(server, context)) {
            LOGGER.info("Event '{}' cannot start: canStart() returned false", eventId);
            return Optional.empty();
        }

        // Stop any currently running event
        ActiveEventImpl current = activeEvent.get();
        if (current != null) {
            LOGGER.info("Stopping current event '{}' to start '{}'", current.getEvent().getId(), eventId);
            stopEventInternal(server, current, WeeklyEvent.StopReason.SUPERSEDED);
        }

        // Create and start new event
        ActiveEventImpl newEvent = new ActiveEventImpl(event, context.getRunId(), context.getStartTick(), context.getDurationTicks());
        if (!activeEvent.compareAndSet(null, newEvent)) {
            // Race condition - another event started
            LOGGER.warn("Failed to start event '{}': another event started concurrently", eventId);
            return Optional.empty();
        }

        // Call onStart
        try {
            event.onStart(server, context);
            LOGGER.info("Started weekly event: {} (runId={})", eventId, context.getRunId());

            // Create and show event BossBar after successful start
            createEventBossBar(server, newEvent);

            // Send on-screen title announcement to all online players
            sendEventStartAnnouncement(server, newEvent);

            return Optional.of(context.getRunId());
        } catch (Exception e) {
            LOGGER.error("Failed to start event '{}': {}", eventId, e.getMessage(), e);
            activeEvent.compareAndSet(newEvent, null);
            // Call onStop with ERROR reason
            try {
                event.onStop(server, context, WeeklyEvent.StopReason.ERROR);
            } catch (Exception ex) {
                LOGGER.error("Error during error cleanup for event '{}'", eventId, ex);
            }
            return Optional.empty();
        }
    }

    @Override
    public boolean stopCurrentEvent(MinecraftServer server, WeeklyEvent.StopReason reason) {
        ActiveEventImpl current = activeEvent.get();
        if (current == null) {
            return false;
        }
        return stopEventInternal(server, current, reason);
    }

    private boolean stopEventInternal(MinecraftServer server, ActiveEventImpl event, WeeklyEvent.StopReason reason) {
        if (!activeEvent.compareAndSet(event, null)) {
            // Already stopped
            return false;
        }

        WeeklyEventContextImpl context = new WeeklyEventContextImpl(
                event.getEvent(), event.getDurationTicks(), event.getStartTick(), event.getRunId(), server
        );

        try {
            event.getEvent().onStop(server, context, reason);
            LOGGER.info("Stopped weekly event: {} (runId={}, reason={})", event.getEvent().getId(), event.getRunId(), reason);
        } catch (Exception e) {
            LOGGER.error("Error stopping event '{}': {}", event.getEvent().getId(), e.getMessage(), e);
        }

        // Remove event BossBar
        removeEventBossBar(server);

        return true;
    }

    @Override
    public Optional<ActiveEvent> getActiveEvent() {
        return Optional.ofNullable(activeEvent.get());
    }

    @Override
    public boolean hasActiveEvent() {
        return activeEvent.get() != null;
    }

    @Override
    public void tick(MinecraftServer server) {
        ActiveEventImpl current = activeEvent.get();
        if (current == null) {
            return;
        }

        long currentTick = server.getTickCount();

        // Update event BossBar
        updateEventBossBar(server, current, currentTick);

        // Check for expiry
        if (current.isExpired(currentTick)) {
            LOGGER.info("Weekly event '{}' expired (duration reached)", current.getEvent().getId());
            stopEventInternal(server, current, WeeklyEvent.StopReason.COMPLETED);
            return;
        }

        // Call onTick
        WeeklyEventContextImpl context = new WeeklyEventContextImpl(
                current.getEvent(), current.getDurationTicks(), current.getStartTick(), current.getRunId(), server
        );
        try {
            current.getEvent().onTick(server, context, currentTick);
        } catch (Exception e) {
            LOGGER.error("Error in tick for event '{}': {}", current.getEvent().getId(), e.getMessage(), e);
            stopEventInternal(server, current, WeeklyEvent.StopReason.ERROR);
        }
    }

    @Override
    public void onServerStart(MinecraftServer server) {
        try {
            statePath = server.getWorldPath(LevelResource.ROOT).resolve("lifesteal").resolve("lifesteal_weeklyevents_state.json");
        } catch (Exception e) {
            LOGGER.warn("Could not determine weekly event state path: {}", e.getMessage());
            return;
        }

        // Initialize all registered events
        for (WeeklyEvent event : registeredEvents.values()) {
            try {
                event.initialize(server);
            } catch (Exception e) {
                LOGGER.error("Failed to initialize event '{}': {}", event.getId(), e.getMessage(), e);
            }
        }

        // Load persisted state
        loadState(server);
    }

    @Override
    public void onServerStop(MinecraftServer server) {
        serverShuttingDown = true;

        // Save state FIRST - capture active event before stopping it
        // This ensures the active event's state (including remaining duration) is persisted
        saveState(server);

        // Stop active event if any
        ActiveEventImpl current = activeEvent.get();
        if (current != null) {
            LOGGER.info("Server shutting down, stopping active event: {}", current.getEvent().getId());
            stopEventInternal(server, current, WeeklyEvent.StopReason.SERVER_SHUTDOWN);
        }

        // Remove event BossBar on shutdown
        removeEventBossBar(server);
    }

    @Override
    public void onPlayerJoin(ServerPlayer player) {
        // Add player to active event BossBar if event is running
        ActiveEventImpl current = activeEvent.get();
        if (current != null && eventBossBar != null) {
            eventBossBar.addPlayer(player);
            LOGGER.debug("Added player {} to active event BossBar for event '{}'", player.getName().getString(), current.getEvent().getId());
        }
        // Notify the running event so it can apply per-player effects (e.g. Ghost Mode)
        if (current != null) {
            notifyPlayerJoin(player, current);
        }
    }

    private void notifyPlayerJoin(ServerPlayer player, ActiveEventImpl current) {
        if (current == null || current.getEvent() == null) return;
        // All events receive the hook; the base default is a no-op.
        current.getEvent().onPlayerJoin(player);
    }

    private boolean isGhostModeEvent(ActiveEventImpl current) {
        return current != null && current.getEvent() != null
                && GhostModeEvent.EVENT_ID.equals(current.getEvent().getId())
                && current.getEvent() instanceof GhostModeEvent;
    }

    @Override
    public void onPlayerRespawn(ServerPlayer player) {
        // Re-add player to active event BossBar if event is running (respawn creates new ServerPlayer instance)
        ActiveEventImpl current = activeEvent.get();
        if (current != null && eventBossBar != null) {
            eventBossBar.addPlayer(player);
            LOGGER.debug("Re-added player {} to active event BossBar after respawn for event '{}'", player.getName().getString(), current.getEvent().getId());
        }
        // Respawn and dimension changes create a new ServerPlayer instance, so
        // per-player effects that live on that instance (e.g. Ghost Mode TAB
        // hiding) must be re-applied.
        if (current != null) {
            notifyPlayerRespawn(player, current);
        }
    }

    private void notifyPlayerRespawn(ServerPlayer player, ActiveEventImpl current) {
        if (current == null || current.getEvent() == null) return;
        // All events receive the hook; the base default is a no-op.
        current.getEvent().onPlayerRespawn(player);
    }

    /**
     * Creates the event BossBar for the active event and adds all online players.
     */
    private void createEventBossBar(MinecraftServer server, ActiveEventImpl activeEvent) {
        // Remove any existing BossBar first
        removeEventBossBar(server);

        long durationTicks = activeEvent.getDurationTicks();
        String eventName = activeEvent.getEvent().getDisplayName();

        // Format initial name with remaining time
        String timeRemaining;
        if (durationTicks <= 0) {
            timeRemaining = "∞";
        } else {
            long remainingSeconds = durationTicks / 20;
            long hours = remainingSeconds / 3600;
            long minutes = (remainingSeconds % 3600) / 60;
            if (hours > 0) {
                timeRemaining = hours + "h " + minutes + "m";
            } else {
                timeRemaining = minutes + "m";
            }
        }

        Component name = Component.literal("§6" + eventName + " §7- §e" + timeRemaining);

        Identifier id = Identifier.tryParse("lifesteal:weekly_event_" + activeEvent.getRunId());
        eventBossBar = new CustomBossEvent(
                activeEvent.getRunId(),
                id,
                name,
                () -> {} // callback when BossBar is removed from all players
        );
        eventBossBar.setColor(BossEvent.BossBarColor.BLUE);
        eventBossBar.setOverlay(BossEvent.BossBarOverlay.PROGRESS);
        eventBossBar.setDarkenScreen(false);

        // Add all online players
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            eventBossBar.addPlayer(player);
        }

        LOGGER.info("Created event BossBar for '{}' with {} players", eventName, server.getPlayerList().getPlayers().size());
    }

    /**
     * Updates the event BossBar progress and name with remaining time.
     */
    private void updateEventBossBar(MinecraftServer server, ActiveEventImpl activeEvent, long currentTick) {
        if (eventBossBar == null) {
            return;
        }

        long remainingTicks = activeEvent.getRemainingTicks(currentTick);
        long durationTicks = activeEvent.getDurationTicks();

        // Update progress
        if (durationTicks > 0) {
            float progress = (float) remainingTicks / durationTicks;
            eventBossBar.setProgress(progress);
        } else {
            // No timeout - keep at full
            eventBossBar.setProgress(1.0f);
        }

        // Update name with remaining time
        String timeRemaining;
        if (durationTicks <= 0) {
            timeRemaining = "∞";
        } else {
            long remainingSeconds = remainingTicks / 20;
            long hours = remainingSeconds / 3600;
            long minutes = (remainingSeconds % 3600) / 60;
            if (hours > 0) {
                timeRemaining = hours + "h " + minutes + "m";
            } else {
                timeRemaining = minutes + "m";
            }
        }

        String eventName = activeEvent.getEvent().getDisplayName();
        eventBossBar.setName(Component.literal("§6" + eventName + " §7- §e" + timeRemaining));
    }

    /**
     * Removes the event BossBar and all players from it.
     */
    private void removeEventBossBar(MinecraftServer server) {
        if (eventBossBar != null) {
            eventBossBar.removeAllPlayers();
            eventBossBar = null;
            LOGGER.debug("Removed event BossBar");
        }
    }

    /**
     * Sends an on-screen title/subtitle announcement when an event starts.
     * This is called only for genuine event starts (manual or scheduled), NOT when restoring state on server restart.
     */
    private void sendEventStartAnnouncement(MinecraftServer server, ActiveEventImpl activeEvent) {
        String eventName = activeEvent.getEvent().getDisplayName();
        long durationTicks = activeEvent.getDurationTicks();

        // Format duration for subtitle
        String durationStr;
        if (durationTicks <= 0) {
            durationStr = "Neomezená doba";
        } else {
            long remainingSeconds = durationTicks / 20;
            long hours = remainingSeconds / 3600;
            long minutes = (remainingSeconds % 3600) / 60;
            if (hours > 0) {
                durationStr = hours + "h " + minutes + "m";
            } else {
                durationStr = minutes + "m";
            }
        }

        Component title = Component.literal("§6Event spuštěn: §a" + eventName).withStyle(net.minecraft.ChatFormatting.GOLD);
        Component subtitle = Component.literal("§7Trvání: §e" + durationStr).withStyle(net.minecraft.ChatFormatting.GRAY);

        // Send to all online players
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            // Clear any existing titles first (true = reset title times)
            player.connection.send(new ClientboundClearTitlesPacket(true));
            // Set title animation (fade in: 10 ticks, stay: 70 ticks, fade out: 20 ticks)
            // Note: ClientboundSetTitleAnimationPacket may not be in mappings, using default animation
            player.connection.send(new ClientboundSetTitleTextPacket(title));
            player.connection.send(new ClientboundSetSubtitleTextPacket(subtitle));
        }

        LOGGER.info("Sent event start title announcement for '{}' to {} players", eventName, server.getPlayerList().getPlayers().size());
    }

    /**
     * Computes the {@code ActiveEventImpl} startTick that restores an event so it
     * expires in exactly {@code remainingTicks} from {@code currentTick}, while
     * keeping {@code durationTicks} for progress display.
     *
     * Package-private so the restart-recovery regression test targets the real
     * production arithmetic rather than a restatement of it.
     */
    static long restoredStartTick(long currentTick, long remainingTicks, long durationTicks) {
        return currentTick + remainingTicks - durationTicks;
    }

    /**
     * Loads persisted event state from disk.
     */
    private void loadState(MinecraftServer server) {
        if (statePath == null || !Files.exists(statePath)) {
            return;
        }

        try {
            String json = Files.readString(statePath);
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();

            // Load active event state
            if (root.has("activeEvent")) {
                JsonObject activeJson = root.getAsJsonObject("activeEvent");
                String eventId = activeJson.get("eventId").getAsString();
                UUID runId = UUID.fromString(activeJson.get("runId").getAsString());
                long startTick = activeJson.get("startTick").getAsLong();
                long durationTicks = activeJson.get("durationTicks").getAsLong();

                WeeklyEvent event = registeredEvents.get(eventId);
                if (event != null) {
                    // Absorb the wall-clock independent remaining duration. The tick
                    // counter restarts from 0 on every boot, so the persisted
                    // absolute startTick from a previous session cannot be compared
                    // with the current tick. Restoring by remaining duration keeps the
                    // same expiry relative to now.
                    long remainingTicks = activeJson.has("remainingTicks")
                            ? activeJson.get("remainingTicks").getAsLong()
                            : -1L;
                    if (remainingTicks < 0) {
                        // Legacy state written before remainingTicks was persisted.
                        // Restoring it as a fresh full duration is exactly the bug this
                        // guards against, so the event is dropped and must be restarted.
                        LOGGER.warn("Dropping active event '{}' (runId={}): saved state has no remainingTicks; "
                                + "restart it so its duration is not reset", eventId, runId);
                    } else {
                        // Shift startTick so expiryTick == now + remaining while keeping
                        // the original duration for progress display.
                        long restoredStartTick = restoredStartTick(server.getTickCount(), remainingTicks, durationTicks);
                        ActiveEventImpl restored = new ActiveEventImpl(event, runId, restoredStartTick, durationTicks);
                        activeEvent.set(restored);
                        LOGGER.info("Restored active event state: {} (runId={}, remainingTicks={})",
                                eventId, runId, remainingTicks);

                        // Recreate BossBar for restored event
                        createEventBossBar(server, restored);

                        // Load event-specific state
                        if (activeJson.has("eventState")) {
                            JsonElement eventState = activeJson.get("eventState");
                            event.loadState(eventState);
                        }

                        // Re-apply start-time effects that died with the old process
                        // (teams, scoreboards, per-player state).
                        try {
                            event.onRestore(server);
                        } catch (Exception e) {
                            LOGGER.error("Failed to restore state for event '{}'", eventId, e);
                        }
                    }
                } else {
                    LOGGER.warn("Cannot restore active event '{}': not registered", eventId);
                }
            }

            // Load individual event states
            if (root.has("eventStates")) {
                JsonObject statesObj = root.getAsJsonObject("eventStates");
                for (Map.Entry<String, JsonElement> entry : statesObj.entrySet()) {
                    WeeklyEvent event = registeredEvents.get(entry.getKey());
                    if (event != null) {
                        try {
                            event.loadState(entry.getValue());
                        } catch (Exception e) {
                            LOGGER.error("Failed to load state for event '{}': {}", entry.getKey(), e.getMessage(), e);
                        }
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.error("Failed to load weekly event state", e);
        }
    }

    /**
     * Saves current event state to disk.
     */
    private void saveState(MinecraftServer server) {
        if (statePath == null) {
            return;
        }

        try {
            JsonObject root = new JsonObject();

            // Save active event state
            ActiveEventImpl current = activeEvent.get();
            if (current != null) {
                JsonObject activeJson = new JsonObject();
                activeJson.addProperty("eventId", current.getEvent().getId());
                activeJson.addProperty("runId", current.getRunId().toString());
                activeJson.addProperty("startTick", current.getStartTick());
                activeJson.addProperty("durationTicks", current.getDurationTicks());
                // Actual time left at the moment of saving. The server tick counter
                // restarts from 0 on every boot, so an absolute startTick alone
                // cannot be compared with the current tick after a restart and would
                // silently hand the event a fresh full duration.
                long remainingTicks = current.getRemainingTicks(server.getTickCount());
                activeJson.addProperty("remainingTicks", remainingTicks);

                // Save event-specific state
                Object eventState = current.getEvent().saveState();
                if (eventState != null) {
                    activeJson.add("eventState", GSON.toJsonTree(eventState));
                }

                root.add("activeEvent", activeJson);
            }

            // Save individual event states
            JsonObject statesObj = new JsonObject();
            for (WeeklyEvent event : registeredEvents.values()) {
                Object state = event.saveState();
                if (state != null) {
                    statesObj.add(event.getId(), GSON.toJsonTree(state));
                }
            }
            if (!statesObj.entrySet().isEmpty()) {
                root.add("eventStates", statesObj);
            }

            String json = GSON.toJson(root);
            Path parent = statePath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path tempPath = statePath.resolveSibling(statePath.getFileName() + ".tmp");
            Files.writeString(tempPath, json);
            try {
                Files.move(tempPath, statePath, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tempPath, statePath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOGGER.error("Failed to save weekly event state", e);
        }
    }

    /**
     * Implementation of ActiveEvent.
     */
    static class ActiveEventImpl implements ActiveEvent {
        private final WeeklyEvent event;
        private final UUID runId;
        private final long startTick;
        private final long durationTicks;

        ActiveEventImpl(WeeklyEvent event, UUID runId, long startTick, long durationTicks) {
            this.event = event;
            this.runId = runId;
            this.startTick = startTick;
            this.durationTicks = durationTicks;
        }

        @Override
        public WeeklyEvent getEvent() {
            return event;
        }

        @Override
        public UUID getRunId() {
            return runId;
        }

        @Override
        public long getStartTick() {
            return startTick;
        }

        @Override
        public long getDurationTicks() {
            return durationTicks;
        }

        @Override
        public long getExpiryTick() {
            if (durationTicks <= 0) {
                return 0; // No expiry
            }
            return startTick + durationTicks;
        }

        @Override
        public boolean isExpired(long currentTick) {
            if (durationTicks <= 0) {
                return false; // No timeout
            }
            return currentTick >= getExpiryTick();
        }

        @Override
        public long getRemainingTicks(long currentTick) {
            if (durationTicks <= 0) {
                return 0;
            }
            return Math.max(0, getExpiryTick() - currentTick);
        }
    }

    /**
     * Implementation of WeeklyEventContext.
     */
    private class WeeklyEventContextImpl implements WeeklyEvent.WeeklyEventContext {
        private final WeeklyEvent event;
        private final long durationTicks;
        private final long startTick;
        private final UUID runId;
        private final MinecraftServer server;

        WeeklyEventContextImpl(WeeklyEvent event, long durationTicks, long startTick, UUID runId, MinecraftServer server) {
            this.event = event;
            this.durationTicks = durationTicks;
            this.startTick = startTick;
            this.runId = runId;
            this.server = server;
        }

        @Override
        public WeeklyEventManager getEventManager() {
            return WeeklyEventManagerImpl.this;
        }

        @Override
        public MinecraftServer getServer() {
            return server;
        }

        @Override
        public UUID getRunId() {
            return runId;
        }

        @Override
        public long getDurationTicks() {
            return durationTicks;
        }

        @Override
        public long getStartTick() {
            return startTick;
        }

        @Override
        public boolean isRunning() {
            ActiveEventImpl current = activeEvent.get();
            return current != null && current.getRunId().equals(runId);
        }

        @Override
        public void requestStop(WeeklyEvent.StopReason reason) {
            // Events should handle their own stopping logic.
            // This method is a hint that the event should stop itself.
            // The actual stop will be processed on the next tick or by the event calling onStop.
            ActiveEventImpl current = activeEvent.get();
            if (current != null && current.getRunId().equals(runId)) {
                // Mark as requested to stop - the tick loop will handle it
                // For now, we just log it
                WeeklyEvent.LOGGER.info("Stop requested for event '{}' (runId={}), reason={}", event.getId(), runId, reason);
            }
        }
    }

    /**
     * Clears all state (for testing).
     */
    void clear() {
        registeredEvents.clear();
        activeEvent.set(null);
        statePath = null;
        serverShuttingDown = false;
        eventBossBar = null;
    }

    /**
     * Test helper to set active event for testing.
     * Package-private for test access.
     */
    void setActiveEventForTesting(ActiveEventImpl activeEvent) {
        this.activeEvent.set(activeEvent);
    }
}