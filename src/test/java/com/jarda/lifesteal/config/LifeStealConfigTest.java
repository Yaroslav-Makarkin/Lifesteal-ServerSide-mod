package com.jarda.lifesteal.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class LifeStealConfigTest {
    @TempDir
    Path tempDir;

    @Test
    void preservesUnreadableConfigBeforeRecovery() throws IOException {
        Path configFile = tempDir.resolve("lifesteal.json");
        String unreadableData = "{invalid json";
        Files.writeString(configFile, unreadableData);

        Path backup = LifeStealConfig.preserveCorruptConfig(configFile);

        assertNotEquals(configFile, backup);
        assertEquals(unreadableData, Files.readString(configFile));
        assertEquals(unreadableData, Files.readString(backup));
    }
}
