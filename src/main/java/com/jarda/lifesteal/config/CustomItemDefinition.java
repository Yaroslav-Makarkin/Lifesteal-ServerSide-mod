package com.jarda.lifesteal.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * Definition of a custom item loaded from JSON configuration.
 * Supports all properties needed for custom items, GUI items, armor, etc.
 */
public record CustomItemDefinition(
    String id,
    String baseItem,
    String displayName,
    List<String> lore,
    int customModelData,
    String customDataKey,
    String customDataValue,
    int maxStackSize,
    String equipmentSlot,
    Integer durability,
    CustomItemConfig.ArmorAttributes armorAttributes,
    List<String> defaultEnchantments,
    String resourcePackModel,
    String resourcePackTexture,
    String equipmentModel,
    boolean isGuiItem
) {

    public CustomItemDefinition {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Item ID cannot be null or blank");
        }
        if (baseItem == null || baseItem.isBlank()) {
            throw new IllegalArgumentException("Base item cannot be null or blank");
        }
        if (displayName == null) {
            displayName = "";
        }
        if (lore == null) {
            lore = Collections.emptyList();
        }
        if (customModelData <= 0) {
            throw new IllegalArgumentException("CustomModelData must be positive");
        }
        if (maxStackSize <= 0) {
            maxStackSize = 1;
        }
        if (equipmentSlot == null) {
            equipmentSlot = "";
        }
        if (defaultEnchantments == null) {
            defaultEnchantments = Collections.emptyList();
        }
        if (resourcePackModel == null) {
            resourcePackModel = "";
        }
        if (resourcePackTexture == null) {
            resourcePackTexture = "";
        }
        if (equipmentModel == null) {
            equipmentModel = "";
        }
    }

    public static CustomItemDefinition fromJson(JsonObject obj, int index) {
        if (obj == null) {
            throw new JsonParseException("Item definition at index " + index + " is null");
        }

        String id = getStringOrNull(obj, "id");
        if (id == null || id.isBlank()) {
            throw new JsonParseException("Item at index " + index + " missing required 'id' field");
        }

        String baseItem = getStringOrNull(obj, "base_item");
        if (baseItem == null || baseItem.isBlank()) {
            throw new JsonParseException("Item '" + id + "' missing required 'base_item' field");
        }

        String displayName = getStringOrNull(obj, "display_name");
        if (displayName == null) {
            displayName = "";
        }

        List<String> lore = getStringList(obj, "lore");

        int customModelData = obj.has("custom_model_data") ? obj.get("custom_model_data").getAsInt() : 0;
        if (customModelData <= 0) {
            throw new JsonParseException("Item '" + id + "' must have positive 'custom_model_data'");
        }

        String customDataKey = getStringOrNull(obj, "custom_data_key");
        String customDataValue = getStringOrNull(obj, "custom_data_value");

        int maxStackSize = obj.has("max_stack_size") ? obj.get("max_stack_size").getAsInt() : 64;
        if (maxStackSize <= 0) maxStackSize = 64;

        String equipmentSlot = getStringOrNull(obj, "equipment_slot");
        if (equipmentSlot == null) equipmentSlot = "";

        Integer durability = obj.has("durability") ? obj.get("durability").getAsInt() : null;

        CustomItemConfig.ArmorAttributes armorAttributes = null;
        if (obj.has("armor_attributes")) {
            armorAttributes = CustomItemConfig.ArmorAttributes.fromJson(obj.get("armor_attributes").getAsJsonObject());
        }

        List<String> defaultEnchantments = getStringList(obj, "default_enchantments");

        String resourcePackModel = getStringOrNull(obj, "resource_pack_model");
        if (resourcePackModel == null) resourcePackModel = "";

        String resourcePackTexture = getStringOrNull(obj, "resource_pack_texture");
        if (resourcePackTexture == null) resourcePackTexture = "";

        String equipmentModel = getStringOrNull(obj, "equipment_model");
        if (equipmentModel == null) equipmentModel = "";

        boolean isGuiItem = obj.has("is_gui_item") && obj.get("is_gui_item").getAsBoolean();

        return new CustomItemDefinition(
            id, baseItem, displayName, lore, customModelData,
            customDataKey, customDataValue, maxStackSize,
            equipmentSlot, durability, armorAttributes,
            defaultEnchantments,
            resourcePackModel, resourcePackTexture, equipmentModel,
            isGuiItem
        );
    }

    private static String getStringOrNull(JsonObject obj, String key) {
        if (obj.has(key) && obj.get(key).isJsonPrimitive()) {
            String val = obj.get(key).getAsString();
            return val.isBlank() ? null : val;
        }
        return null;
    }

    private static List<String> getStringList(JsonObject obj, String key) {
        if (!obj.has(key) || !obj.get(key).isJsonArray()) {
            return Collections.emptyList();
        }
        return obj.get(key).getAsJsonArray().asList().stream()
                .filter(e -> e.isJsonPrimitive())
                .map(e -> e.getAsString())
                .toList();
    }

    public JsonObject toJson() {
        JsonObject obj = new JsonObject();
        obj.addProperty("id", id);
        obj.addProperty("base_item", baseItem);
        obj.addProperty("display_name", displayName);
        if (!lore.isEmpty()) {
            com.google.gson.JsonArray loreArray = new com.google.gson.JsonArray();
            for (String line : lore) {
                loreArray.add(line);
            }
            obj.add("lore", loreArray);
        }
        obj.addProperty("custom_model_data", customModelData);
        if (customDataKey != null) obj.addProperty("custom_data_key", customDataKey);
        if (customDataValue != null) obj.addProperty("custom_data_value", customDataValue);
        obj.addProperty("max_stack_size", maxStackSize);
        if (!equipmentSlot.isBlank()) obj.addProperty("equipment_slot", equipmentSlot);
        if (durability != null) obj.addProperty("durability", durability);
        if (armorAttributes != null) obj.add("armor_attributes", armorAttributes.toJson());
        if (!defaultEnchantments.isEmpty()) {
            com.google.gson.JsonArray enchArray = new com.google.gson.JsonArray();
            for (String ench : defaultEnchantments) {
                enchArray.add(ench);
            }
            obj.add("default_enchantments", enchArray);
        }
        if (!resourcePackModel.isBlank()) obj.addProperty("resource_pack_model", resourcePackModel);
        if (!resourcePackTexture.isBlank()) obj.addProperty("resource_pack_texture", resourcePackTexture);
        if (!equipmentModel.isBlank()) obj.addProperty("equipment_model", equipmentModel);
        if (isGuiItem) obj.addProperty("is_gui_item", true);
        return obj;
    }

    public Optional<Item> getBaseItem() {
        Identifier id = Identifier.tryParse(baseItem);
        if (id == null) return Optional.empty();
        return BuiltInRegistries.ITEM.getOptional(id);
    }

    public boolean isArmor() {
        return !equipmentSlot.isBlank() && armorAttributes != null;
    }
}