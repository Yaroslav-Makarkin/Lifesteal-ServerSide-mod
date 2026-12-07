package com.jarda.lifesteal.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.jarda.lifesteal.LifeSteal;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Configuration for custom items loaded from JSON.
 * Supports all custom items, GUI items, and their properties.
 */
public class CustomItemConfig {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String CONFIG_FILE_NAME = "custom_items.json";

    private Path configPath;
    private final Map<String, CustomItemDefinition> items = new ConcurrentHashMap<>();

    private CustomItemConfig() {}

    public static CustomItemConfig load(MinecraftServer server) {
        CustomItemConfig config = new CustomItemConfig();
        try {
            config.configPath = server.getServerDirectory().resolve("config").resolve("lifesteal").resolve(CONFIG_FILE_NAME);
        } catch (Exception e) {
            LifeSteal.LOGGER.warn("Could not determine custom items config path: {}", e.getMessage());
            config.configPath = Path.of("config", "lifesteal", CONFIG_FILE_NAME);
        }

        try {
            if (Files.exists(config.configPath)) {
                String json = Files.readString(config.configPath);
                JsonObject root = GSON.fromJson(json, JsonObject.class);
                if (root != null) {
                    config.parseAndValidate(root);
                    return config;
                }
                LifeSteal.LOGGER.warn("Custom items config file does not contain valid JSON object");
            }
        } catch (IOException | JsonParseException e) {
            LifeSteal.LOGGER.error("Failed to load custom items config: {}", e.getMessage(), e);
        }

        // Generate default config if missing or invalid
        LifeSteal.LOGGER.info("Generating default custom items configuration");
        config.generateDefaults();
        config.save();
        return config;
    }

    private void parseAndValidate(JsonObject root) {
        if (!root.has("schema_version") || !root.has("items")) {
            throw new JsonParseException("Missing required fields: schema_version or items");
        }

        int schemaVersion = root.get("schema_version").getAsInt();
        if (schemaVersion != 1) {
            LifeSteal.LOGGER.warn("Unknown schema version: {}, expected 1", schemaVersion);
        }

        JsonElement itemsElement = root.get("items");
        if (!itemsElement.isJsonArray()) {
            throw new JsonParseException("'items' must be a JSON array");
        }

        items.clear();
        int index = 0;
        for (JsonElement element : itemsElement.getAsJsonArray()) {
            index++;
            if (!element.isJsonObject()) {
                LifeSteal.LOGGER.warn("Skipping invalid item entry at index {}: not an object", index);
                continue;
            }
            try {
                CustomItemDefinition def = CustomItemDefinition.fromJson(element.getAsJsonObject(), index);
                if (def != null) {
                    if (items.containsKey(def.id())) {
                        LifeSteal.LOGGER.warn("Duplicate item ID '{}', skipping duplicate", def.id());
                        continue;
                    }
                    items.put(def.id(), def);
                }
            } catch (Exception e) {
                LifeSteal.LOGGER.error("Failed to parse item at index {}: {}", index, e.getMessage(), e);
            }
        }

        LifeSteal.LOGGER.info("Loaded {} custom item definitions", items.size());
    }

