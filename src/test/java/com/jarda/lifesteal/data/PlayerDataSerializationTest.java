package com.jarda.lifesteal.data;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class PlayerDataSerializationTest {
    private final Gson gson = new Gson();

    @TempDir
    Path tempDir;

    @Test
    void pendingHeartRewardsSurviveSerialization() {
        PlayerDataManager.PlayerData original = new PlayerDataManager.PlayerData();
        original.hearts = 10;
        original.pendingHeartValues.addAll(List.of(1, 3));

        PlayerDataManager.PlayerData restored = gson.fromJson(
                gson.toJson(original), PlayerDataManager.PlayerData.class);

        assertEquals(List.of(1, 3), restored.pendingHeartValues);
    }

    @Test
    void preservesUnreadablePlayerDataBeforeRecovery() throws IOException {
        Path dataFile = tempDir.resolve("lifesteal_playerdata.json");
        String unreadableData = "{invalid json";
        Files.writeString(dataFile, unreadableData);

        Path backup = PlayerDataManager.preserveCorruptData(dataFile);

        assertNotEquals(dataFile, backup);
        assertEquals(unreadableData, Files.readString(dataFile));
        assertEquals(unreadableData, Files.readString(backup));
    }
}
