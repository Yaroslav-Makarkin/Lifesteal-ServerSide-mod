package com.jarda.lifesteal.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.jarda.lifesteal.combat.HeartMath;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

public class LifeStealConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger("lifesteal-config");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Pattern ITEM_ID_PATTERN = Pattern.compile("^[a-z0-9_]+:[a-z0-9_/.-]+$");

    // Výchozí hodnoty
    public int startingHearts = 10;
    public int minHearts = 1;
    public int maxHearts = 20;
    public int heartsGainedPerKill = 1;
    public int heartsLostPerDeath = 1;
    public int killAttributionWindowSeconds = 10;
    public boolean debugLogging = false;

    // Předmět srdce
    public String heartItem = "minecraft:heart_of_the_sea";
    // CustomModelData srdce (0 = žádné)
    public int heartCustomModelData = 1009;

    public boolean loseHeartOnNonPlayerDeath = false;

    // Flag Rush event — start a cíl se volí dynamicky při spuštění události
    // (vyvážení vzdáleností hráčů, cíl ~1500 bloků náhodným směrem).
    // Základní předmět vlajky (namespace:path)
    public String flagRushFlagItem = "minecraft:white_banner";

    // Nastavení obchodu a sady
    public int shopStoneAmount = 64;
    public int shopStonePrice = 1;
    public int shopDirtAmount = 64;
    public int shopDirtPrice = 1;
    public int kitPrice = 5;

    private transient Path configPath;

    private LifeStealConfig() {}

    public static LifeStealConfig load(MinecraftServer server) {
        LifeStealConfig config = new LifeStealConfig();
        try {
            config.configPath = server.getServerDirectory().resolve("config").resolve("lifesteal.json");
        } catch (Exception e) {
            LOGGER.warn("Nepodařilo se získat cestu pro konfiguraci: {}", e.getMessage());
            config.configPath = Path.of("config", "lifesteal.json");
        }

        try {
            if (Files.exists(config.configPath)) {
                String json = Files.readString(config.configPath);
                LifeStealConfig loaded = GSON.fromJson(json, LifeStealConfig.class);
                if (loaded != null) {
                    loaded.configPath = config.configPath;
                    loaded.validateAndFix();
                    return loaded;
                }
                Path backupPath = preserveCorruptConfig(config.configPath);
                LOGGER.warn("Konfigurační soubor neobsahuje objekt; původní soubor je zachován v '{}'", backupPath);
            }
        } catch (IOException | JsonParseException e) {
            try {
                Path backupPath = preserveCorruptConfig(config.configPath);
                LOGGER.warn("Nepodařilo se načíst konfiguraci; původní soubor je zachován v '{}': {}",
                        backupPath, e.getMessage());
            } catch (IOException backupError) {
                LOGGER.error("Nepodařilo se zachovat původní konfiguraci", backupError);
                throw new IllegalStateException("Nelze bezpečně obnovit konfiguraci", backupError);
            }
        }

        config.save();
        return config;
    }

    static Path preserveCorruptConfig(Path configPath) throws IOException {
        Path backupPath = configPath.resolveSibling(configPath.getFileName() + ".corrupt-" + System.nanoTime());
        Files.copy(configPath, backupPath);
        return backupPath;
    }

    private void validateAndFix() {
        boolean hasErrors = false;

        if (minHearts < 1) {
            LOGGER.warn("Neplatná hodnota min_hearts: {} (musí být >= 1), používám výchozí: {}", minHearts, 1);
            minHearts = 1;
            hasErrors = true;
        }

        if (minHearts > HeartMath.MAX_SUPPORTED_HEARTS) {
            LOGGER.warn("Neplatná hodnota min_hearts: {} (maximum je {}), používám maximum", minHearts, HeartMath.MAX_SUPPORTED_HEARTS);
            minHearts = HeartMath.MAX_SUPPORTED_HEARTS;
            hasErrors = true;
        }

        if (maxHearts < minHearts || maxHearts > HeartMath.MAX_SUPPORTED_HEARTS) {
            int invalidMaxHearts = maxHearts;
            maxHearts = Math.max(20, minHearts);
            LOGGER.warn("Neplatná hodnota max_hearts: {} (platný rozsah je {} až {}), používám: {}",
                    invalidMaxHearts, minHearts, HeartMath.MAX_SUPPORTED_HEARTS, maxHearts);
            hasErrors = true;
        }

        if (startingHearts < minHearts || startingHearts > maxHearts) {
            LOGGER.warn("Neplatná hodnota starting_hearts: {} (musí být mezi {} a {}), používám výchozí: {}", startingHearts, minHearts, maxHearts, 10);
            startingHearts = Math.max(minHearts, Math.min(maxHearts, 10));
            hasErrors = true;
        }

        if (heartsGainedPerKill < 0) {
            LOGGER.warn("Neplatná hodnota hearts_gained_per_kill: {} (musí být >= 0), používám výchozí: {}", heartsGainedPerKill, 1);
            heartsGainedPerKill = 1;
            hasErrors = true;
        }

        if (heartsLostPerDeath < 0) {
            LOGGER.warn("Neplatná hodnota hearts_lost_per_death: {} (musí být >= 0), používám výchozí: {}", heartsLostPerDeath, 1);
            heartsLostPerDeath = 1;
            hasErrors = true;
        }

        if (killAttributionWindowSeconds < 0) {
            LOGGER.warn("Neplatná hodnota kill_attribution_window_seconds: {} (musí být >= 0), používám výchozí: {}", killAttributionWindowSeconds, 10);
            killAttributionWindowSeconds = 10;
            hasErrors = true;
        }

        // Validace formátu heartItem (namespace:path)
        if (heartItem == null || heartItem.isBlank() || !ITEM_ID_PATTERN.matcher(heartItem).matches()) {
            LOGGER.warn("Neplatný formát heart_item: '{}' (musí být namespace:path), používám výchozí: minecraft:heart_of_the_sea", heartItem);
            heartItem = "minecraft:heart_of_the_sea";
            hasErrors = true;
        }

        if (hasErrors) {
            save();
        }
        validateShopAndKit();
    }

    private void validateShopAndKit() {
        boolean hasErrors = false;

        if (shopStoneAmount < 1 || shopStoneAmount > 64) {
            LOGGER.warn("Neplatná hodnota shop_stone_amount: {} (musí být 1-64), používám výchozí: {}", shopStoneAmount, 64);
            shopStoneAmount = 64;
            hasErrors = true;
        }

        if (shopStonePrice < 0) {
            LOGGER.warn("Neplatná hodnota shop_stone_price: {} (musí být >= 0), používám výchozí: {}", shopStonePrice, 1);
            shopStonePrice = 1;
            hasErrors = true;
        }

        if (shopDirtAmount < 1 || shopDirtAmount > 64) {
            LOGGER.warn("Neplatná hodnota shop_dirt_amount: {} (musí být 1-64), používám výchozí: {}", shopDirtAmount, 64);
            shopDirtAmount = 64;
            hasErrors = true;
        }

        if (shopDirtPrice < 0) {
            LOGGER.warn("Neplatná hodnota shop_dirt_price: {} (musí být >= 0), používám výchozí: {}", shopDirtPrice, 1);
            shopDirtPrice = 1;
            hasErrors = true;
        }

        if (kitPrice < 0) {
            LOGGER.warn("Neplatná hodnota kit_price: {} (musí být >= 0), používám výchozí: {}", kitPrice, 5);
            kitPrice = 5;
            hasErrors = true;
        }

        if (hasErrors) {
            save();
        }
    }

    public void save() {
        try {
            Files.createDirectories(configPath.getParent());
            String json = GSON.toJson(this);
            Path tempPath = configPath.resolveSibling(configPath.getFileName() + ".tmp");
            Files.writeString(tempPath, json);
            try {
                Files.move(tempPath, configPath, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tempPath, configPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOGGER.error("Nepodařilo se uložit konfiguraci: {}", e.getMessage());
        }
    }

    // Public for testing
    public void setConfigPathForTesting(Path path) {
        this.configPath = path;
    }

    // Public for testing
    public void validateAndFixForTesting() {
        validateAndFix();
    }

    public int getStartingHearts() { return startingHearts; }
    public int getMinHearts() { return minHearts; }
    public int getMaxHearts() { return maxHearts; }
    public int getHeartsGainedPerKill() { return heartsGainedPerKill; }
    public int getHeartsLostPerDeath() { return heartsLostPerDeath; }
    public int getKillAttributionWindowSeconds() { return killAttributionWindowSeconds; }
    public boolean isDebugLogging() { return debugLogging; }
    public String getHeartItem() { return heartItem; }

    /** CustomModelData srdce; 0 nebo záporná hodnota znamená "bez model dat". */
    public int getHeartCustomModelData() { return heartCustomModelData > 0 ? heartCustomModelData : 0; }
    public boolean isLoseHeartOnNonPlayerDeath() { return loseHeartOnNonPlayerDeath; }
    public int getShopStoneAmount() { return shopStoneAmount; }
    public int getShopStonePrice() { return shopStonePrice; }
    public int getShopDirtAmount() { return shopDirtAmount; }
    public int getShopDirtPrice() { return shopDirtPrice; }
    public int getKitPrice() { return kitPrice; }
}