    private void generateDefaults() {
        // Default items matching the resource pack and mod's intended behavior
        // Record parameters: id, baseItem, displayName, lore, customModelData, customDataKey, customDataValue,
        // maxStackSize, equipmentSlot, durability, armorAttributes, defaultEnchantments,
        // resourcePackModel, resourcePackTexture, equipmentModel, isGuiItem
        List<CustomItemDefinition> defaults = List.of(
            new CustomItemDefinition(
                "concentrated_lava_ball",
                "minecraft:magma_cream",
                "Koncentrovaná Lava Koule",
                List.of("Unikátní předmět z Lavového Rybaření"),
                1003,
                "lava_fishing_item_type",
                "concentrated_lava_ball",
                64,
                "", null, null,
                Collections.emptyList(),
                "minecraft:item/concentrated_lava_ball",
                "minecraft:item/concentrated_lava_ball",
                "",
                false
            ),
            new CustomItemDefinition(
                "firenegrit_ingot",
                "minecraft:netherite_ingot",
                "FireNegrit Zlato",
                List.of("Používá se k vylepšování zbroje"),
                1001,
                "lava_fishing_item_type",
                "firenegrit_ingot",
                64,
                "", null, null,
                Collections.emptyList(),
                "minecraft:item/firenegrit_ingot",
                "minecraft:item/firenegrit_ingot",
                "",
                false
            ),
            new CustomItemDefinition(
                "firenegrit_upgrade_smithing_template",
                "minecraft:netherite_upgrade_smithing_template",
                "FireNegrit Vylepšovací Šablona",
                List.of("Aplikuje FireNegrit vylepšení na netheritovou zbroj"),
                1002,
                "lava_fishing_item_type",
                "firenegrit_upgrade_smithing_template",
                1,
                "", null, null,
                Collections.emptyList(),
                "minecraft:item/firenegrit_upgrade_smithing_template",
                "minecraft:item/firenegrit_upgrade_smithing_template",
                "",
                false
            ),
            new CustomItemDefinition(
                "luck_of_the_lava_book",
                "minecraft:enchanted_book",
                "Kouzelná Kniha: Štěstí Lavy",
                List.of("Zvyšuje šanci na lepší loot při Lavovém Rybaření"),
                1008,
                "lava_fishing_item_type",
                "luck_of_the_lava_book",
                1,
                "", null, null,
                Collections.emptyList(),
                "minecraft:item/luck_of_the_lava_book",
                "minecraft:item/luck_of_the_lava_book",
                "",
                false
            ),
            new CustomItemDefinition(
                "firenegrit_helmet",
                "minecraft:netherite_helmet",
                "FireNegrit Helma",
                List.of("Chrání před lavou a hořlavinou"),
                1004,
                "lava_fishing_item_type",
                "firenegrit_helmet",
                1,
                "head", 481,
                new ArmorAttributes(3, 3, 0.1f),
                Collections.emptyList(),
                "minecraft:item/firenegrit_helmet",
                "minecraft:item/firenegrit_helmet",
                "just_smp:firenegrit",
                false
            ),
            new CustomItemDefinition(
                "firenegrit_chestplate",
                "minecraft:netherite_chestplate",
                "FireNegrit Plášť",
                List.of("Chrání před lavou a hořlavinou"),
                1005,
                "lava_fishing_item_type",
                "firenegrit_chestplate",
                1,
                "chest", 592,
                new ArmorAttributes(8, 3, 0.1f),
                Collections.emptyList(),
                "minecraft:item/firenegrit_chestplate",
                "minecraft:item/firenegrit_chestplate",
                "just_smp:firenegrit",
                false
            ),
            new CustomItemDefinition(
                "firenegrit_leggings",
                "minecraft:netherite_leggings",
                "FireNegrit Nohavice",
                List.of("Chrání před lavou a hořlavinou"),
                1006,
                "lava_fishing_item_type",
                "firenegrit_leggings",
                1,
                "legs", 555,
                new ArmorAttributes(6, 3, 0.1f),
                Collections.emptyList(),
                "minecraft:item/firenegrit_leggings",
                "minecraft:item/firenegrit_leggings",
                "just_smp:firenegrit",
                false
            ),
            new CustomItemDefinition(
                "firenegrit_boots",
                "minecraft:netherite_boots",
                "FireNegrit Boty",
                List.of("Chrání před lavou a hořlavinou"),
                1007,
                "lava_fishing_item_type",
                "firenegrit_boots",
                1,
                "feet", 481,
                new ArmorAttributes(3, 3, 0.1f),
                Collections.emptyList(),
                "minecraft:item/firenegrit_boots",
                "minecraft:item/firenegrit_boots",
                "just_smp:firenegrit",
                false
            ),
            new CustomItemDefinition(
                "reinforced_diamond_helmet",
                "minecraft:diamond_helmet",
                "Zesílená Diamantová Helma",
                List.of("Nedokončená zesílená diamantová zbroj",
                        "Při nošení tě upaluje",
                        "Vylepší na FireNegrit zbroj pomocí",
                        "FireNegrit vylepšovací šablony a FireNegrit zlata"),
                1012,
                "lava_fishing_item_type",
                "reinforced_diamond_helmet",
                1,
                "head", 363,
new ArmorAttributes(4, 3, 0f),
                Collections.emptyList(),
                "minecraft:item/reinforced_diamond_helmet",
                "minecraft:item/reinforced_diamond_helmet",
                "just_smp:reinforced_diamond",
                false
            ),
            new CustomItemDefinition(
                "reinforced_diamond_chestplate",
                "minecraft:diamond_chestplate",
                "Zesílený Diamantový Plášť",
                List.of("Nedokončená zesílená diamantová zbroj",
                        "Při nošení tě upaluje",
                        "Vylepší na FireNegrit zbroj pomocí",
                        "FireNegrit vylepšovací šablony a FireNegrit zlata"),
                1013,
                "lava_fishing_item_type",
                "reinforced_diamond_chestplate",
                1,
                "chest", 528,
                new ArmorAttributes(10, 3, 0f),
                Collections.emptyList(),
                "minecraft:item/reinforced_diamond_chestplate",
                "minecraft:item/reinforced_diamond_chestplate",
                "just_smp:reinforced_diamond",
                false
            ),
            new CustomItemDefinition(
                "reinforced_diamond_leggings",
                "minecraft:diamond_leggings",
                "Zesílené Diamantové Nohavice",
                List.of("Nedokončená zesílená diamantová zbroj",
                        "Při nošení tě upaluje",
                        "Vylepší na FireNegrit zbroj pomocí",
                        "FireNegrit vylepšovací šablony a FireNegrit zlata"),
                1014,
                "lava_fishing_item_type",
                "reinforced_diamond_leggings",
                1,
                "legs", 495,
                new ArmorAttributes(7, 3, 0f),
                Collections.emptyList(),
                "minecraft:item/reinforced_diamond_leggings",
                "minecraft:item/reinforced_diamond_leggings",
                "just_smp:reinforced_diamond",
                false
            ),
            new CustomItemDefinition(
                "reinforced_diamond_boots",
                "minecraft:diamond_boots",
                "Zesílené Diamantové Boty",
                List.of("Nedokončená zesílená diamantová zbroj",
                        "Při nošení tě upaluje",
                        "Vylepší na FireNegrit zbroj pomocí",
                        "FireNegrit vylepšovací šablony a FireNegrit zlata"),
                1015,
                "lava_fishing_item_type",
                "reinforced_diamond_boots",
                1,
                "feet", 429,
new ArmorAttributes(4, 3, 0f),
                Collections.emptyList(),
                "minecraft:item/reinforced_diamond_boots",
                "minecraft:item/reinforced_diamond_boots",
                "just_smp:reinforced_diamond",
                false
            ),
            new CustomItemDefinition(
                "gui_hearts",
                "minecraft:redstone",
                "Srdce: {value}",
                List.of("Tvůj aktuální počet srdcí"),
                1016,
                null, null,
                64,
                "", null, null,
                Collections.emptyList(),
                "minecraft:item/gui_hearts",
                "minecraft:item/gui_hearts",
                "",
                true
            ),
            new CustomItemDefinition(
                "gui_kills",
                "minecraft:diamond_sword",
                "Zabití: {value}",
                List.of("Počet zabitých hráčů"),
                1014,
                null, null,
                1,
                "", null, null,
                Collections.emptyList(),
                "minecraft:item/gui_kills",
                "minecraft:item/gui_kills",
                "",
                true
            ),
            new CustomItemDefinition(
                "gui_deaths",
                "minecraft:bone",
                "Smrti: {value}",
                List.of("Počet smrtí"),
                1015,
                null, null,
                64,
                "", null, null,
                Collections.emptyList(),
                "minecraft:item/gui_deaths",
                "minecraft:item/gui_deaths",
                "",
                true
            ),
            new CustomItemDefinition(
                "gui_shop",
                "minecraft:emerald",
                "Obchod",
                List.of(
                    "Kámen: {stone_amount} za {stone_price} rudy",
                    "Hlína: {dirt_amount} za {dirt_price} rudy",
                    "Levým kliknutím otevřeš obchod"
                ),
                1010,
                null, null,
                64,
                "", null, null,
                Collections.emptyList(),
                "minecraft:item/shop_coin",
                "minecraft:item/shop_coin",
                "",
                true
            ),
            new CustomItemDefinition(
                "gui_kit",
                "minecraft:nether_star",
                "Koupit PvP Kit",
                List.of(
                    "Obsah: železná zbroj, diamantový meč,",
                    "1x zlaté jablko, 2x ender perla",
                    "Vše s Curse of Vanishing + enchanty",
                    "Cena: {kit_price}x Diamond Ore / Deepslate Diamond Ore"
                ),
                1011,
                null, null,
                1,
                "", null, null,
                Collections.emptyList(),
                "minecraft:item/armor_set_icon",
                "minecraft:item/armor_set_icon",
                "",
                true
            ),
            new CustomItemDefinition(
                "gui_filler",
                "minecraft:black_stained_glass_pane",
                " ",
                Collections.emptyList(),
                1012,
                null, null,
                64,
                "", null, null,
                Collections.emptyList(),
                "minecraft:item/gui_filler",
                "minecraft:item/gui_filler",
                "",
                true
            ),
            new CustomItemDefinition(
                "gui_back",
                "minecraft:arrow",
                "Zpět do hlavního menu",
                List.of("Informace o hráči a PvP sada."),
                1013,
                null, null,
                64,
                "", null, null,
                Collections.emptyList(),
                "minecraft:item/gui_back",
                "minecraft:item/gui_back",
                "",
                true
            )
        );

        for (CustomItemDefinition def : defaults) {
            items.put(def.id(), def);
        }
    }

