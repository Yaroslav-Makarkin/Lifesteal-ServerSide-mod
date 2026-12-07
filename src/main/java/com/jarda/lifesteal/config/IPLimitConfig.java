package com.jarda.lifesteal.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public class IPLimitConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger("lifesteal-iplimit-config");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public int defaultLimit = 1;
    public Map<String, Integer> ipLimits = new HashMap<>();

    private transient Path configPath;

    // Package-private for Gson deserialization
    IPLimitConfig() {}

    public static IPLimitConfig load(MinecraftServer server) {
        IPLimitConfig config = new IPLimitConfig();
        try {
            config.configPath = server.getServerDirectory().resolve("config").resolve("lifesteal_iplimits.json");
        } catch (Exception e) {
            LOGGER.warn("Nepodařilo se získat cestu pro IP limit konfiguraci: {}", e.getMessage());
            config.configPath = Path.of("config", "lifesteal_iplimits.json");
        }

        try {
            if (Files.exists(config.configPath)) {
                String json = Files.readString(config.configPath);
                IPLimitConfig loaded = GSON.fromJson(json, IPLimitConfig.class);
                if (loaded != null) {
                    loaded.configPath = config.configPath;
                    loaded.validateAndFix();
                    return loaded;
                }
                Path backupPath = preserveCorruptConfig(config.configPath);
                LOGGER.warn("IP limit konfigurační soubor neobsahuje objekt; původní soubor je zachován v '{}'", backupPath);
            }
        } catch (IOException | JsonParseException e) {
            try {
                Path backupPath = preserveCorruptConfig(config.configPath);
                LOGGER.warn("Nepodařilo se načíst IP limit konfiguraci; původní soubor je zachován v '{}': {}",
                        backupPath, e.getMessage());
            } catch (IOException backupError) {
                LOGGER.error("Nepodařilo se zachovat původní IP limit konfiguraci", backupError);
                throw new IllegalStateException("Nelze bezpečně obnovit IP limit konfiguraci", backupError);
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

        if (defaultLimit < 1) {
            LOGGER.warn("Neplatná hodnota default_limit: {} (musí být >= 1), používám výchozí: {}", defaultLimit, 1);
            defaultLimit = 1;
            hasErrors = true;
        }

        if (defaultLimit > 100) {
            LOGGER.warn("Neplatná hodnota default_limit: {} (maximum je 100), používám maximum: {}", defaultLimit, 100);
            defaultLimit = 100;
            hasErrors = true;
        }

        // Ensure ipLimits is initialized
        if (ipLimits == null) {
            ipLimits = new HashMap<>();
        }

        // Validate IP limits
        Map<String, Integer> validated = new HashMap<>();
        for (Map.Entry<String, Integer> entry : ipLimits.entrySet()) {
            String ip = entry.getKey();
            Integer limit = entry.getValue();

            if (!isValidIP(ip)) {
                LOGGER.warn("Neplatná IP adresa v konfiguraci: '{}', pravidlo bude ignorováno", ip);
                hasErrors = true;
                continue;
            }

            if (limit < 1) {
                LOGGER.warn("Neplatný limit pro IP '{}': {} (musí být >= 1), používám výchozí: {}", ip, limit, 1);
                limit = 1;
                hasErrors = true;
            }

            if (limit > 100) {
                LOGGER.warn("Neplatný limit pro IP '{}': {} (maximum je 100), používám maximum: {}", ip, limit, 100);
                limit = 100;
                hasErrors = true;
            }

            validated.put(normalizeIP(ip), limit);
        }
        ipLimits = validated;

        if (hasErrors) {
            save();
        }
    }

    public static boolean isValidIP(String ip) {
        if (ip == null || ip.isBlank()) {
            return false;
        }
        try {
            InetAddress.getByName(ip);
            return true;
        } catch (UnknownHostException e) {
            return false;
        }
    }

    public static String normalizeIP(String ip) {
        try {
            InetAddress address = InetAddress.getByName(ip);
            return address.getHostAddress();
        } catch (UnknownHostException e) {
            return ip; // Return as-is if parsing fails, validation will catch it
        }
    }

    public void save() {
        try {
            Files.createDirectories(configPath.getParent());
            JsonObject root = new JsonObject();
            root.addProperty("defaultLimit", defaultLimit);

            JsonObject limitsObj = new JsonObject();
            for (Map.Entry<String, Integer> entry : ipLimits.entrySet()) {
                limitsObj.addProperty(entry.getKey(), entry.getValue());
            }
            root.add("ipLimits", limitsObj);

            String json = GSON.toJson(root);
            Path tempPath = configPath.resolveSibling(configPath.getFileName() + ".tmp");
            Files.writeString(tempPath, json);
            try {
                Files.move(tempPath, configPath, java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tempPath, configPath, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            LOGGER.error("Nepodařilo se uložit IP limit konfiguraci: {}", e.getMessage());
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

    public int getDefaultLimit() {
        return defaultLimit;
    }

    public int getLimitForIP(String ip) {
        String normalized = normalizeIP(ip);
        return ipLimits.getOrDefault(normalized, defaultLimit);
    }

    public Optional<Integer> getSpecificLimitForIP(String ip) {
        String normalized = normalizeIP(ip);
        return Optional.ofNullable(ipLimits.get(normalized));
    }

    public void setLimitForIP(String ip, int limit) {
        String normalized = normalizeIP(ip);
        // Clamp limit to valid range
        if (limit < 1) {
            limit = 1;
        } else if (limit > 100) {
            limit = 100;
        }
        if (ipLimits == null) {
            ipLimits = new HashMap<>();
        }
        ipLimits.put(normalized, limit);
        save();
    }

    public void removeLimitForIP(String ip) {
        String normalized = normalizeIP(ip);
        ipLimits.remove(normalized);
        save();
    }

    public Map<String, Integer> getAllLimits() {
        return Map.copyOf(ipLimits);
    }
}