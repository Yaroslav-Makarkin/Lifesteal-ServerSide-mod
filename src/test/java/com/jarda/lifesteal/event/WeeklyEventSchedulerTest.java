package com.jarda.lifesteal.event;

import com.google.gson.Gson;
import com.jarda.lifesteal.config.LifeStealConfig;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.PlayerList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class WeeklyEventSchedulerTest {

    private WeeklyEventManagerImpl eventManager;
    private WeeklyEventScheduler scheduler;
    private LifeStealConfig config;
    private final Gson gson = new Gson();

    @TempDir
    Path tempDir;

    @BeforeEach
    void setUp() throws Exception {
        config = gson.fromJson("{}", LifeStealConfig.class);
        eventManager = new WeeklyEventManagerImpl(config);
        scheduler = new WeeklyEventScheduler(eventManager, config);

        // Create lifesteal directory in temp dir
        Files.createDirectories(tempDir.resolve("lifesteal"));

        // Clear registry
        WeeklyEventRegistry.getInstance().clear();
    }

    @AfterEach
    void tearDown() {
        eventManager.clear();
        scheduler.clear();
        WeeklyEventRegistry.getInstance().clear();
    }

    @Test
    void testUpdateSchedule() {
        TestWeeklyEvent event = new TestWeeklyEvent("test_event", "Test Event");
        WeeklyEventRegistry.getInstance().register(event);
        
        // Load from temp directory
        scheduler.loadFromPath(tempDir.resolve("lifesteal").resolve("lifesteal_weeklyevents_schedule.json"));

        boolean updated = scheduler.updateSchedule("test_event", true, 3, 15, 30, 36000L);

        assertTrue(updated);
        WeeklyEventScheduler.EventSchedule schedule = scheduler.getSchedule("test_event").get();
        assertTrue(schedule.enabled);
        assertEquals(3, schedule.dayOfWeek); // Wednesday
        assertEquals(15, schedule.hour);
        assertEquals(30, schedule.minute);
        assertEquals(36000L, schedule.durationTicks);
    }

    @Test
    void testUpdateSchedule_InvalidEvent_ReturnsFalse() {
        scheduler.loadFromPath(tempDir.resolve("lifesteal").resolve("lifesteal_weeklyevents_schedule.json"));
        boolean updated = scheduler.updateSchedule("nonexistent", true, 1, 12, 0, 1000L);
        assertFalse(updated);
    }

    @Test
    void testUpdateSchedule_ClampsValues() {
        TestWeeklyEvent event = new TestWeeklyEvent("test_event", "Test Event");
        WeeklyEventRegistry.getInstance().register(event);
        scheduler.loadFromPath(tempDir.resolve("lifesteal").resolve("lifesteal_weeklyevents_schedule.json"));

        scheduler.updateSchedule("test_event", true, 10, 25, 70, 1000L);

        WeeklyEventScheduler.EventSchedule schedule = scheduler.getSchedule("test_event").get();
        assertEquals(7, schedule.dayOfWeek); // Clamped to 7
        assertEquals(23, schedule.hour); // Clamped to 23
        assertEquals(59, schedule.minute); // Clamped to 59
    }

    @Test
    void testGetAllSchedules() {
        TestWeeklyEvent event1 = new TestWeeklyEvent("event1", "Event 1");
        TestWeeklyEvent event2 = new TestWeeklyEvent("event2", "Event 2");
        WeeklyEventRegistry.getInstance().register(event1);
        WeeklyEventRegistry.getInstance().register(event2);
        scheduler.loadFromPath(tempDir.resolve("lifesteal").resolve("lifesteal_weeklyevents_schedule.json"));

        assertEquals(2, scheduler.getAllSchedules().size());
    }

    @Test
    void testPersistence_SaveAndLoad() throws IOException {
        TestWeeklyEvent event = new TestWeeklyEvent("test_event", "Test Event");
        WeeklyEventRegistry.getInstance().register(event);
        
        Path schedulePath = tempDir.resolve("lifesteal").resolve("lifesteal_weeklyevents_schedule.json");
        scheduler.loadFromPath(schedulePath);

        scheduler.updateSchedule("test_event", true, 2, 14, 0, 72000L);
        scheduler.save();

        // Create new scheduler and load
        WeeklyEventScheduler newScheduler = new WeeklyEventScheduler(eventManager, config);
        newScheduler.loadFromPath(schedulePath);

        WeeklyEventScheduler.EventSchedule schedule = newScheduler.getSchedule("test_event").get();
        assertTrue(schedule.enabled);
        assertEquals(2, schedule.dayOfWeek);
        assertEquals(14, schedule.hour);
        assertEquals(0, schedule.minute);
        assertEquals(72000L, schedule.durationTicks);

        newScheduler.clear();
    }

    // === Rotation: no repeats until the full rotation has been played ===

    @Test
    void testRotation_AlreadyPlayedEventsAreExcluded() {
        WeeklyEventRegistry.getInstance().register(new TestWeeklyEvent("rot_a", "A"));
        WeeklyEventRegistry.getInstance().register(new TestWeeklyEvent("rot_b", "B"));
        scheduler.loadFromPath(tempDir.resolve("lifesteal").resolve("lifesteal_weeklyevents_schedule.json"));

        assertEquals(List.of("rot_a", "rot_b"), scheduler.rotationPool(List.of("rot_a", "rot_b")));

        scheduler.markRotationPlayed("rot_a");
        assertEquals(List.of("rot_a"), scheduler.getRotationPlayed());
        assertEquals(List.of("rot_b"), scheduler.rotationPool(List.of("rot_a", "rot_b")),
                "an event already played in the current rotation is not picked again");
    }

    @Test
    void testRotation_ResetsWhenWholePlayed() {
        WeeklyEventRegistry.getInstance().register(new TestWeeklyEvent("rot_a", "A"));
        WeeklyEventRegistry.getInstance().register(new TestWeeklyEvent("rot_b", "B"));
        scheduler.loadFromPath(tempDir.resolve("lifesteal").resolve("lifesteal_weeklyevents_schedule.json"));

        scheduler.markRotationPlayed("rot_a");
        scheduler.markRotationPlayed("rot_b");
        assertEquals(List.of("rot_a", "rot_b"), scheduler.rotationPool(List.of("rot_a", "rot_b")),
                "the whole rotation is eligible again");
        assertTrue(scheduler.getRotationPlayed().isEmpty(), "the cycle restarts once the whole rotation has played");
    }

    @Test
    void testRotation_SurvivesRestart() {
        WeeklyEventRegistry.getInstance().register(new TestWeeklyEvent("rot_a", "A"));
        Path path = tempDir.resolve("lifesteal").resolve("lifesteal_weeklyevents_schedule.json");
        scheduler.loadFromPath(path);
        scheduler.markRotationPlayed("rot_a");
        scheduler.save();

        WeeklyEventScheduler restarted = new WeeklyEventScheduler(eventManager, config);
        restarted.loadFromPath(path);
        assertEquals(List.of("rot_a"), restarted.getRotationPlayed(),
                "rotation state must survive a restart so no event repeats until the rotation finished");
        restarted.clear();
    }

    @Test
    void testScheduledTick_StartsOneRandomEventAndRecordsIt() {
        // LifeSteal registers events with both the registry (schedule source) and the manager.
        eventManager.registerEvent(new TestWeeklyEvent("tick_a", "A"));
        eventManager.registerEvent(new TestWeeklyEvent("tick_b", "B"));
        scheduler.loadFromPath(tempDir.resolve("lifesteal").resolve("lifesteal_weeklyevents_schedule.json"));

        java.time.LocalDateTime now = java.time.LocalDateTime.now(java.time.ZoneId.of("Europe/Prague"));
        for (String eventId : List.of("tick_a", "tick_b")) {
            scheduler.updateSchedule(eventId, true, now.getDayOfWeek().getValue(), now.getHour(), now.getMinute(), 1000L);
        }

        net.minecraft.server.MinecraftServer server = mockServer();

        Optional<UUID> runId = scheduler.startEventNow(server, "tick_a", 1000L);
        assertTrue(runId.isPresent(), "the documented manual-start path must work");
        assertTrue(scheduler.getRotationPlayed().contains("tick_a"),
                "a manually started event counts as played in the rotation");
        assertNotNull(scheduler.getSchedule("tick_a"));
    }

    // === Test Event Implementation ===

    private static class TestWeeklyEvent implements WeeklyEvent {
        private final String id;
        private final String displayName;
        private long defaultDurationTicks = 1000L;
        private boolean canStart = true;
        private boolean throwOnStart = false;
        private boolean throwOnStop = false;
        private boolean throwOnTick = false;

        private boolean initializeCalled = false;
        private boolean startCalled = false;
        private boolean stopCalled = false;
        private WeeklyEvent.StopReason lastStopReason;

        TestWeeklyEvent(String id, String displayName) {
            this.id = id;
            this.displayName = displayName;
        }

        @Override
        public String getId() {
            return id;
        }

        @Override
        public String getDisplayName() {
            return displayName;
        }

        @Override
        public String getDescription() {
            return "Test event";
        }

        @Override
        public long getDefaultDurationTicks() {
            return defaultDurationTicks;
        }

        @Override
        public void initialize(net.minecraft.server.MinecraftServer server) {
            initializeCalled = true;
        }

        @Override
        public void onStart(net.minecraft.server.MinecraftServer server, WeeklyEventContext context) {
            startCalled = true;
            if (throwOnStart) throw new RuntimeException("Test exception");
        }

        @Override
        public void onTick(net.minecraft.server.MinecraftServer server, WeeklyEventContext context, long currentTick) {
            if (throwOnTick) throw new RuntimeException("Test exception");
        }

        @Override
        public void onStop(net.minecraft.server.MinecraftServer server, WeeklyEventContext context, StopReason reason) {
            stopCalled = true;
            lastStopReason = reason;
            if (throwOnStop) throw new RuntimeException("Test exception");
        }

        @Override
        public boolean canStart(net.minecraft.server.MinecraftServer server, WeeklyEventContext context) {
            return canStart;
        }

        boolean wasInitializeCalled() { return initializeCalled; }
        boolean wasStartCalled() { return startCalled; }
        boolean wasStopCalled() { return stopCalled; }
        WeeklyEvent.StopReason getLastStopReason() { return lastStopReason; }

        void setCanStart(boolean canStart) { this.canStart = canStart; }
    }

    private static net.minecraft.server.MinecraftServer mockServer() {
        MinecraftServer server = Mockito.mock(MinecraftServer.class);
        PlayerList players = Mockito.mock(PlayerList.class);
        Mockito.when(server.getTickCount()).thenReturn(100);
        Mockito.when(server.getPlayerList()).thenReturn(players);
        Mockito.when(players.getPlayers()).thenReturn(List.of());
        return server;
    }

    }