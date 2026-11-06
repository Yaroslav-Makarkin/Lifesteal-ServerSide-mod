package com.jarda.lifesteal.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import com.jarda.lifesteal.combat.HeartMath;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import com.jarda.lifesteal.config.LifeStealConfig;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PlayerDataManager {
    private static final Logger LOGGER = LoggerFactory.getLogger("lifesteal-playerdata");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Type MAP_TYPE = new TypeToken<Map<String, PlayerData>>(){}.getType();

    private final Map<UUID, PlayerData> playerData = new ConcurrentHashMap<>();
    private Path dataPath;
    private final LifeStealConfig config;

    public PlayerDataManager(LifeStealConfig config) {
        this.config = config;
    }

public void load(MinecraftServer server) {
        // Data uložíme do adresáře se světem.
        try {
            this.dataPath = server.getWorldPath(LevelResource.ROOT).resolve("lifesteal").resolve("lifesteal_playerdata.json");
        } catch (Exception e) {
            LOGGER.warn("Nepodařilo se získat cestu pro data ve světě: {}", e.getMessage());
            this.dataPath = Path.of("lifesteal_playerdata.json");
        }

        try {
            if (Files.exists(dataPath)) {
                String json = Files.readString(dataPath);
                Map<String, PlayerData> loaded = GSON.fromJson(json, MAP_TYPE);
                if (loaded != null) {
                    for (Map.Entry<String, PlayerData> entry : loaded.entrySet()) {
                        try {
                            UUID uuid = UUID.fromString(entry.getKey());
                            PlayerData data = entry.getValue();
                            if (data == null) {
                                continue;
                            }
                            data.hearts = data.hearts < config.getMinHearts()
                                    ? config.getStartingHearts()
                                    : Math.min(config.getMaxHearts(), data.hearts);
                            data.kills = Math.max(0, data.kills);
                            data.deaths = Math.max(0, data.deaths);
                            if (data.pendingHeartValues == null) {
                                data.pendingHeartValues = new ArrayList<>();
                            } else {
                                data.pendingHeartValues.removeIf(value -> value == null || value <= 0);
                            }
                            playerData.put(uuid, data);
                        } catch (IllegalArgumentException e) {
                            LOGGER.warn("Neplatné UUID v hráčských datech: {}", entry.getKey());
                        }
                    }
                    LOGGER.info("Načtena data pro {} hráčů", playerData.size());
                }
            }
        } catch (IOException | JsonParseException e) {
            try {
                Path backupPath = preserveCorruptData(dataPath);
                LOGGER.warn("Nepodařilo se načíst hráčská data; původní soubor je zachován v '{}': {}",
                        backupPath, e.getMessage());
            } catch (IOException backupError) {
                LOGGER.error("Nepodařilo se zachovat původní hráčská data", backupError);
                throw new IllegalStateException("Nelze bezpečně obnovit hráčská data", backupError);
            }
        }
    }

    static Path preserveCorruptData(Path dataPath) throws IOException {
        Path backupPath = dataPath.resolveSibling(dataPath.getFileName() + ".corrupt-" + System.nanoTime());
        Files.copy(dataPath, backupPath);
        return backupPath;
    }

    public void save() {
        try {
            Map<String, PlayerData> toSave = new HashMap<>();
            for (Map.Entry<UUID, PlayerData> entry : playerData.entrySet()) {
                toSave.put(entry.getKey().toString(), entry.getValue());
            }

            String json = GSON.toJson(toSave);
            // Složka lifesteal ve světě ještě nemusí existovat
            Path parent = dataPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path tempPath = dataPath.resolveSibling(dataPath.getFileName() + ".tmp");
            Files.writeString(tempPath, json);
            try {
                Files.move(tempPath, dataPath, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tempPath, dataPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOGGER.error("Nepodařilo se uložit hráčská data: {}", e.getMessage());
        }
    }

    public PlayerData getOrCreate(UUID uuid, String playerName) {
        return playerData.computeIfAbsent(uuid, u -> {
            PlayerData data = new PlayerData();
            data.hearts = config.getStartingHearts();
            data.kills = 0;
            data.deaths = 0;
            data.lastKnownName = playerName;
            return data;
        });
    }

    public PlayerData get(UUID uuid) {
        return playerData.get(uuid);
    }

    public void updateLastKnownName(UUID uuid, String name) {
        PlayerData data = playerData.get(uuid);
        if (data != null) {
            data.lastKnownName = name;
        }
    }

    public void queueHeartItem(UUID uuid, int value) {
        PlayerData data = playerData.get(uuid);
        if (data != null && value > 0) {
            data.pendingHeartValues.add(value);
            save();
        }
    }

    public List<Integer> takePendingHeartItems(UUID uuid) {
        PlayerData data = playerData.get(uuid);
        if (data == null || data.pendingHeartValues.isEmpty()) {
            return List.of();
        }
        List<Integer> pending = List.copyOf(data.pendingHeartValues);
        data.pendingHeartValues.clear();
        save();
        return pending;
    }

    public void addHearts(UUID uuid, int amount) {
        PlayerData data = playerData.get(uuid);
        if (data != null) {
            data.hearts = HeartMath.add(data.hearts, amount, config.getMinHearts(), config.getMaxHearts());
            save();
        }
    }

    public void removeHearts(UUID uuid, int amount) {
        PlayerData data = playerData.get(uuid);
        if (data != null) {
            data.hearts = HeartMath.remove(data.hearts, amount, config.getMinHearts(), config.getMaxHearts());
            save();
        }
    }

    public void setHearts(UUID uuid, int hearts) {
        PlayerData data = playerData.get(uuid);
        if (data != null) {
            data.hearts = HeartMath.clamp(hearts, config.getMinHearts(), config.getMaxHearts());
            save();
        }
    }

    public void recordKill(UUID uuid) {
        PlayerData data = playerData.get(uuid);
        if (data != null) {
            data.kills++;
            save();
        }
    }

    public void recordDeath(UUID uuid) {
        PlayerData data = playerData.get(uuid);
        if (data != null) {
            data.deaths++;
            save();
        }
    }

    public LifeStealConfig getConfig() {
        return config;
    }

    public void applyMaxHealth(ServerPlayer player) {
        PlayerData data = playerData.get(player.getUUID());
        if (data != null) {
            double maxHealth = data.hearts * 2.0;
            var attribute = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
            if (attribute != null) {
                attribute.setBaseValue(maxHealth);
                // Omezíme aktuální zdraví podle nového maxima.
                if (player.getHealth() > maxHealth) {
                    player.setHealth((float) maxHealth);
                }
            }
        }
    }

    public static class PlayerData {
        public int hearts;
        public int kills;
        public int deaths;
        public String lastKnownName;
        public List<Integer> pendingHeartValues = new ArrayList<>();
    }
}
