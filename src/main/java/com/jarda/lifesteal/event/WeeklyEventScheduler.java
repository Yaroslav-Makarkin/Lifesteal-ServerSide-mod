package com.jarda.lifesteal.event;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jarda.lifesteal.config.LifeStealConfig;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Schedules weekly events based on configuration.
 * Handles the timing logic for when events should start each week.
 * Persists schedule state to survive server restarts.
 */
public final class WeeklyEventScheduler {

    private static final Logger LOGGER = LoggerFactory.getLogger("lifesteal-weeklyevents-scheduler");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final WeeklyEventManager eventManager;
    private volatile LifeStealConfig config;
    private Path schedulePath;
    private final Map<String, EventSchedule> schedules = new ConcurrentHashMap<>();
    private UUID pendingRunId;
    private String pendingEventId;
    private long pendingStartTick;
    /**
     * Event IDs already played in the current rotation, oldest first.
     * The rule is one event per weekend and no repeats until the whole rotation
     * has been played; this list is the rotation state and is persisted.
     */
    private final List<String> rotationPlayed = new ArrayList<>();
    private static final Random RANDOM = new Random();

    public WeeklyEventScheduler(WeeklyEventManager eventManager, LifeStealConfig config) {
        this.eventManager = eventManager;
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
     * Loads schedule configuration and persisted state.
     * Called during server startup.
     */
    public synchronized void load(MinecraftServer server) {
        try {
            schedulePath = server.getWorldPath(LevelResource.ROOT).resolve("lifesteal").resolve("lifesteal_weeklyevents_schedule.json");
        } catch (Exception e) {
            LOGGER.warn("Could not determine schedule path: {}", e.getMessage());
            return;
        }
        loadFromPath(schedulePath);
    }

    /**
     * Test helper to load from a specific path.
     * Package-private for test access.
     */
    synchronized void loadFromPath(Path path) {
        this.schedulePath = path;

        if (!Files.exists(schedulePath)) {
            createDefaultSchedules();
            save();
            return;
        }

        try {
            String json = Files.readString(schedulePath);
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();

            // Load schedules
            if (root.has("schedules")) {
                JsonObject schedulesObj = root.getAsJsonObject("schedules");
                for (Map.Entry<String, JsonElement> entry : schedulesObj.entrySet()) {
                    JsonObject scheduleJson = entry.getValue().getAsJsonObject();
                    EventSchedule schedule = new EventSchedule();
                    schedule.eventId = entry.getKey();
                    schedule.enabled = scheduleJson.has("enabled") && scheduleJson.get("enabled").getAsBoolean();
                    schedule.dayOfWeek = scheduleJson.has("dayOfWeek") ? scheduleJson.get("dayOfWeek").getAsInt() : 1; // Monday default
                    schedule.hour = scheduleJson.has("hour") ? scheduleJson.get("hour").getAsInt() : 12; // Noon default
                    schedule.minute = scheduleJson.has("minute") ? scheduleJson.get("minute").getAsInt() : 0;
                    schedule.durationTicks = scheduleJson.has("durationTicks") ? scheduleJson.get("durationTicks").getAsLong() : -1;
                    schedules.put(schedule.eventId, schedule);
                }
            }

            // Load the persisted rotation: events already played in the current cycle.
            if (root.has("rotation")) {
                rotationPlayed.clear();
                for (JsonElement element : root.getAsJsonArray("rotation")) {
                    if (element != null && !element.isJsonNull() && !element.getAsString().isBlank()) {
                        rotationPlayed.add(element.getAsString());
                    }
                }
            }

            // Load pending run (for recovery after restart during event)
            if (root.has("pendingRun")) {
                JsonObject pending = root.getAsJsonObject("pendingRun");
                if (pending.has("eventId") && pending.has("runId") && pending.has("startTick")) {
                    pendingEventId = pending.get("eventId").getAsString();
                    pendingRunId = UUID.fromString(pending.get("runId").getAsString());
                    pendingStartTick = pending.get("startTick").getAsLong();
                }
            }

            LOGGER.info("Loaded {} weekly event schedules", schedules.size());
        } catch (Exception e) {
            LOGGER.error("Failed to load weekly event schedules, creating defaults", e);
            createDefaultSchedules();
        }
    }

    /**
     * Creates default schedules for all registered events.
     * Each event gets a default schedule (disabled by default).
     */
    private void createDefaultSchedules() {
        schedules.clear();
        for (WeeklyEvent event : WeeklyEventRegistry.getInstance().getAll()) {
            EventSchedule schedule = new EventSchedule();
            schedule.eventId = event.getId();
            schedule.enabled = false; // Disabled by default
            schedule.dayOfWeek = DayOfWeek.MONDAY.getValue(); // 1 = Monday
            schedule.hour = 12; // Noon
            schedule.minute = 0;
            schedule.durationTicks = event.getDefaultDurationTicks();
            schedules.put(event.getId(), schedule);
        }

        // Override with specific schedule for Lava Fishing event
        // Weekend 15:00-21:00 Europe/Prague (Saturday 15:00 to Sunday 21:00 = 30 hours)
        if (schedules.containsKey("lava_fishing")) {
            EventSchedule lavaSchedule = schedules.get("lava_fishing");
            lavaSchedule.dayOfWeek = 6; // Saturday
            lavaSchedule.hour = 15; // 15:00
            lavaSchedule.minute = 0;
            lavaSchedule.durationTicks = 30L * 60L * 60L * 20L; // 30 hours in ticks
            // Note: enabled remains false by default, admin must enable
        }
    }

    /**
     * Saves the current schedule state to disk.
     */
    public synchronized void save() {
        if (schedulePath == null) {
            return;
        }
        try {
            JsonObject root = new JsonObject();

            JsonObject schedulesObj = new JsonObject();
            for (EventSchedule schedule : schedules.values()) {
                JsonObject scheduleJson = new JsonObject();
                scheduleJson.addProperty("enabled", schedule.enabled);
                scheduleJson.addProperty("dayOfWeek", schedule.dayOfWeek);
                scheduleJson.addProperty("hour", schedule.hour);
                scheduleJson.addProperty("minute", schedule.minute);
                scheduleJson.addProperty("durationTicks", schedule.durationTicks);
                schedulesObj.add(schedule.eventId, scheduleJson);
            }
            root.add("schedules", schedulesObj);

            // Save pending run if exists
            if (pendingRunId != null && pendingEventId != null) {
                JsonObject pending = new JsonObject();
                pending.addProperty("eventId", pendingEventId);
                pending.addProperty("runId", pendingRunId.toString());
                pending.addProperty("startTick", pendingStartTick);
                root.add("pendingRun", pending);
            }

            // Persist the rotation so the sound of no-repeats survives restarts.
            JsonArray rotation = new JsonArray();
            for (String played : rotationPlayed) {
                rotation.add(played);
            }
            root.add("rotation", rotation);

            String json = GSON.toJson(root);
            Path parent = schedulePath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path tempPath = schedulePath.resolveSibling(schedulePath.getFileName() + ".tmp");
            Files.writeString(tempPath, json);
            try {
                Files.move(tempPath, schedulePath, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tempPath, schedulePath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOGGER.error("Failed to save weekly event schedules", e);
        }
    }

    /**
     * Called each tick to check if any scheduled event should start.
     * This should be called from a ServerTickEvents callback.
     */
    public void tick(MinecraftServer server) {
        long currentTick = server.getTickCount();

        // Check if there's a pending run from a previous session that needs to be recovered
        if (pendingRunId != null && pendingEventId != null) {
            // Check if the event is still running (via event manager)
            if (!eventManager.hasActiveEvent()) {
                // Event was running but stopped - clear pending state
                LOGGER.info("Recovered: event '{}' was running but not active, clearing pending state", pendingEventId);
                pendingRunId = null;
                pendingEventId = null;
                pendingStartTick = 0;
                save();
            }
            // If event is still active, the event manager will handle it
        }

        // Check scheduled events
        if (server.getTickCount() % 20 != 0) {
            // Only check once per second (20 ticks) to avoid excessive computation
            return;
        }

        LocalDateTime now = LocalDateTime.now(ZoneId.of("Europe/Prague"));
        int currentDayOfWeek = now.getDayOfWeek().getValue(); // 1 = Monday
        int currentHour = now.getHour();
        int currentMinute = now.getMinute();

        // Collect the events that are scheduled for this exact moment.
        List<String> candidates = new ArrayList<>();
        for (EventSchedule schedule : schedules.values()) {
            if (schedule.enabled && schedule.dayOfWeek == currentDayOfWeek
                    && schedule.hour == currentHour && schedule.minute == currentMinute) {
                candidates.add(schedule.eventId);
            }
        }
        if (candidates.isEmpty()) {
            return;
        }

        // One random event per weekend: a pending run means this window already
        // had its event, and a running event is never superseded by the schedule.
        if (pendingEventId != null || eventManager.hasActiveEvent()) {
            return;
        }

        // No repeats until the full rotation has been played.
        List<String> pool = rotationPool(candidates);
        String chosen = pool.get(RANDOM.nextInt(pool.size()));

        LOGGER.info("Starting scheduled weekly event: {}", chosen);
        Optional<UUID> runId = eventManager.startEvent(server, chosen,
                durationOf(chosen));

        if (runId.isPresent()) {
            markRotationPlayed(chosen);
            pendingRunId = runId.get();
            pendingEventId = chosen;
            pendingStartTick = currentTick;
            save();
        } else {
            // The event refused to start (e.g. no participants): it is NOT recorded
            // as played, so the scheduler retries it on the next tick.
            LOGGER.warn("Failed to start scheduled event: {}", chosen);
        }
    }

    /**
     * Duration override for an event, or null to let the event use its own default.
     */
    private Long durationOf(String eventId) {
        EventSchedule schedule = schedules.get(eventId);
        return schedule != null && schedule.durationTicks > 0 ? schedule.durationTicks : null;
    }

    /**
     * Records an event as played in the current rotation (manual admin start or a
     * successful scheduled pick). Package-private so tests can pin the rotation
     * rules without scheduling them.
     */
    void markRotationPlayed(String eventId) {
        if (!rotationPlayed.contains(eventId)) {
            rotationPlayed.add(eventId);
        }
    }

    /**
     * Manually triggers an event to start now (admin command).
     */
    public Optional<UUID> startEventNow(MinecraftServer server, String eventId, Long durationTicks) {
        EventSchedule schedule = schedules.get(eventId);
        long duration = durationTicks != null ? durationTicks : (schedule != null && schedule.durationTicks > 0 ? schedule.durationTicks : -1);
        Optional<UUID> runId = eventManager.startEvent(server, eventId, duration > 0 ? duration : null);
        if (runId.isPresent()) {
            markRotationPlayed(eventId);
            pendingRunId = runId.get();
            pendingEventId = eventId;
            pendingStartTick = server.getTickCount();
            save();
        }
        return runId;
    }

    /**
     * Stops the currently running event (admin command).
     */
    public boolean stopCurrentEvent(MinecraftServer server) {
        boolean stopped = eventManager.stopCurrentEvent(server, WeeklyEvent.StopReason.CANCELLED);
        if (stopped) {
            pendingRunId = null;
            pendingEventId = null;
            pendingStartTick = 0;
            save();
        }
        return stopped;
    }

    /**
     * Gets the schedule for an event.
     */
    public Optional<EventSchedule> getSchedule(String eventId) {
        return Optional.ofNullable(schedules.get(eventId));
    }

    /**
     * Updates the schedule for an event (admin command).
     */
    public boolean updateSchedule(String eventId, boolean enabled, int dayOfWeek, int hour, int minute, long durationTicks) {
        EventSchedule schedule = schedules.get(eventId);
        if (schedule == null) {
            return false;
        }
        schedule.enabled = enabled;
        schedule.dayOfWeek = Math.max(1, Math.min(7, dayOfWeek));
        schedule.hour = Math.max(0, Math.min(23, hour));
        schedule.minute = Math.max(0, Math.min(59, minute));
        schedule.durationTicks = durationTicks;
        save();
        return true;
    }

    /**
     * Gets all schedules.
     */
    public Map<String, EventSchedule> getAllSchedules() {
        return Map.copyOf(schedules);
    }

    /**
     * Internal schedule representation.
     */
    public static class EventSchedule {
        public String eventId;
        public boolean enabled = false;
        public int dayOfWeek = 1; // 1 = Monday
        public int hour = 12;
        public int minute = 0;
        public long durationTicks = -1; // -1 = use event default
    }

    /**
     * Clears all state (for testing).
     */
    void clear() {
        schedules.clear();
        pendingRunId = null;
        pendingEventId = null;
        pendingStartTick = 0;
        rotationPlayed.clear();
        schedulePath = null;
    }

    /**
     * Event IDs already played in the current rotation, oldest first.
     */
    public List<String> getRotationPlayed() {
        return Collections.unmodifiableList(new ArrayList<>(rotationPlayed));
    }

    /**
     * Picks which of the events scheduled for the current window may start.
     * Events already played in the current rotation are skipped; when every
     * candidate has been played the rotation restarts (new cycle).
     */
    List<String> rotationPool(List<String> candidates) {
        List<String> fresh = new ArrayList<>();
        for (String candidate : candidates) {
            if (!rotationPlayed.contains(candidate)) {
                fresh.add(candidate);
            }
        }
        if (!fresh.isEmpty()) {
            return fresh;
        }
        // Whole rotation played: the next cycle starts fresh.
        rotationPlayed.clear();
        return new ArrayList<>(candidates);
    }
}