    public void save() {
        try {
            JsonObject root = new JsonObject();
            root.addProperty("schema_version", 1);

            com.google.gson.JsonArray itemsArray = new com.google.gson.JsonArray();
            for (CustomItemDefinition def : items.values()) {
                itemsArray.add(def.toJson());
            }
            root.add("items", itemsArray);

            Files.createDirectories(configPath.getParent());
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
            LifeSteal.LOGGER.error("Failed to save custom items config: {}", e.getMessage(), e);
        }
    }

    public Optional<CustomItemDefinition> getItem(String id) {
        return Optional.ofNullable(items.get(id));
    }

    public Collection<CustomItemDefinition> getAllItems() {
        return Collections.unmodifiableCollection(items.values());
    }

    public Collection<CustomItemDefinition> getGuiItems() {
        return items.values().stream()
                .filter(CustomItemDefinition::isGuiItem)
                .collect(Collectors.toList());
    }

    public Collection<CustomItemDefinition> getCustomItems() {
        return items.values().stream()
                .filter(def -> !def.isGuiItem())
                .collect(Collectors.toList());
    }

    public Optional<CustomItemDefinition> getItemByCustomModelData(int customModelData) {
        return items.values().stream()
                .filter(def -> def.customModelData() == customModelData)
                .findFirst();
    }

    public void reload(MinecraftServer server) {
        load(server);
    }

    public static class ArmorAttributes {
        public final int armor;
        public final float toughness;
        public final float knockbackResistance;

        public ArmorAttributes(int armor, float toughness, float knockbackResistance) {
            this.armor = armor;
            this.toughness = toughness;
            this.knockbackResistance = knockbackResistance;
        }

        public JsonObject toJson() {
            JsonObject obj = new JsonObject();
            obj.addProperty("armor", armor);
            obj.addProperty("toughness", toughness);
            obj.addProperty("knockback_resistance", knockbackResistance);
            return obj;
        }

        public static ArmorAttributes fromJson(JsonObject obj) {
            int armor = obj.has("armor") ? obj.get("armor").getAsInt() : 0;
            float toughness = obj.has("toughness") ? obj.get("toughness").getAsFloat() : 0f;
            float kb = obj.has("knockback_resistance") ? obj.get("knockback_resistance").getAsFloat() : 0f;
            return new ArmorAttributes(armor, toughness, kb);
        }
    }
}