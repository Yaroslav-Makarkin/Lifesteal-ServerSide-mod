package com.jarda.lifesteal.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.jarda.lifesteal.combat.HeartMath;
import com.jarda.lifesteal.config.LifeStealConfig;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public class PlayerDataManager {
    private static final Logger LOGGER = LoggerFactory.getLogger("lifesteal-playerdata");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type MAP_TYPE = new TypeToken<Map<String, PlayerData>>() {}.getType();

    private final Map<UUID, PlayerData> playerData = new ConcurrentHashMap<>();
    private volatile LifeStealConfig config;
    private Path dataPath;
    private boolean recoveryRequired;

    public PlayerDataManager(LifeStealConfig config) {
        this.config = config;
    }

    PlayerDataManager(LifeStealConfig config, Path dataPath) {
        this.config = config;
        this.dataPath = dataPath;
    }

    /**
     * Applies a reloaded configuration without restarting the server.
     * Must be called before any mutation so clamp bounds and the starting
     * health for new records use the new values.
     */
    public void setConfig(LifeStealConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("Konfigurace nesmí být null");
        }
        this.config = config;
    }

    public synchronized void load(MinecraftServer server) {
        try {
            dataPath = server.getWorldPath(LevelResource.ROOT).resolve("lifesteal").resolve("lifesteal_playerdata.json");
        } catch (Exception e) {
            throw new IllegalStateException("Nelze určit cestu k hráčským datům", e);
        }
        load();
    }

    synchronized void load() {
        if (!Files.exists(dataPath)) {
            return;
        }

        try {
            String json = Files.readString(dataPath);
            Map<String, PlayerData> loaded = GSON.fromJson(json, MAP_TYPE);
            if (loaded == null) {
                throw new JsonParseException("Hráčská data nejsou JSON objekt");
            }
            JsonElement rawRoot = JsonParser.parseString(json);
            if (!rawRoot.isJsonObject()) {
                throw new JsonParseException("Hráčská data nejsou JSON objekt");
            }
            JsonObject rawRecords = rawRoot.getAsJsonObject();

            Map<UUID, PlayerData> parsed = new HashMap<>();
            boolean legacyRewardsMigrated = false;
            for (Map.Entry<String, PlayerData> entry : loaded.entrySet()) {
                UUID uuid;
                try {
                    uuid = UUID.fromString(entry.getKey());
                } catch (IllegalArgumentException e) {
                    throw new JsonParseException("Neplatné UUID v hráčských datech", e);
                }
                JsonElement rawRecord = rawRecords.get(entry.getKey());
                JsonObject rawData = rawRecord != null && rawRecord.isJsonObject()
                        ? rawRecord.getAsJsonObject() : null;
                validateHeartValue(uuid, entry.getValue(), rawData);
                PlayerData data = entry.getValue();
                if (data == null) {
                    throw new JsonParseException("Prázdný záznam hráče " + uuid);
                }
                data.kills = Math.max(0, data.kills);
                data.deaths = Math.max(0, data.deaths);
                if (data.pendingHeartValues == null) {
                    data.pendingHeartValues = new ArrayList<>();
                }
                if (data.pendingHeartItems == null) {
                    data.pendingHeartItems = new ArrayList<>();
                }
                if (data.consumedHeartItemIds == null) {
                    data.consumedHeartItemIds = new ArrayList<>();
                }
                if (data.heartUseRecoveries == null) {
                    data.heartUseRecoveries = new ArrayList<>();
                }
                validateLegacyPendingHeartValues(uuid, rawData);
                validateModernPendingHeartItems(uuid, rawData, data);
                if (!data.pendingHeartValues.isEmpty()) {
                    legacyRewardsMigrated = true;
                }
                for (Integer value : data.pendingHeartValues) {
                    data.pendingHeartItems.add(new PendingHeartItem(UUID.randomUUID(), value));
                }
                data.pendingHeartValues.clear();
                data.consumedHeartItemIds.removeIf(id -> id == null);
                data.heartUseRecoveries.removeIf(recovery -> recovery == null || recovery.slot < 0 || recovery.value <= 0);
                parsed.put(uuid, data);
            }

            // Legacy reward IDs must reach durable storage before any join can
            // deliver the corresponding items. The candidate map still owns
            // the migrated values, so a failed write leaves the original file
            // and legacy rewards untouched.
            if (legacyRewardsMigrated) {
                try {
                    persist(parsed);
                } catch (IllegalStateException e) {
                    recoveryRequired = true;
                    LOGGER.error("Migrace čekajících odměn srdcí nebyla trvale uložena; doručení je zablokováno", e);
                    return;
                }
            }
            playerData.putAll(parsed);
            LOGGER.info("Načtena data pro {} hráčů", playerData.size());
        } catch (IOException | JsonParseException e) {
            preserveCorruptData();
            recoveryRequired = true;
            LOGGER.error("Hráčská data jsou poškozená; server zablokuje jejich změny do ručního obnovení. Aktivní soubor zůstává zachován.", e);
        }
    }

    /**
     * Reads the persisted Magma Shield cooldown end (epoch milliseconds, 0 = none).
     * Used to restore the FireNegrit ability cooldown after a server restart.
     */
    public synchronized long getMagmaShieldCooldownUntil(UUID uuid) {
        PlayerData data = playerData.get(uuid);
        return data == null ? 0L : data.magmaShieldCooldownUntil;
    }

    public synchronized void setMagmaShieldCooldownUntil(UUID uuid, long epochMillis) {
        long value = Math.max(0L, epochMillis);
        mutate(candidate -> {
            PlayerData data = candidate.get(uuid);
            if (data != null) {
                data.magmaShieldCooldownUntil = value;
            }
        });
    }

    private void validateHeartValue(UUID uuid, PlayerData data, JsonObject rawData) {
        if (data == null) {
            throw new JsonParseException("Prázdný záznam hráče " + uuid);
        }
        if (rawData == null || !rawData.has("hearts")) {
            throw new JsonParseException("Chybí hodnota hearts pro hráče " + uuid);
        }
        JsonElement rawHearts = rawData.get("hearts");
        if (!rawHearts.isJsonPrimitive() || !rawHearts.getAsJsonPrimitive().isNumber()) {
            throw new JsonParseException("Neplatná hodnota hearts pro hráče " + uuid + ": " + rawHearts);
        }
        final int originalHearts;
        try {
            BigInteger exact = new BigDecimal(rawHearts.getAsString()).toBigIntegerExact();
            originalHearts = exact.intValueExact();
        } catch (NumberFormatException | ArithmeticException e) {
            throw new JsonParseException("Neplatná celočíselná hodnota hearts pro hráče " + uuid + ": " + rawHearts, e);
        }
        if (originalHearts < config.getMinHearts() || originalHearts > config.getMaxHearts()) {
            throw new JsonParseException("Hodnota hearts mimo povolený rozsah pro hráče " + uuid
                    + ": " + originalHearts + " (povoleno " + config.getMinHearts()
                    + " až " + config.getMaxHearts() + ")");
        }
    }

    private void validateLegacyPendingHeartValues(UUID uuid, JsonObject rawData) {
        if (rawData == null || !rawData.has("pendingHeartValues")) return;
        JsonElement rawValues = rawData.get("pendingHeartValues");
        if (!rawValues.isJsonArray()) {
            throw new JsonParseException("Neplatné pendingHeartValues pro hráče " + uuid + ": očekáváno pole");
        }
        JsonArray values = rawValues.getAsJsonArray();
        for (int index = 0; index < values.size(); index++) {
            parsePositiveRewardValue(uuid, "pendingHeartValues", index, values.get(index));
        }
    }

    private void validateModernPendingHeartItems(UUID uuid, JsonObject rawData, PlayerData data) {
        if (rawData == null || !rawData.has("pendingHeartItems")) return;
        JsonElement rawItems = rawData.get("pendingHeartItems");
        if (!rawItems.isJsonArray()) {
            throw new JsonParseException("Neplatné pendingHeartItems pro hráče " + uuid + ": očekáváno pole");
        }
        JsonArray items = rawItems.getAsJsonArray();
        if (data.pendingHeartItems.size() != items.size()) {
            throw new JsonParseException("Neplatný počet pendingHeartItems pro hráče " + uuid);
        }
        for (int index = 0; index < items.size(); index++) {
            JsonElement rawItem = items.get(index);
            if (!rawItem.isJsonObject()) {
                throw new JsonParseException("Neplatná pendingHeartItems[" + index + "] pro hráče " + uuid
                        + ": očekáváno objekt");
            }
            JsonObject item = rawItem.getAsJsonObject();
            JsonElement rawId = item.get("id");
            if (rawId == null || !rawId.isJsonPrimitive() || !rawId.getAsJsonPrimitive().isString()) {
                throw new JsonParseException("Chybí nebo je neplatné pendingHeartItems[" + index + "].id pro hráče " + uuid);
            }
            try {
                UUID.fromString(rawId.getAsString());
            } catch (IllegalArgumentException e) {
                throw new JsonParseException("Neplatné pendingHeartItems[" + index + "].id pro hráče " + uuid
                        + ": " + rawId, e);
            }
            parsePositiveRewardValue(uuid, "pendingHeartItems", index, item.get("value"));
        }
    }

    private int parsePositiveRewardValue(UUID uuid, String field, int index, JsonElement rawValue) {
        if (rawValue == null || !rawValue.isJsonPrimitive() || !rawValue.getAsJsonPrimitive().isNumber()) {
            throw new JsonParseException("Chybí nebo je neplatné " + field + "[" + index + "].value pro hráče " + uuid);
        }
        final int value;
        try {
            BigInteger exact = new BigDecimal(rawValue.getAsString()).toBigIntegerExact();
            value = exact.intValueExact();
        } catch (NumberFormatException | ArithmeticException e) {
            throw new JsonParseException("Neplatná celočíselná hodnota " + field + "[" + index + "].value pro hráče " + uuid
                    + ": " + rawValue, e);
        }
        if (value <= 0) {
            throw new JsonParseException("Neplatná hodnota " + field + "[" + index + "].value pro hráče " + uuid
                    + ": " + value);
        }
        return value;
    }

    private void preserveCorruptData() {
        try {
            Path backup = preserveCorruptData(dataPath);
            LOGGER.error("Záloha poškozených hráčských dat: {}", backup);
        } catch (IOException e) {
            throw new IllegalStateException("Nelze bezpečně zálohovat poškozená hráčská data", e);
        }
    }

    static Path preserveCorruptData(Path dataPath) throws IOException {
        Path backupPath = dataPath.resolveSibling(dataPath.getFileName() + ".corrupt-" + System.nanoTime());
        Files.copy(dataPath, backupPath);
        return backupPath;
    }

    public synchronized boolean isRecoveryRequired() {
        return recoveryRequired;
    }

    public synchronized void save() {
        ensureWritable();
        persist(playerData);
    }

    public synchronized PlayerData getOrCreate(UUID uuid, String playerName) {
        ensureWritable();
        PlayerData existing = playerData.get(uuid);
        if (existing != null) {
            return existing.copy();
        }
        mutate(candidate -> {
            PlayerData data = new PlayerData();
            data.hearts = config.getStartingHearts();
            data.lastKnownName = playerName;
            candidate.put(uuid, data);
        });
        return playerData.get(uuid).copy();
    }

    public synchronized PlayerData get(UUID uuid) {
        PlayerData data = playerData.get(uuid);
        return data == null ? null : data.copy();
    }

    public synchronized void updateLastKnownName(UUID uuid, String name) {
        mutate(candidate -> {
            PlayerData data = candidate.get(uuid);
            if (data != null) data.lastKnownName = name;
        });
    }

    public synchronized UUID queueHeartItem(UUID uuid, int value) {
        if (value <= 0) return null;
        UUID rewardId = UUID.randomUUID();
        mutate(candidate -> {
            PlayerData data = candidate.get(uuid);
            if (data != null) data.pendingHeartItems.add(new PendingHeartItem(rewardId, value));
        });
        return rewardId;
    }

    public synchronized List<PendingHeartItem> getPendingHeartItems(UUID uuid) {
        PlayerData data = playerData.get(uuid);
        if (data == null) return List.of();
        return data.pendingHeartItems.stream().map(PendingHeartItem::copy).toList();
    }

    public synchronized boolean acknowledgeHeartItem(UUID uuid, UUID rewardId) {
        PlayerData existing = playerData.get(uuid);
        if (existing == null || existing.pendingHeartItems.stream().noneMatch(item -> rewardId.equals(item.id))) return false;
        mutate(candidate -> candidate.get(uuid).pendingHeartItems.removeIf(item -> rewardId.equals(item.id)));
        return true;
    }

    public synchronized boolean consumeHeartItem(UUID uuid, UUID itemId, int newHearts) {
        return consumeHeartItem(uuid, itemId, newHearts, -1, 0, false);
    }

    public synchronized boolean consumeHeartItem(UUID uuid, UUID itemId, int newHearts, int inventorySlot, int value, boolean recoverBySlot) {
        if (itemId == null) {
            setHearts(uuid, newHearts);
            return true;
        }
        PlayerData existing = playerData.get(uuid);
        if (existing == null || existing.consumedHeartItemIds.contains(itemId)) return false;
        mutate(candidate -> {
            PlayerData data = candidate.get(uuid);
            if (data != null) {
                data.hearts = HeartMath.clamp(newHearts, config.getMinHearts(), config.getMaxHearts());
                data.consumedHeartItemIds.add(itemId);
                data.pendingHeartItems.removeIf(item -> itemId.equals(item.id));
                if (recoverBySlot && inventorySlot >= 0 && value > 0) {
                    data.heartUseRecoveries.add(new HeartUseRecovery(itemId, inventorySlot, value));
                }
            }
        });
        return true;
    }

    public synchronized boolean isHeartItemConsumed(UUID uuid, UUID itemId) {
        PlayerData data = playerData.get(uuid);
        return data != null && itemId != null && data.consumedHeartItemIds.contains(itemId);
    }

    public synchronized List<UUID> getConsumedHeartItemIds(UUID uuid) {
        PlayerData data = playerData.get(uuid);
        return data == null ? List.of() : List.copyOf(data.consumedHeartItemIds);
    }

    public synchronized List<HeartUseRecovery> getHeartUseRecoveries(UUID uuid) {
        PlayerData data = playerData.get(uuid);
        return data == null ? List.of() : data.heartUseRecoveries.stream().map(HeartUseRecovery::copy).toList();
    }

    public synchronized void recordDeath(UUID uuid) {
        mutate(candidate -> {
            PlayerData data = candidate.get(uuid);
            if (data != null) data.deaths++;
        });
    }

    public synchronized void recordKill(UUID uuid) {
        mutate(candidate -> {
            PlayerData data = candidate.get(uuid);
            if (data != null) data.kills++;
        });
    }

    public synchronized void recordPlayerKill(UUID victimUuid, int victimHearts, UUID killerUuid, int rewardValue) {
        mutate(candidate -> {
            PlayerData victim = candidate.get(victimUuid);
            if (victim != null) {
                victim.deaths++;
                victim.hearts = HeartMath.clamp(victimHearts, config.getMinHearts(), config.getMaxHearts());
            }
            PlayerData killer = candidate.get(killerUuid);
            if (killer != null) {
                killer.kills++;
                if (rewardValue > 0) killer.pendingHeartItems.add(new PendingHeartItem(UUID.randomUUID(), rewardValue));
            }
        });
    }

    public synchronized void recordNonPlayerDeath(UUID victimUuid, Integer newHearts) {
        mutate(candidate -> {
            PlayerData victim = candidate.get(victimUuid);
            if (victim != null) {
                victim.deaths++;
                if (newHearts != null) {
                    victim.hearts = HeartMath.clamp(newHearts, config.getMinHearts(), config.getMaxHearts());
                }
            }
        });
    }

    public synchronized void setHearts(UUID uuid, int hearts) {
        mutate(candidate -> {
            PlayerData data = candidate.get(uuid);
            if (data != null) data.hearts = HeartMath.clamp(hearts, config.getMinHearts(), config.getMaxHearts());
        });
    }

    public synchronized void addHearts(UUID uuid, int amount) {
        mutate(candidate -> {
            PlayerData data = candidate.get(uuid);
            if (data != null) data.hearts = HeartMath.add(data.hearts, amount, config.getMinHearts(), config.getMaxHearts());
        });
    }

    public synchronized void removeHearts(UUID uuid, int amount) {
        mutate(candidate -> {
            PlayerData data = candidate.get(uuid);
            if (data != null) data.hearts = HeartMath.remove(data.hearts, amount, config.getMinHearts(), config.getMaxHearts());
        });
    }

    public LifeStealConfig getConfig() {
        return config;
    }

    public synchronized void applyMaxHealth(ServerPlayer player) {
        PlayerData data = playerData.get(player.getUUID());
        if (data != null) {
            double maxHealth = data.hearts * 2.0;
            var attribute = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
            if (attribute != null) {
                attribute.setBaseValue(maxHealth);
                if (player.getHealth() > maxHealth) player.setHealth((float) maxHealth);
            }
        }
    }

    private void mutate(Consumer<Map<UUID, PlayerData>> mutation) {
        ensureWritable();
        Map<UUID, PlayerData> candidate = copyPlayerData();
        mutation.accept(candidate);
        persist(candidate);
        playerData.clear();
        playerData.putAll(candidate);
    }

    private Map<UUID, PlayerData> copyPlayerData() {
        Map<UUID, PlayerData> copy = new HashMap<>();
        playerData.forEach((uuid, data) -> copy.put(uuid, data.copy()));
        return copy;
    }

    private void ensureWritable() {
        if (recoveryRequired) {
            throw new IllegalStateException("Hráčská data čekají na ruční obnovení; zápis je zablokován");
        }
        if (dataPath == null) {
            throw new IllegalStateException("Cesta k hráčským datům nebyla inicializována");
        }
    }

    private void persist(Map<UUID, PlayerData> data) {
        try {
            Map<String, PlayerData> serialized = new HashMap<>();
            data.forEach((uuid, player) -> serialized.put(uuid.toString(), player));
            String json = GSON.toJson(serialized);
            Path parent = dataPath.getParent();
            if (parent != null) Files.createDirectories(parent);
            Path tempPath = dataPath.resolveSibling(dataPath.getFileName() + ".tmp");
            Files.writeString(tempPath, json);
            try {
                Files.move(tempPath, dataPath, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tempPath, dataPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOGGER.error("Nepodařilo se uložit hráčská data; změna nebyla přijata", e);
            throw new IllegalStateException("Nepodařilo se trvale uložit hráčská data", e);
        }
    }

    public static class PlayerData {
        public int hearts;
        public int kills;
        public int deaths;
        public String lastKnownName;
        public List<Integer> pendingHeartValues = new ArrayList<>();
        public List<PendingHeartItem> pendingHeartItems = new ArrayList<>();
        public List<UUID> consumedHeartItemIds = new ArrayList<>();
        public List<HeartUseRecovery> heartUseRecoveries = new ArrayList<>();
        /** Magma Shield cooldown end, epoch milliseconds; 0 = no active cooldown. */
        public long magmaShieldCooldownUntil;

        private PlayerData copy() {
            PlayerData copy = new PlayerData();
            copy.hearts = hearts;
            copy.kills = kills;
            copy.deaths = deaths;
            copy.lastKnownName = lastKnownName;
            copy.pendingHeartValues = new ArrayList<>(pendingHeartValues);
            copy.pendingHeartItems = pendingHeartItems.stream().map(PendingHeartItem::copy).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
            copy.consumedHeartItemIds = new ArrayList<>(consumedHeartItemIds);
            copy.heartUseRecoveries = heartUseRecoveries.stream().map(HeartUseRecovery::copy).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
            copy.magmaShieldCooldownUntil = magmaShieldCooldownUntil;
            return copy;
        }
    }

    public static class PendingHeartItem {
        public UUID id;
        public int value;

        public PendingHeartItem() {}

        PendingHeartItem(UUID id, int value) {
            this.id = id;
            this.value = value;
        }

        private PendingHeartItem copy() {
            return new PendingHeartItem(id, value);
        }
    }

    public static class HeartUseRecovery {
        public UUID id;
        public int slot;
        public int value;

        public HeartUseRecovery() {}

        HeartUseRecovery(UUID id, int slot, int value) {
            this.id = id;
            this.slot = slot;
            this.value = value;
        }

        private HeartUseRecovery copy() {
            return new HeartUseRecovery(id, slot, value);
        }
    }
}
