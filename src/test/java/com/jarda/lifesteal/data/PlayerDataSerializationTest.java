package com.jarda.lifesteal.data;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PlayerDataSerializationTest {
    private final Gson gson = new Gson();

    @Test
    void pendingHeartRewardsSurviveSerialization() {
        PlayerDataManager.PlayerData original = new PlayerDataManager.PlayerData();
        original.hearts = 10;
        original.pendingHeartValues.addAll(List.of(1, 3));

        PlayerDataManager.PlayerData restored = gson.fromJson(
                gson.toJson(original), PlayerDataManager.PlayerData.class);

        assertEquals(List.of(1, 3), restored.pendingHeartValues);
    }
}
