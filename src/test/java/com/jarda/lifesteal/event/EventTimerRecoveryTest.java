package com.jarda.lifesteal.event;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * BUG B — event timer must not be reset by a restart.
 *
 * The persisted state used to hold only an absolute {@code startTick}, but
 * {@code MinecraftServer#getTickCount()} restarts from 0 on every boot. After a
 * restart the stale {@code startTick + durationTicks} lay far in the future, so the
 * event was still active but effectively had a fresh full duration.
 */
class EventTimerRecoveryTest {

    private final UUID runId = UUID.randomUUID();
    private final RecordingEvent event = new RecordingEvent("timer_event");

    /** Long duration so a full-duration restore is clearly distinguishable. */
    private static final long DURATION = 1_000_000L;

    @Test
    void restoreKeepsRemainingDurationInsteadOfGrantingFullDuration() {
        long remaining = 4_000L;

        // What loadState must compute: a startTick such that expiry == now + remaining.
        long restoredStartTick = WeeklyEventManagerImpl.restoredStartTick(1_000L, remaining, DURATION);

        var restored = new WeeklyEventManagerImpl.ActiveEventImpl(event, runId, restoredStartTick, DURATION);

        assertEquals(remaining, restored.getRemainingTicks(1_000L),
                "restart must restore the remaining duration, not the full duration");
        assertEquals(1_000L + remaining, restored.getExpiryTick());
        assertFalse(restored.isExpired(1_000L));
        assertTrue(restored.isExpired(1_000L + remaining));
    }

    @Test
    void restoreNearExpiryExpiresImmediatelyRatherThanRestartingTheClock() {
        long remaining = 1L;
        long startTick = WeeklyEventManagerImpl.restoredStartTick(500L, remaining, DURATION);

        var restored = new WeeklyEventManagerImpl.ActiveEventImpl(event, runId, startTick, DURATION);

        assertEquals(1L, restored.getRemainingTicks(500L));
        assertTrue(restored.isExpired(500L + 1), "an event with 1 tick left must not get a fresh duration");
    }

    @Test
    void repeatedRestoresDoNotInflateTheDuration() {
        long remaining = 7_200L;

        // First restart writes remaining into the state file; a second restart must
        // keep the same remaining time rather than compounding it.
        long afterSecondRestart = WeeklyEventManagerImpl.restoredStartTick(500L, remaining, DURATION);
        var restored = new WeeklyEventManagerImpl.ActiveEventImpl(event, runId, afterSecondRestart, DURATION);

        assertEquals(remaining, restored.getRemainingTicks(500L),
                "repeated restarts must keep the remaining duration stable");
        assertTrue(restored.isExpired(500L + remaining),
                "an event must still expire exactly remaining ticks after a restart");
    }

    @Test
    void alreadyExpiredRemainingRestoresAsExpired() {
        long startTick = WeeklyEventManagerImpl.restoredStartTick(1_000L, 0L, DURATION);

        var restored = new WeeklyEventManagerImpl.ActiveEventImpl(event, runId, startTick, DURATION);

        assertTrue(restored.isExpired(1_000L), "zero remaining must stay expired");
        assertEquals(0L, restored.getRemainingTicks(1_000L));
    }

    @Test
    void infiniteDurationIsUnaffectedByTheRestore() {
        // durationTicks <= 0 means "runs until manually stopped".
        long startTick = WeeklyEventManagerImpl.restoredStartTick(1_000L, 5_000L, 0L);

        var restored = new WeeklyEventManagerImpl.ActiveEventImpl(event, runId, startTick, 0L);

        assertFalse(restored.isExpired(Long.MAX_VALUE / 2), "no expiry is still no expiry");
    }

    private static final class RecordingEvent implements WeeklyEvent {
        private final String id;

        private RecordingEvent(String id) {
            this.id = id;
        }

        @Override public String getId() {
            return id;
        }

        @Override public String getDisplayName() {
            return id;
        }

        @Override public String getDescription() {
            return id;
        }

        @Override public long getDefaultDurationTicks() {
            return DURATION;
        }

        @Override public void onStart(net.minecraft.server.MinecraftServer server, WeeklyEventContext context) {
        }

        @Override public void onStop(net.minecraft.server.MinecraftServer server, WeeklyEventContext context, StopReason reason) {
        }
    }
}