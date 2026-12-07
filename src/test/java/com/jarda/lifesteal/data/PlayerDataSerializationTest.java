package com.jarda.lifesteal.data;

import com.google.gson.Gson;
import com.jarda.lifesteal.config.LifeStealConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.Map;
import java.lang.reflect.Type;
import com.google.gson.reflect.TypeToken;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
    void legacyPendingHeartValuesAreMigratedAndPersistedBeforeDelivery() throws IOException {
        UUID playerId = UUID.randomUUID();
        Path dataFile = writeData(legacyRecordJson(playerId, List.of(1, 3)));

        PlayerDataManager manager = new PlayerDataManager(config(), dataFile);
        manager.load();

        List<PlayerDataManager.PendingHeartItem> pending = manager.getPendingHeartItems(playerId);
        assertEquals(2, pending.size());
        assertTrue(pending.stream().allMatch(item -> item.id != null));

        Map<String, PlayerDataManager.PlayerData> persisted = readPersistedRecords(dataFile);
        PlayerDataManager.PlayerData persistedPlayer = persisted.get(playerId.toString());
        assertTrue(persistedPlayer.pendingHeartValues.isEmpty());
        assertEquals(List.of(pending.get(0).id, pending.get(1).id),
                persistedPlayer.pendingHeartItems.stream().map(item -> item.id).toList());
    }

    @Test
    void zeroPendingHeartValueTriggersRecoveryWithoutDataLoss() throws IOException {
        assertInvalidPendingDataTriggersRecovery(
                "{\"pendingHeartItems\":[{\"id\":\"" + UUID.randomUUID() + "\",\"value\":0}]}"
        );
    }

    @Test
    void negativePendingHeartValueTriggersRecoveryWithoutDataLoss() throws IOException {
        assertInvalidPendingDataTriggersRecovery(
                "{\"pendingHeartItems\":[{\"id\":\"" + UUID.randomUUID() + "\",\"value\":-1}]}"
        );
    }

    @Test
    void missingPendingHeartUuidTriggersRecoveryWithoutGeneratingAnId() throws IOException {
        assertInvalidPendingDataTriggersRecovery(
                "{\"pendingHeartItems\":[{\"value\":1}]}"
        );
    }

    @Test
    void nullPendingHeartEntryTriggersRecovery() throws IOException {
        assertInvalidPendingDataTriggersRecovery(
                "{\"pendingHeartItems\":[null]}"
        );
    }

    @Test
    void missingPendingHeartValueTriggersRecovery() throws IOException {
        assertInvalidPendingDataTriggersRecovery(
                "{\"pendingHeartItems\":[{\"id\":\"" + UUID.randomUUID() + "\"}]}"
        );
    }

    @Test
    void unexpectedPendingHeartJsonTypeTriggersRecovery() throws IOException {
        assertInvalidPendingDataTriggersRecovery(
                "{\"pendingHeartItems\":\"not-an-array\"}"
        );
    }

    @Test
    void mixedValidAndInvalidPendingRewardsTriggerRecoveryWithoutCommittingEither() throws IOException {
        UUID playerId = dataFilePlayerId();
        UUID validId = UUID.randomUUID();
        String pending = "{\"pendingHeartItems\":["
                + "{\"id\":\"" + validId + "\",\"value\":1},"
                + "{\"id\":\"" + UUID.randomUUID() + "\",\"value\":0}]}";

        Path dataFile = writeData(recordJsonWithPending(playerId, pending));
        String original = Files.readString(dataFile);
        PlayerDataManager manager = new PlayerDataManager(config(), dataFile);
        manager.load();

        assertTrue(manager.isRecoveryRequired());
        assertEquals(null, manager.get(playerId));
        assertEquals(original, Files.readString(dataFile));
        assertBackupContains(dataFile, original);
    }

    @Test
    void invalidLegacyPendingValueTriggersRecoveryWithoutMigrationLoss() throws IOException {
        UUID playerId = UUID.randomUUID();
        String original = "{\"" + playerId + "\":{\"hearts\":10,\"kills\":0,\"deaths\":0,"
                + "\"pendingHeartValues\":[0]}}";
        Path dataFile = writeData(original);
        PlayerDataManager manager = new PlayerDataManager(config(), dataFile);
        manager.load();

        assertTrue(manager.isRecoveryRequired());
        assertEquals(null, manager.get(playerId));
        assertEquals(original, Files.readString(dataFile));
        assertBackupContains(dataFile, original);
    }

    @Test
    void validModernPendingRewardsRemainUnchanged() throws IOException {
        UUID playerId = dataFilePlayerId();
        UUID rewardId = UUID.randomUUID();
        String pending = "{\"pendingHeartItems\":[{\"id\":\"" + rewardId + "\",\"value\":2}]}";
        Path dataFile = writeData(recordJsonWithPending(playerId, pending));

        PlayerDataManager manager = new PlayerDataManager(config(), dataFile);
        manager.load();

        assertFalse(manager.isRecoveryRequired());
        assertEquals(rewardId, manager.getPendingHeartItems(playerId).getFirst().id);
        assertEquals(2, manager.getPendingHeartItems(playerId).getFirst().value);
    }

    @Test
    void migratedRewardIdsRemainStableAfterRestart() throws IOException {
        UUID playerId = UUID.randomUUID();
        Path dataFile = writeData(legacyRecordJson(playerId, List.of(2, 4)));

        PlayerDataManager first = new PlayerDataManager(config(), dataFile);
        first.load();
        List<UUID> firstIds = first.getPendingHeartItems(playerId).stream()
                .map(item -> item.id).toList();

        PlayerDataManager afterRestart = new PlayerDataManager(config(), dataFile);
        afterRestart.load();
        List<UUID> secondIds = afterRestart.getPendingHeartItems(playerId).stream()
                .map(item -> item.id).toList();

        assertEquals(firstIds, secondIds);
        assertEquals(2, secondIds.size());
    }

    @Test
    void interruptedDeliveryCanRetryUsingThePersistedRewardId() throws IOException {
        UUID playerId = UUID.randomUUID();
        Path dataFile = writeData(legacyRecordJson(playerId, List.of(1)));

        PlayerDataManager beforeDelivery = new PlayerDataManager(config(), dataFile);
        beforeDelivery.load();
        UUID rewardId = beforeDelivery.getPendingHeartItems(playerId).getFirst().id;

        // The process stops after the item was made available but before
        // acknowledgement. The pending record must remain durable for retry.
        PlayerDataManager afterInterruptedDelivery = new PlayerDataManager(config(), dataFile);
        afterInterruptedDelivery.load();
        assertEquals(rewardId, afterInterruptedDelivery.getPendingHeartItems(playerId).getFirst().id);
        assertTrue(afterInterruptedDelivery.acknowledgeHeartItem(playerId, rewardId));

        PlayerDataManager afterAcknowledgement = new PlayerDataManager(config(), dataFile);
        afterAcknowledgement.load();
        assertTrue(afterAcknowledgement.getPendingHeartItems(playerId).isEmpty());
    }

    @Test
    void failedLegacyMigrationPreservesLegacyValuesAndBlocksDelivery() throws IOException {
        UUID playerId = UUID.randomUUID();
        String original = legacyRecordJson(playerId, List.of(1, 3));
        Path dataFile = writeData(original);
        Path temporaryPath = dataFile.resolveSibling(dataFile.getFileName() + ".tmp");
        Files.createDirectory(temporaryPath);

        try {
            PlayerDataManager manager = new PlayerDataManager(config(), dataFile);
            manager.load();

            assertTrue(manager.isRecoveryRequired());
            assertTrue(manager.getPendingHeartItems(playerId).isEmpty());
            assertEquals(original, Files.readString(dataFile));
        } finally {
            Files.deleteIfExists(temporaryPath);
        }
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

    @Test
    void corruptPlayerDataCannotBeOverwrittenByJoinOrSave() throws IOException {
        Path dataFile = tempDir.resolve("lifesteal_playerdata.json");
        String corrupt = "{invalid json";
        Files.writeString(dataFile, corrupt);

        PlayerDataManager manager = new PlayerDataManager(config(), dataFile);
        manager.load();

        assertTrue(manager.isRecoveryRequired());
        assertThrows(IllegalStateException.class, () -> manager.getOrCreate(UUID.randomUUID(), "player"));
        assertThrows(IllegalStateException.class, manager::save);
        assertEquals(corrupt, Files.readString(dataFile));
        try (var backups = Files.list(tempDir)) {
            Path backup = backups.filter(path -> path.getFileName().toString().contains(".corrupt-")).findFirst().orElseThrow();
            assertEquals(corrupt, Files.readString(backup));
        }
    }

    @Test
    void failedPersistenceDoesNotCommitNewPlayerRecord() throws IOException {
        Path parentFile = tempDir.resolve("not-a-directory");
        Files.writeString(parentFile, "occupied");
        Path dataFile = parentFile.resolve("lifesteal_playerdata.json");
        PlayerDataManager manager = new PlayerDataManager(config(), dataFile);
        manager.load();

        UUID playerId = UUID.randomUUID();
        assertThrows(IllegalStateException.class, () -> manager.getOrCreate(playerId, "player"));
        assertEquals(null, manager.get(playerId));
    }

    @Test
    void pendingRewardSurvivesRestartUntilItsItemIsConsumed() {
        Path dataFile = tempDir.resolve("lifesteal_playerdata.json");
        UUID playerId = UUID.randomUUID();
        PlayerDataManager first = new PlayerDataManager(config(), dataFile);
        first.load();
        first.getOrCreate(playerId, "player");
        UUID rewardId = first.queueHeartItem(playerId, 2);

        PlayerDataManager afterRestart = new PlayerDataManager(config(), dataFile);
        afterRestart.load();
        List<PlayerDataManager.PendingHeartItem> pending = afterRestart.getPendingHeartItems(playerId);
        assertEquals(1, pending.size());
        assertEquals(rewardId, pending.getFirst().id);
        assertEquals(2, pending.getFirst().value);

        assertTrue(afterRestart.consumeHeartItem(playerId, rewardId, 12));
        assertTrue(afterRestart.getPendingHeartItems(playerId).isEmpty());
        assertTrue(afterRestart.isHeartItemConsumed(playerId, rewardId));

        PlayerDataManager afterConsumption = new PlayerDataManager(config(), dataFile);
        afterConsumption.load();
        assertEquals(12, afterConsumption.get(playerId).hearts);
        assertTrue(afterConsumption.getPendingHeartItems(playerId).isEmpty());
        assertTrue(afterConsumption.isHeartItemConsumed(playerId, rewardId));
        assertFalse(afterConsumption.consumeHeartItem(playerId, rewardId, 14));
        assertEquals(12, afterConsumption.get(playerId).hearts);
    }

    @Test
    void acknowledgedRewardDeliveryDoesNotRepeatAfterRestart() {
        Path dataFile = tempDir.resolve("lifesteal_playerdata.json");
        UUID playerId = UUID.randomUUID();
        PlayerDataManager manager = new PlayerDataManager(config(), dataFile);
        manager.load();
        manager.getOrCreate(playerId, "player");
        UUID rewardId = manager.queueHeartItem(playerId, 1);

        assertTrue(manager.acknowledgeHeartItem(playerId, rewardId));
        assertTrue(manager.getPendingHeartItems(playerId).isEmpty());

        PlayerDataManager afterRestart = new PlayerDataManager(config(), dataFile);
        afterRestart.load();
        assertTrue(afterRestart.getPendingHeartItems(playerId).isEmpty());
        assertFalse(afterRestart.acknowledgeHeartItem(playerId, rewardId));
    }

    @Test
    void failedRewardAcknowledgmentKeepsStablePendingIdForRetry() throws IOException {
        Path dataFile = tempDir.resolve("lifesteal_playerdata.json");
        UUID playerId = UUID.randomUUID();
        PlayerDataManager manager = new PlayerDataManager(config(), dataFile);
        manager.load();
        manager.getOrCreate(playerId, "player");
        UUID rewardId = manager.queueHeartItem(playerId, 1);

        Path tempFile = dataFile.resolveSibling(dataFile.getFileName() + ".tmp");
        Files.createDirectory(tempFile);
        assertThrows(IllegalStateException.class, () -> manager.acknowledgeHeartItem(playerId, rewardId));
        assertEquals(rewardId, manager.getPendingHeartItems(playerId).getFirst().id);

        Files.delete(tempFile);
        PlayerDataManager afterRestart = new PlayerDataManager(config(), dataFile);
        afterRestart.load();
        assertEquals(rewardId, afterRestart.getPendingHeartItems(playerId).getFirst().id);
        assertTrue(afterRestart.acknowledgeHeartItem(playerId, rewardId));
    }

    @Test
    void failedHeartUsePersistenceLeavesHeartsAndRewardUnchanged() throws IOException {
        Path dataFile = tempDir.resolve("lifesteal_playerdata.json");
        UUID playerId = UUID.randomUUID();
        PlayerDataManager manager = new PlayerDataManager(config(), dataFile);
        manager.load();
        manager.getOrCreate(playerId, "player");
        UUID rewardId = manager.queueHeartItem(playerId, 1);

        Files.delete(dataFile);
        Files.createDirectory(dataFile);

        assertThrows(IllegalStateException.class, () -> manager.consumeHeartItem(playerId, rewardId, 11));
        assertEquals(10, manager.get(playerId).hearts);
        assertEquals(1, manager.getPendingHeartItems(playerId).size());
        assertFalse(manager.isHeartItemConsumed(playerId, rewardId));
    }

    @Test
    void legacyHeartUseStoresSlotRecoveryInformation() {
        Path dataFile = tempDir.resolve("lifesteal_playerdata.json");
        UUID playerId = UUID.randomUUID();
        UUID itemId = UUID.randomUUID();
        PlayerDataManager manager = new PlayerDataManager(config(), dataFile);
        manager.load();
        manager.getOrCreate(playerId, "player");

        assertTrue(manager.consumeHeartItem(playerId, itemId, 11, 40, 1, true));

        PlayerDataManager afterRestart = new PlayerDataManager(config(), dataFile);
        afterRestart.load();
        var recovery = afterRestart.getHeartUseRecoveries(playerId).getFirst();
        assertEquals(itemId, recovery.id);
        assertEquals(40, recovery.slot);
        assertEquals(1, recovery.value);
    }

    @Test
    void playerKillAndPendingRewardAreCommittedTogether() {
        Path dataFile = tempDir.resolve("lifesteal_playerdata.json");
        UUID victimId = UUID.randomUUID();
        UUID killerId = UUID.randomUUID();
        PlayerDataManager manager = new PlayerDataManager(config(), dataFile);
        manager.load();
        manager.getOrCreate(victimId, "victim");
        manager.getOrCreate(killerId, "killer");

        manager.recordPlayerKill(victimId, 9, killerId, 1);

        assertEquals(9, manager.get(victimId).hearts);
        assertEquals(1, manager.get(victimId).deaths);
        assertEquals(1, manager.get(killerId).kills);
        assertEquals(1, manager.getPendingHeartItems(killerId).size());
    }

    @Test
    void heartsBelowMinimumTriggerRecoveryWithoutReplacingOriginalData() throws IOException {
        UUID playerId = UUID.randomUUID();
        String original = recordJson(playerId, 0);
        Path dataFile = writeData(original);

        PlayerDataManager manager = new PlayerDataManager(config(), dataFile);
        manager.load();

        assertTrue(manager.isRecoveryRequired());
        assertEquals(null, manager.get(playerId));
        assertEquals(original, Files.readString(dataFile));
        assertBackupContains(dataFile, original);
    }

    @Test
    void heartsAboveMaximumTriggerRecoveryWithoutClampingProgress() throws IOException {
        UUID playerId = UUID.randomUUID();
        String original = recordJson(playerId, 21);
        Path dataFile = writeData(original);

        PlayerDataManager manager = new PlayerDataManager(config(), dataFile);
        manager.load();

        assertTrue(manager.isRecoveryRequired());
        assertEquals(null, manager.get(playerId));
        assertEquals(original, Files.readString(dataFile));
        assertBackupContains(dataFile, original);
    }

    @Test
    void missingHeartsTriggerRecovery() throws IOException {
        UUID playerId = UUID.randomUUID();
        String original = "{\"" + playerId + "\":{\"kills\":2,\"deaths\":1}}";
        Path dataFile = writeData(original);

        PlayerDataManager manager = new PlayerDataManager(config(), dataFile);
        manager.load();

        assertTrue(manager.isRecoveryRequired());
        assertEquals(original, Files.readString(dataFile));
        assertBackupContains(dataFile, original);
    }

    @Test
    void malformedHeartRecordTriggersRecovery() throws IOException {
        UUID playerId = UUID.randomUUID();
        String original = "{\"" + playerId + "\":{\"hearts\":\"not-a-number\"}}";
        Path dataFile = writeData(original);

        PlayerDataManager manager = new PlayerDataManager(config(), dataFile);
        manager.load();

        assertTrue(manager.isRecoveryRequired());
        assertEquals(original, Files.readString(dataFile));
        assertBackupContains(dataFile, original);
    }

    @Test
    void validHeartProgressSurvivesRestartUnchanged() throws IOException {
        UUID playerId = UUID.randomUUID();
        String original = recordJson(playerId, 7);
        Path dataFile = writeData(original);

        PlayerDataManager first = new PlayerDataManager(config(), dataFile);
        first.load();
        assertFalse(first.isRecoveryRequired());
        assertEquals(7, first.get(playerId).hearts);

        PlayerDataManager afterRestart = new PlayerDataManager(config(), dataFile);
        afterRestart.load();
        assertFalse(afterRestart.isRecoveryRequired());
        assertEquals(7, afterRestart.get(playerId).hearts);
    }

    @Test
    void recoveryStateRemainsRequiredAfterRestart() throws IOException {
        UUID playerId = UUID.randomUUID();
        String original = recordJson(playerId, 0);
        Path dataFile = writeData(original);

        PlayerDataManager first = new PlayerDataManager(config(), dataFile);
        first.load();
        PlayerDataManager afterRestart = new PlayerDataManager(config(), dataFile);
        afterRestart.load();

        assertTrue(first.isRecoveryRequired());
        assertTrue(afterRestart.isRecoveryRequired());
        assertEquals(original, Files.readString(dataFile));
    }

    private Path writeData(String json) throws IOException {
        Path dataFile = tempDir.resolve("lifesteal_playerdata.json");
        Files.writeString(dataFile, json);
        return dataFile;
    }

    private String recordJson(UUID playerId, int hearts) {
        return "{\"" + playerId + "\":{\"hearts\":" + hearts
                + ",\"kills\":2,\"deaths\":1,\"lastKnownName\":\"player\"}}";
    }

    private String legacyRecordJson(UUID playerId, List<Integer> values) {
        return "{\"" + playerId + "\":{\"hearts\":10,\"kills\":0,\"deaths\":0,"
                + "\"pendingHeartValues\":" + gson.toJson(values) + "}}";
    }

    private String recordJsonWithPending(UUID playerId, String pendingJson) {
        String pendingFields = pendingJson.substring(1, pendingJson.length() - 1);
        return "{\"" + playerId + "\":{\"hearts\":10,\"kills\":0,\"deaths\":0," + pendingFields + "}}";
    }

    private UUID dataFilePlayerId() {
        return UUID.randomUUID();
    }

    private void assertInvalidPendingDataTriggersRecovery(String pendingJson) throws IOException {
        UUID playerId = dataFilePlayerId();
        Path dataFile = writeData(recordJsonWithPending(playerId, pendingJson));
        String original = Files.readString(dataFile);
        PlayerDataManager manager = new PlayerDataManager(config(), dataFile);
        manager.load();

        assertTrue(manager.isRecoveryRequired());
        assertEquals(null, manager.get(playerId));
        assertEquals(original, Files.readString(dataFile));
        assertBackupContains(dataFile, original);
    }

    private Map<String, PlayerDataManager.PlayerData> readPersistedRecords(Path dataFile) throws IOException {
        Type type = new TypeToken<Map<String, PlayerDataManager.PlayerData>>() {}.getType();
        return gson.fromJson(Files.readString(dataFile), type);
    }

    private void assertBackupContains(Path dataFile, String expected) throws IOException {
        try (var backups = Files.list(tempDir)) {
            Path backup = backups.filter(path -> path.getFileName().toString().contains(".corrupt-"))
                    .findFirst().orElseThrow();
            assertEquals(expected, Files.readString(backup));
        }
    }

    private LifeStealConfig config() {
        return gson.fromJson("{}", LifeStealConfig.class);
    }
}
