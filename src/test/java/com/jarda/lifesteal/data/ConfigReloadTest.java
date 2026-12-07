package com.jarda.lifesteal.data;

import com.google.gson.Gson;
import com.jarda.lifesteal.combat.CombatTagManager;
import com.jarda.lifesteal.config.LifeStealConfig;
import com.jarda.lifesteal.event.WeeklyEventManagerImpl;
import com.jarda.lifesteal.event.WeeklyEventScheduler;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * F-01: a reloaded LifeStealConfig must reach every consumer that holds a
 * reference to it, so {@code /lifesteal reload} applies without a restart.
 */
class ConfigReloadTest {

    private final Gson gson = new Gson();

    private LifeStealConfig config(String json) {
        LifeStealConfig config = gson.fromJson(json, LifeStealConfig.class);
        config.setConfigPathForTesting(Path.of("config", "lifesteal.json"));
        config.validateAndFixForTesting();
        return config;
    }

    @Test
    void playerDataManagerUsesNewConfigAfterSetConfig(@TempDir Path tempDir) {
        LifeStealConfig oldConfig = config("{\"maxHearts\":10,\"startingHearts\":5}");
        PlayerDataManager manager = new PlayerDataManager(oldConfig, tempDir.resolve("playerdata.json"));
        manager.load();

        UUID playerId = UUID.randomUUID();
        manager.getOrCreate(playerId, "Steve");
        assertEquals(5, manager.get(playerId).hearts);

        // Writes must now exceed the old maximum of 10 instead of being clamped.
        LifeStealConfig newConfig = config("{\"maxHearts\":40,\"startingHearts\":5}");
        manager.setConfig(newConfig);

        assertEquals(40, manager.getConfig().getMaxHearts(), "stale maximum must not survive a reload");

        manager.setHearts(playerId, 25);
        assertEquals(25, manager.get(playerId).hearts, "value must no longer be clamped to the old maximum");
    }

    @Test
    void newPlayerStartsWithHeartsFromReloadedConfig(@TempDir Path tempDir) {
        PlayerDataManager manager = new PlayerDataManager(config("{\"startingHearts\":5}"), tempDir.resolve("p.json"));
        manager.load();

        LifeStealConfig reloaded = config("{}");
        reloaded.startingHearts = 12;
        manager.setConfig(reloaded);

        UUID newcomer = UUID.randomUUID();
        manager.getOrCreate(newcomer, "Alex");

        assertEquals(12, manager.get(newcomer).hearts);
    }

    @Test
    void setConfigRejectsNull() {
        PlayerDataManager manager = new PlayerDataManager(config("{}"));
        assertThrows(IllegalArgumentException.class, () -> manager.setConfig(null));

        CombatTagManager combat = new CombatTagManager(null, config("{}"));
        assertThrows(IllegalArgumentException.class, () -> combat.setConfig(null));

        WeeklyEventManagerImpl events = new WeeklyEventManagerImpl(config("{}"));
        assertThrows(IllegalArgumentException.class, () -> events.setConfig(null));

        assertThrows(IllegalArgumentException.class,
                () -> new WeeklyEventScheduler(events, config("{}")).setConfig(null));
    }

    @Test
    void reloadedConfigIsIsolatedFromThePreviousInstance() {
        LifeStealConfig oldConfig = config("{\"maxHearts\":10}");
        LifeStealConfig newConfig = config("{\"maxHearts\":30}");

        assertNotEquals(oldConfig.getMaxHearts(), newConfig.getMaxHearts());
        assertEquals(10, oldConfig.getMaxHearts(), "the old instance must keep its own values");
        assertEquals(30, newConfig.getMaxHearts());
    }

    @Test
    void combatTagAndWeeklyEventsAcceptConfigSwap(@TempDir Path tempDir) throws IOException {
        Files.createDirectories(tempDir.resolve("lifesteal"));
        LifeStealConfig initial = config("{}");
        WeeklyEventManagerImpl manager = new WeeklyEventManagerImpl(initial);
        WeeklyEventScheduler scheduler = new WeeklyEventScheduler(manager, initial);
        CombatTagManager combat = new CombatTagManager(null, initial);

        LifeStealConfig reloaded = config("{}");
        reloaded.startingHearts = 12;

        manager.setConfig(reloaded);
        scheduler.setConfig(reloaded);
        combat.setConfig(reloaded);

        // A swap must not disturb unrelated state.
        assertTrue(manager.getAllEvents().isEmpty());
        assertNotNull(scheduler.getAllSchedules());
        assertFalse(combat.isServerShuttingDown());
    }
}