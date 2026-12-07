package com.jarda.lifesteal;

import com.jarda.lifesteal.combat.CombatTagManager;
import com.jarda.lifesteal.config.LifeStealConfig;
import com.jarda.lifesteal.data.PlayerDataManager;
import com.jarda.lifesteal.event.WeeklyEventManager;
import com.jarda.lifesteal.event.WeeklyEventManagerImpl;
import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * F-02: the authoritative player data store must be the LAST thing written during
 * shutdown, so a crash mid-shutdown cannot lose hearts, kills, deaths or the
 * consumed-item deduplication set. Ordering is asserted against real manager
 * methods recording their own call order, so no Minecraft classes are involved.
 */
class ShutdownPersistenceOrderTest {

    private final Gson gson = new Gson();
    private final List<String> calls = new ArrayList<>();

    @Test
    void playerDataIsPersistedAfterCombatTagsAndWeeklyEvents() throws Exception {
        RecordingPlayerData playerData = new RecordingPlayerData();
        RecordingCombatTags combatTags = new RecordingCombatTags();
        RecordingWeeklyEvents weeklyEvents = new RecordingWeeklyEvents();

        inject(playerData, combatTags, weeklyEvents);
        try {
            LifeSteal.persistAllOnShutdown(null);

            assertEquals(List.of(
                    "combatTags.setServerShuttingDown",
                    "weeklyEvents.onServerStop",
                    "combatTags.save",
                    "combatTags.clearAll",
                    "playerData.save"
            ), calls,
                    "auxiliary state must be persisted before the authoritative player data");
        } finally {
            inject(null, null, null);
        }
    }

    @Test
    void shutdownFlagIsSetBeforeAnyCombatStateIsPersisted() throws Exception {
        RecordingPlayerData playerData = new RecordingPlayerData();
        RecordingCombatTags combatTags = new RecordingCombatTags();
        RecordingWeeklyEvents weeklyEvents = new RecordingWeeklyEvents();

        inject(playerData, combatTags, weeklyEvents);
        try {
            LifeSteal.persistAllOnShutdown(null);

            assertEquals("combatTags.setServerShuttingDown", calls.get(0),
                    "the shutdown flag must be raised first so combat-logout deaths are disabled");
        } finally {
            inject(null, null, null);
        }
    }

    @Test
    void shutdownIsSafeWhenNoManagersAreInitialised() throws Exception {
        inject(null, null, null);

        assertDoesNotThrow(() -> LifeSteal.persistAllOnShutdown(null));
        assertTrue(calls.isEmpty());
    }

    @Test
    void playerDataSaveFailureIsNotMasked() throws Exception {
        FailingPlayerData playerData = new FailingPlayerData();
        RecordingCombatTags combatTags = new RecordingCombatTags();
        RecordingWeeklyEvents weeklyEvents = new RecordingWeeklyEvents();

        inject(playerData, combatTags, weeklyEvents);
        try {
            // Auxiliary state must already be flushed by the time player data runs,
            // so a failing player-data write leaves the derived state on disk.
            assertThrows(IllegalStateException.class, () -> LifeSteal.persistAllOnShutdown(null));
            assertEquals(List.of("combatTags.setServerShuttingDown", "weeklyEvents.onServerStop",
                    "combatTags.save", "combatTags.clearAll", "playerData.save"), calls);
        } finally {
            inject(null, null, null);
        }
    }

    @Test
    void auxiliaryFailureDoesNotSkipTheAuthoritativeSave() throws Exception {
        RecordingPlayerData playerData = new RecordingPlayerData();
        ThrowingCombatTags combatTags = new ThrowingCombatTags();
        RecordingWeeklyEvents weeklyEvents = new RecordingWeeklyEvents();

        inject(playerData, combatTags, weeklyEvents);
        try {
            LifeSteal.persistAllOnShutdown(null);

            assertEquals(List.of("combatTags.setServerShuttingDown", "weeklyEvents.onServerStop",
                    "combatTags.save", "playerData.save"), calls,
                    "a failing auxiliary store must not skip the authoritative player data write");
        } finally {
            inject(null, null, null);
        }
    }

    private void inject(PlayerDataManager playerData, CombatTagManager combatTags, WeeklyEventManager weeklyEvents) throws Exception {
        set("playerDataManager", playerData);
        set("combatTagManager", combatTags);
        set("weeklyEventManager", weeklyEvents);
    }

    private void set(String fieldName, Object value) throws Exception {
        Field field = LifeSteal.class.getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(null, value);
    }

    private LifeStealConfig config() {
        return gson.fromJson("{}", LifeStealConfig.class);
    }

    private final class RecordingPlayerData extends PlayerDataManager {
        RecordingPlayerData() {
            super(config());
        }

        @Override
        public synchronized void save() {
            calls.add("playerData.save");
        }
    }

    private final class FailingPlayerData extends PlayerDataManager {
        FailingPlayerData() {
            super(config());
        }

        @Override
        public synchronized void save() {
            calls.add("playerData.save");
            throw new IllegalStateException("simulated player-data write failure");
        }
    }

    private final class ThrowingCombatTags extends CombatTagManager {
        ThrowingCombatTags() {
            super(null, config());
        }

        @Override
        public void setServerShuttingDown(boolean shuttingDown) {
            calls.add("combatTags.setServerShuttingDown");
        }

        @Override
        public void save() {
            calls.add("combatTags.save");
            throw new IllegalStateException("simulated combat-tag write failure");
        }
    }

    private final class RecordingCombatTags extends CombatTagManager {
        RecordingCombatTags() {
            super(null, config());
        }

        @Override
        public void setServerShuttingDown(boolean shuttingDown) {
            calls.add("combatTags.setServerShuttingDown");
        }

        @Override
        public void save() {
            calls.add("combatTags.save");
        }

        @Override
        public void clearAll() {
            calls.add("combatTags.clearAll");
        }
    }

    private final class RecordingWeeklyEvents implements WeeklyEventManager {
        @Override
        public void onServerStop(net.minecraft.server.MinecraftServer server) {
            calls.add("weeklyEvents.onServerStop");
        }

        @Override
        public void setConfig(LifeStealConfig config) {
        }

        @Override
        public void registerEvent(com.jarda.lifesteal.event.WeeklyEvent event) {
        }

        @Override
        public boolean unregisterEvent(String eventId) {
            return false;
        }

        @Override
        public java.util.Optional<com.jarda.lifesteal.event.WeeklyEvent> getEvent(String eventId) {
            return java.util.Optional.empty();
        }

        @Override
        public java.util.Collection<com.jarda.lifesteal.event.WeeklyEvent> getAllEvents() {
            return java.util.List.of();
        }

        @Override
        public java.util.Optional<java.util.UUID> startEvent(net.minecraft.server.MinecraftServer server, String eventId, Long durationTicks) {
            return java.util.Optional.empty();
        }

        @Override
        public boolean stopCurrentEvent(net.minecraft.server.MinecraftServer server, com.jarda.lifesteal.event.WeeklyEvent.StopReason reason) {
            return false;
        }

        @Override
        public java.util.Optional<ActiveEvent> getActiveEvent() {
            return java.util.Optional.empty();
        }

        @Override
        public boolean hasActiveEvent() {
            return false;
        }

        @Override
        public void tick(net.minecraft.server.MinecraftServer server) {
        }

        @Override
        public void onServerStart(net.minecraft.server.MinecraftServer server) {
        }

        @Override
        public void onPlayerJoin(net.minecraft.server.level.ServerPlayer player) {
        }

        @Override
        public void onPlayerRespawn(net.minecraft.server.level.ServerPlayer player) {
        }
    }
}