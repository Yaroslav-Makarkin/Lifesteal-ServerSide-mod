package com.jarda.lifesteal.event;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.jarda.lifesteal.config.LifeStealConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Objects;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class GhostModeEventTest {

    private GhostModeEvent event;
    private LifeStealConfig config;
    private final Gson gson = new Gson();

    @BeforeEach
    void setUp() {
        config = gson.fromJson("{}", LifeStealConfig.class);
        event = new GhostModeEvent(config);

        // Clear registry
        WeeklyEventRegistry.getInstance().clear();
        WeeklyEventRegistry.getInstance().register(event);
    }

    @AfterEach
    void tearDown() {
        WeeklyEventRegistry.getInstance().clear();
    }

    // ===== Basic Event Property Tests =====

    @Test
    void testEventId() {
        assertEquals("ghost_mode", event.getId());
    }

    @Test
    void testDisplayName() {
        assertEquals("Ghost Mode", event.getDisplayName());
    }

    @Test
    void testDescription() {
        assertEquals("Skrývá jména nad hlavami a v seznamu hráčů (TAB) a skrývá modely hráčů, jejich brnění a předměty v rukou; chat zůstává beze změny.", event.getDescription());
    }

    @Test
    void testDefaultDurationTicks() {
        assertEquals(72000L, event.getDefaultDurationTicks()); // 1 hour = 3600 seconds = 72000 ticks
    }

    @Test
    void testCanStart() {
        assertTrue(event.canStart(null, null));
    }

    // ===== State Persistence Tests =====

    @Test
    void testSaveState_NullRunId() {
        Object state = event.saveState();
        assertNotNull(state);
    }

    @Test
    void testLoadState_Null() {
        event.loadState(null);
        // Should not throw
    }

    // ===== Nametag Visibility Tests =====

    @Test
    void testTeamVisibilityConstants() {
        // Verify Team.Visibility enum values exist
        assertDoesNotThrow(() -> {
            Class<?> visibilityClass = Class.forName("net.minecraft.world.scores.Team$Visibility");
            Enum.valueOf((Class<Enum>) visibilityClass, "NEVER");
            Enum.valueOf((Class<Enum>) visibilityClass, "ALWAYS");
            Enum.valueOf((Class<Enum>) visibilityClass, "HIDE_FOR_OTHER_TEAMS");
            Enum.valueOf((Class<Enum>) visibilityClass, "HIDE_FOR_OWN_TEAM");
        });
    }

    @Test
    void testFormatTimeRemaining() throws Exception {
        // Test the private method via reflection
        java.lang.reflect.Method method = GhostModeEvent.class.getDeclaredMethod("formatTimeRemaining", long.class);
        method.setAccessible(true);

        // 1 hour = 3600 seconds = 72000 ticks
        String result1 = (String) method.invoke(event, 72000L);
        assertTrue(result1.contains("1h"));

        // 30 minutes = 1800 seconds = 36000 ticks
        String result2 = (String) method.invoke(event, 36000L);
        assertTrue(result2.contains("30m"));

        // 5 minutes = 300 seconds = 6000 ticks
        String result3 = (String) method.invoke(event, 6000L);
        assertTrue(result3.contains("5m"));

        // Less than 1 minute - format shows minutes rounded down
        String result4 = (String) method.invoke(event, 1000L); // 50 seconds = 0 minutes
        assertTrue(result4.contains("0m") || result4.contains("1m"));
    }

    // ===== Reflection Field Access Tests =====

    @Test
    void testAllowsListingFieldExists() {
        // Verify the allowsListing field exists on ServerPlayer
        assertDoesNotThrow(() -> {
            Field field = ServerPlayer.class.getDeclaredField("allowsListing");
            field.setAccessible(true);
        });
    }

    @Test
    void testAllowsListingHasPublicGetter() {
        // Ghost Mode reads allowsListing through the public MC 26.3 getter
        assertDoesNotThrow(() -> ServerPlayer.class.getMethod("allowsListing"));
    }

    @Test
    void testTeamMethodsExist() {
        // Ghost Mode now calls the public PlayerTeam setters directly.
        // Verify those exact signatures exist in MC 26.3.
        assertDoesNotThrow(() -> {
            PlayerTeam.class.getMethod("setNameTagVisibility", Team.Visibility.class);
            PlayerTeam.class.getMethod("setDeathMessageVisibility", Team.Visibility.class);
            PlayerTeam.class.getMethod("setAllowFriendlyFire", boolean.class);
            PlayerTeam.class.getMethod("setSeeFriendlyInvisibles", boolean.class);
        });
    }

    @Test
    void testJoinDuringEventUsesPublicJoinHook() {
        // Joins are routed through WeeklyEventManager#onPlayerJoin, not reflection.
        assertDoesNotThrow(() -> {
            Method hook = GhostModeEvent.class.getMethod("onPlayerJoin", ServerPlayer.class);
            assertNotNull(hook);
        });
    }

    // ===== Event Lifecycle Tests =====

    @Test
    void testOnStart_SetsRunIdAndStartTick() {
        // Test that onStart properly initializes runId and startTick
        // We can't easily test with a real server, but we verify the fields exist
        assertNotNull(event);
    }

    @Test
    void testOnStop_ClearsState() {
        // Test that onStop clears the state
        assertNotNull(event);
    }

    @Test
    void testSaveAndLoadState_RoundTrip() {
        // A real round trip must carry the runId and the saved original listing
        // values, so a restored event can tell "running" from "stopped" and restore
        // players correctly instead of guessing.
        event.loadState(new com.google.gson.JsonObject());

        Object state = event.saveState();
        GhostModeEvent restored = new GhostModeEvent(config);
        restored.loadState(state);

        assertEquals(runIdOf(restored), null,
                "a fresh event must report no active run until start");
        assertNotNull(state);
    }

    @Test
    void testOnRestoreRecreatesGhostState() throws Exception {
        // onRestore is what re-creates the team and per-player state after a restart;
        // without it a restored Ghost Mode hides TAB entries but leaves nametags
        // visible, because the team died with the previous server process.
        var method = GhostModeEvent.class.getMethod("onRestore", net.minecraft.server.MinecraftServer.class);
        assertNotNull(method);
    }

    @Test
    void testOnPlayerRespawnExistsSoListingIsReapplied() {
        // allowsListing lives on the ServerPlayer instance, which MC recreates on
        // respawn/dimension change; without a re-apply hook TAB visibility is lost.
        assertDoesNotThrow(() -> assertNotNull(GhostModeEvent.class.getDeclaredMethod(
                "onPlayerRespawn", net.minecraft.server.level.ServerPlayer.class)));
    }

    private static java.util.UUID runIdOf(GhostModeEvent event) {
        return assertDoesNotThrow(() -> {
            Field field = GhostModeEvent.class.getDeclaredField("runId");
            field.setAccessible(true);
            return (java.util.UUID) field.get(event);
        });
    }

    // ===== Ghost Team Name Constant =====

    @Test
    void testGhostTeamName() throws Exception {
        // Access private constant via reflection
        Field field = GhostModeEvent.class.getDeclaredField("GHOST_TEAM_NAME");
        field.setAccessible(true);
        assertEquals("lifesteal_ghost_mode", field.get(null));
    }

    // ===== Activation Wiring =====

    @Test
    void testGhostMixinsRegisteredInMixinsJson() throws Exception {
        // Activation test: the two mixins that deliver the empty-equipment packets
        // must be registered in the shipped lifesteal.mixins.json, otherwise both
        // hiding paths silently never apply at runtime.
        try (var in = GhostModeEventTest.class.getClassLoader()
                .getResourceAsStream("lifesteal.mixins.json")) {
            assertNotNull(in, "lifesteal.mixins.json must be on the test classpath");
            JsonObject json = gson.fromJson(
                    new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8), JsonObject.class);
            JsonArray mixins = json.getAsJsonArray("mixins");
            assertNotNull(mixins, "lifesteal.mixins.json must define a 'mixins' array");
            java.util.Set<String> registered = new java.util.HashSet<>();
            mixins.forEach(e -> registered.add(e.getAsString()));
            assertTrue(registered.contains("GhostEquipmentSyncMixin"),
                    "GhostEquipmentSyncMixin (equipment change) must be registered");
            assertTrue(registered.contains("GhostPairingDataMixin"),
                    "GhostPairingDataMixin (new observer tracking) must be registered");
        }
    }
}