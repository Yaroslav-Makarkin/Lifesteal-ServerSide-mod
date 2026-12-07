package com.jarda.lifesteal.event;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class WeeklyEventRegistryTest {

    @BeforeAll
    static void initMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        WeeklyEventRegistry.getInstance().clear();
    }

    @AfterEach
    void tearDown() {
        WeeklyEventRegistry.getInstance().clear();
    }

    @Test
    void testRegister_Success() {
        TestWeeklyEvent event = new TestWeeklyEvent("test_event", "Test Event");
        WeeklyEventRegistry.getInstance().register(event);

        Optional<WeeklyEvent> retrieved = WeeklyEventRegistry.getInstance().get("test_event");
        assertTrue(retrieved.isPresent());
        assertEquals(event, retrieved.get());
    }

    @Test
    void testRegister_DuplicateId_ThrowsException() {
        TestWeeklyEvent event1 = new TestWeeklyEvent("test_event", "Test Event 1");
        TestWeeklyEvent event2 = new TestWeeklyEvent("test_event", "Test Event 2");
        WeeklyEventRegistry.getInstance().register(event1);

        assertThrows(IllegalStateException.class, () -> WeeklyEventRegistry.getInstance().register(event2));
    }

    @Test
    void testRegister_NullId_ThrowsException() {
        TestWeeklyEvent event = new TestWeeklyEvent(null, "Test Event");
        assertThrows(IllegalArgumentException.class, () -> WeeklyEventRegistry.getInstance().register(event));
    }

    @Test
    void testRegister_BlankId_ThrowsException() {
        TestWeeklyEvent event = new TestWeeklyEvent("   ", "Test Event");
        assertThrows(IllegalArgumentException.class, () -> WeeklyEventRegistry.getInstance().register(event));
    }

    @Test
    void testUnregister() {
        TestWeeklyEvent event = new TestWeeklyEvent("test_event", "Test Event");
        WeeklyEventRegistry.getInstance().register(event);

        WeeklyEvent unregistered = WeeklyEventRegistry.getInstance().unregister("test_event");
        assertEquals(event, unregistered);
        assertFalse(WeeklyEventRegistry.getInstance().get("test_event").isPresent());
    }

    @Test
    void testUnregister_NotFound_ReturnsNull() {
        WeeklyEvent unregistered = WeeklyEventRegistry.getInstance().unregister("nonexistent");
        assertNull(unregistered);
    }

    @Test
    void testGetAll() {
        TestWeeklyEvent event1 = new TestWeeklyEvent("event1", "Event 1");
        TestWeeklyEvent event2 = new TestWeeklyEvent("event2", "Event 2");
        WeeklyEventRegistry.getInstance().register(event1);
        WeeklyEventRegistry.getInstance().register(event2);

        assertEquals(2, WeeklyEventRegistry.getInstance().getAll().size());
    }

    @Test
    void testContains() {
        TestWeeklyEvent event = new TestWeeklyEvent("test_event", "Test Event");
        WeeklyEventRegistry.getInstance().register(event);

        assertTrue(WeeklyEventRegistry.getInstance().contains("test_event"));
        assertFalse(WeeklyEventRegistry.getInstance().contains("nonexistent"));
    }

    @Test
    void testSize() {
        assertEquals(0, WeeklyEventRegistry.getInstance().size());

        TestWeeklyEvent event1 = new TestWeeklyEvent("event1", "Event 1");
        WeeklyEventRegistry.getInstance().register(event1);
        assertEquals(1, WeeklyEventRegistry.getInstance().size());

        TestWeeklyEvent event2 = new TestWeeklyEvent("event2", "Event 2");
        WeeklyEventRegistry.getInstance().register(event2);
        assertEquals(2, WeeklyEventRegistry.getInstance().size());
    }

    @Test
    void testClear() {
        TestWeeklyEvent event = new TestWeeklyEvent("test_event", "Test Event");
        WeeklyEventRegistry.getInstance().register(event);
        assertEquals(1, WeeklyEventRegistry.getInstance().size());

        WeeklyEventRegistry.getInstance().clear();
        assertEquals(0, WeeklyEventRegistry.getInstance().size());
    }

    // === Test Event Implementation ===

    private static class TestWeeklyEvent implements WeeklyEvent {
        private final String id;
        private final String displayName;
        private boolean initializeCalled = false;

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
            return 1000L;
        }

        @Override
        public void initialize(net.minecraft.server.MinecraftServer server) {
            initializeCalled = true;
        }

        @Override
        public void onStart(net.minecraft.server.MinecraftServer server, WeeklyEventContext context) {}

        @Override
        public void onStop(net.minecraft.server.MinecraftServer server, WeeklyEventContext context, StopReason reason) {}

        boolean wasInitializeCalled() { return initializeCalled; }
    }
}