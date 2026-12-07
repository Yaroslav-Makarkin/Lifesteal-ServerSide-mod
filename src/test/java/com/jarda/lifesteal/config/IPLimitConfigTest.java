package com.jarda.lifesteal.config;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class IPLimitConfigTest {
    private final Gson gson = new Gson();

    @TempDir
    Path tempDir;

    @Test
    void testDefaultConfig() throws IOException {
        Path configFile = tempDir.resolve("lifesteal_iplimits.json");
        String json = "{}";
        Files.writeString(configFile, json);

        IPLimitConfig config = gson.fromJson(json, IPLimitConfig.class);
        config.setConfigPathForTesting(configFile);
        config.validateAndFixForTesting();

        assertEquals(1, config.getDefaultLimit());
        assertTrue(config.getAllLimits().isEmpty());
    }

    @Test
    void testCustomDefaultLimit() throws IOException {
        String json = "{\"defaultLimit\": 5}";

        IPLimitConfig config = gson.fromJson(json, IPLimitConfig.class);
        config.validateAndFixForTesting();

        assertEquals(5, config.getDefaultLimit());
    }

    @Test
    void testSpecificIPLimits() throws IOException {
        String json = "{\"defaultLimit\": 1, \"ipLimits\": {\"192.168.1.100\": 3, \"2001:db8::1\": 2}}";

        IPLimitConfig config = gson.fromJson(json, IPLimitConfig.class);
        config.validateAndFixForTesting();

        assertEquals(1, config.getDefaultLimit());
        assertEquals(3, config.getLimitForIP("192.168.1.100"));
        assertEquals(2, config.getLimitForIP("2001:db8::1"));
        assertEquals(1, config.getLimitForIP("10.0.0.1")); // default
    }

    @Test
    void testSetAndRemoveLimit() throws IOException {
        Path configFile = tempDir.resolve("lifesteal_iplimits.json");
        String json = "{}";
        Files.writeString(configFile, json);

        IPLimitConfig config = gson.fromJson(json, IPLimitConfig.class);
        config.setConfigPathForTesting(configFile);
        config.validateAndFixForTesting();

        // Set a limit
        config.setLimitForIP("192.168.1.50", 10);
        assertEquals(10, config.getLimitForIP("192.168.1.50"));
        assertTrue(config.getSpecificLimitForIP("192.168.1.50").isPresent());

        // Remove it
        config.removeLimitForIP("192.168.1.50");
        assertEquals(1, config.getLimitForIP("192.168.1.50")); // back to default
        assertFalse(config.getSpecificLimitForIP("192.168.1.50").isPresent());
    }

    @Test
    void testIPNormalization() {
        // Test IPv4 normalization
        String normalized = IPLimitConfig.normalizeIP("192.168.1.1");
        assertEquals("192.168.1.1", normalized);

        // Test IPv6 normalization (compressed form) - actual format may vary
        normalized = IPLimitConfig.normalizeIP("2001:0db8:0000:0000:0000:0000:0000:0001");
        assertTrue(normalized.contains("2001:db8::1") || normalized.contains("2001:db8:0:0:0:0:0:1"));

        // Test localhost
        normalized = IPLimitConfig.normalizeIP("127.0.0.1");
        assertEquals("127.0.0.1", normalized);
    }

    @Test
    void testInvalidIPValidation() throws IOException {
        String json = "{\"defaultLimit\": 1, \"ipLimits\": {\"invalid-ip\": 5}}";

        IPLimitConfig config = gson.fromJson(json, IPLimitConfig.class);
        config.setConfigPathForTesting(tempDir.resolve("test.json"));
        config.validateAndFixForTesting();

        // Invalid IP should be filtered out
        assertEquals(1, config.getLimitForIP("invalid-ip")); // falls back to default
        assertTrue(config.getAllLimits().isEmpty());
    }

    @Test
    void testLimitClamping() throws IOException {
        IPLimitConfig config = gson.fromJson("{}", IPLimitConfig.class);
        config.setConfigPathForTesting(tempDir.resolve("test.json"));

        // Test upper bound
        config.setLimitForIP("192.168.1.1", 150);
        assertEquals(100, config.getLimitForIP("192.168.1.1")); // clamped to max

        // Test lower bound
        config.setLimitForIP("192.168.1.2", 0);
        assertEquals(1, config.getLimitForIP("192.168.1.2")); // clamped to min
    }

    @Test
    void testDefaultLimitClamping() throws IOException {
        String json = "{\"defaultLimit\": 200}";

        IPLimitConfig config = gson.fromJson(json, IPLimitConfig.class);
        config.setConfigPathForTesting(tempDir.resolve("test.json"));
        config.validateAndFixForTesting();

        assertEquals(100, config.getDefaultLimit()); // clamped to max
    }

    @Test
    void testPersistence() throws IOException {
        Path configFile = tempDir.resolve("lifesteal_iplimits.json");
        String json = "{}";
        Files.writeString(configFile, json);

        IPLimitConfig config = gson.fromJson(json, IPLimitConfig.class);
        config.setConfigPathForTesting(configFile);
        config.validateAndFixForTesting();

        config.setLimitForIP("192.168.1.100", 5);
        config.defaultLimit = 2;
        config.save();

        // Reload and verify
        String savedJson = Files.readString(configFile);
        IPLimitConfig reloaded = gson.fromJson(savedJson, IPLimitConfig.class);
        reloaded.setConfigPathForTesting(configFile);
        reloaded.validateAndFixForTesting();

        assertEquals(2, reloaded.getDefaultLimit());
        assertEquals(5, reloaded.getLimitForIP("192.168.1.100"));
    }
}