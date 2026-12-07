package com.jarda.lifesteal.event;

import com.google.gson.Gson;
import com.jarda.lifesteal.config.LifeStealConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class WeeklyEventManagerTest {

    private WeeklyEventManagerImpl eventManager;
    private LifeStealConfig config;
    private final Gson gson = new Gson();

    @BeforeEach
    void setUp() {
        config = gson.fromJson("{}", LifeStealConfig.class);
        eventManager = new WeeklyEventManagerImpl(config);

        // Clear registry before each test
        WeeklyEventRegistry.getInstance().clear();
    }

    @AfterEach
    void tearDown() {
        eventManager.clear();
        WeeklyEventRegistry.getInstance().clear();
    }

    // === Registration Tests ===

    @Test
    void testRegisterEvent_Success() {
        TestWeeklyEvent event = new TestWeeklyEvent("test_event", "Test Event");
        eventManager.registerEvent(event);

        Optional<WeeklyEvent> retrieved = eventManager.getEvent("test_event");
        assertTrue(retrieved.isPresent());
        assertEquals(event, retrieved.get());
    }

    @Test
    void testRegisterEvent_DuplicateId_ThrowsException() {
        TestWeeklyEvent event1 = new TestWeeklyEvent("test_event", "Test Event 1");
        TestWeeklyEvent event2 = new TestWeeklyEvent("test_event", "Test Event 2");
        eventManager.registerEvent(event1);

        assertThrows(IllegalStateException.class, () -> eventManager.registerEvent(event2));
    }

    @Test
    void testRegisterEvent_NullId_ThrowsException() {
        TestWeeklyEvent event = new TestWeeklyEvent(null, "Test Event");
        assertThrows(IllegalArgumentException.class, () -> eventManager.registerEvent(event));
    }

    @Test
    void testRegisterEvent_BlankId_ThrowsException() {
        TestWeeklyEvent event = new TestWeeklyEvent("   ", "Test Event");
        assertThrows(IllegalArgumentException.class, () -> eventManager.registerEvent(event));
    }

    @Test
    void testUnregisterEvent_Success() {
        TestWeeklyEvent event = new TestWeeklyEvent("test_event", "Test Event");
        eventManager.registerEvent(event);

        boolean unregistered = eventManager.unregisterEvent("test_event");
        assertTrue(unregistered);
        assertFalse(eventManager.getEvent("test_event").isPresent());
    }

    @Test
    void testUnregisterEvent_NotFound_ReturnsFalse() {
        boolean unregistered = eventManager.unregisterEvent("nonexistent");
        assertFalse(unregistered);
    }

    @Test
    void testUnregisterEvent_RunningEvent_ThrowsException() {
        TestWeeklyEvent event = new TestWeeklyEvent("test_event", "Test Event");
        eventManager.registerEvent(event);
        
        // Manually set active event to simulate running state
        UUID runId = UUID.randomUUID();
        WeeklyEventManagerImpl.ActiveEventImpl activeEvent = new WeeklyEventManagerImpl.ActiveEventImpl(event, runId, 1000, 1000L);
        eventManager.setActiveEventForTesting(activeEvent);

        assertThrows(IllegalStateException.class, () -> eventManager.unregisterEvent("test_event"));
    }

    @Test
    void testGetAllEvents() {
        TestWeeklyEvent event1 = new TestWeeklyEvent("event1", "Event 1");
        TestWeeklyEvent event2 = new TestWeeklyEvent("event2", "Event 2");
        eventManager.registerEvent(event1);
        eventManager.registerEvent(event2);

        assertEquals(2, eventManager.getAllEvents().size());
    }

    // === ActiveEvent Tests (using direct construction) ===

    @Test
    void testActiveEvent_GetExpiryTick() {
        TestWeeklyEvent event = new TestWeeklyEvent("test_event", "Test Event");
        UUID runId = UUID.randomUUID();
        long startTick = 1000;
        long durationTicks = 1000L;
        
        WeeklyEventManagerImpl.ActiveEventImpl active = new WeeklyEventManagerImpl.ActiveEventImpl(event, runId, startTick, durationTicks);

        assertEquals(durationTicks, active.getDurationTicks());
        assertEquals(startTick + durationTicks, active.getExpiryTick());
    }

    @Test
    void testActiveEvent_IsExpired() {
        TestWeeklyEvent event = new TestWeeklyEvent("test_event", "Test Event");
        UUID runId = UUID.randomUUID();
        long startTick = 1000;
        long durationTicks = 100L;
        
        WeeklyEventManagerImpl.ActiveEventImpl active = new WeeklyEventManagerImpl.ActiveEventImpl(event, runId, startTick, durationTicks);

        assertFalse(active.isExpired(1050));
        assertTrue(active.isExpired(1150));
    }

    @Test
    void testActiveEvent_GetRemainingTicks() {
        TestWeeklyEvent event = new TestWeeklyEvent("test_event", "Test Event");
        UUID runId = UUID.randomUUID();
        long startTick = 1000;
        long durationTicks = 1000L;
        
        WeeklyEventManagerImpl.ActiveEventImpl active = new WeeklyEventManagerImpl.ActiveEventImpl(event, runId, startTick, durationTicks);

        assertEquals(1000L, active.getRemainingTicks(1000));
        assertEquals(500L, active.getRemainingTicks(1500));
        assertEquals(0L, active.getRemainingTicks(2500));
    }

    @Test
    void testActiveEvent_NoTimeout_ReturnsZero() {
        TestWeeklyEvent event = new TestWeeklyEvent("test_event", "Test Event");
        UUID runId = UUID.randomUUID();
        long startTick = 1000;
        long durationTicks = -1L;
        
        WeeklyEventManagerImpl.ActiveEventImpl active = new WeeklyEventManagerImpl.ActiveEventImpl(event, runId, startTick, durationTicks);

        assertEquals(0L, active.getExpiryTick());
        assertEquals(0L, active.getRemainingTicks(10000));
        assertFalse(active.isExpired(10000));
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
        private int tickCount = 0;
        private UUID lastRunId;
        private long lastTick;
        private WeeklyEvent.StopReason lastStopReason;
        private Object savedState;
        private Object loadedState;

        TestWeeklyEvent(String id, String displayName) {
            this.id = id;
            this.displayName = displayName;
        }

        void setDefaultDurationTicks(long ticks) {
            this.defaultDurationTicks = ticks;
        }

        void setCanStart(boolean canStart) {
            this.canStart = canStart;
        }

        void setThrowOnStart(boolean throwOnStart) {
            this.throwOnStart = throwOnStart;
        }

        void setThrowOnStop(boolean throwOnStop) {
            this.throwOnStop = throwOnStop;
        }

        void setThrowOnTick(boolean throwOnTick) {
            this.throwOnTick = throwOnTick;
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
            lastRunId = context.getRunId();
            if (throwOnStart) {
                throw new RuntimeException("Test exception on start");
            }
        }

        @Override
        public void onTick(net.minecraft.server.MinecraftServer server, WeeklyEventContext context, long currentTick) {
            tickCount++;
            lastTick = currentTick;
            if (throwOnTick) {
                throw new RuntimeException("Test exception on tick");
            }
        }

        @Override
        public void onStop(net.minecraft.server.MinecraftServer server, WeeklyEventContext context, StopReason reason) {
            stopCalled = true;
            lastStopReason = reason;
            if (throwOnStop) {
                throw new RuntimeException("Test exception on stop");
            }
        }

        @Override
        public boolean canStart(net.minecraft.server.MinecraftServer server, WeeklyEventContext context) {
            return canStart;
        }

        @Override
        public Object saveState() {
            return savedState;
        }

        @Override
        public void loadState(Object state) {
            loadedState = state;
        }

        // Test helpers
        boolean wasInitializeCalled() { return initializeCalled; }
        boolean wasStartCalled() { return startCalled; }
        boolean wasStopCalled() { return stopCalled; }
        int getTickCount() { return tickCount; }
        UUID getLastRunId() { return lastRunId; }
        long getLastTick() { return lastTick; }
        WeeklyEvent.StopReason getLastStopReason() { return lastStopReason; }
        Object getSavedState() { return savedState; }
        Object getLoadedState() { return loadedState; }
    }
}