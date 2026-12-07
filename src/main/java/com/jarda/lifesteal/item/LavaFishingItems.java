package com.jarda.lifesteal.item;

import com.jarda.lifesteal.LifeSteal;
import com.jarda.lifesteal.config.CustomItemConfig;
import com.jarda.lifesteal.item.FireNegritEnchanting;
import com.jarda.lifesteal.config.CustomItemDefinition;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.Equippable;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Lava Fishing item mappings using vanilla items with CustomModelData.
 * No custom items are registered - all items use vanilla base items with
 * CustomModelData values that match the Just SMP resource pack.
 * 
 * Item definitions are loaded from config/lifesteal/custom_items.json
 */
public final class LavaFishingItems {

    // Custom data keys for server-side identification
    private static final String LAVA_FISHING_ITEM_KEY = "lifesteal:lava_fishing_item";
    private static final String LAVA_FISHING_ITEM_TYPE_KEY = "lava_fishing_item_type";

    // Item type identifiers (must match config JSON)
    public static final String TYPE_FIRENEGRIT_INGOT = "firenegrit_ingot";
    public static final String TYPE_FIRENEGRIT_UPGRADE_SMITHING_TEMPLATE = "firenegrit_upgrade_smithing_template";
    public static final String TYPE_CONCENTRATED_LAVA_BALL = "concentrated_lava_ball";
    public static final String TYPE_LUCK_OF_THE_LAVA_BOOK = "luck_of_the_lava_book";
    public static final String TYPE_FIRENEGRIT_HELMET = "firenegrit_helmet";
    public static final String TYPE_FIRENEGRIT_CHESTPLATE = "firenegrit_chestplate";
    public static final String TYPE_FIRENEGRIT_LEGGINGS = "firenegrit_leggings";
    public static final String TYPE_FIRENEGRIT_BOOTS = "firenegrit_boots";
    public static final String TYPE_REINFORCED_DIAMOND_HELMET = "reinforced_diamond_helmet";
    public static final String TYPE_REINFORCED_DIAMOND_CHESTPLATE = "reinforced_diamond_chestplate";
    public static final String TYPE_REINFORCED_DIAMOND_LEGGINGS = "reinforced_diamond_leggings";
    public static final String TYPE_REINFORCED_DIAMOND_BOOTS = "reinforced_diamond_boots";

    private LavaFishingItems() {}

    /**
     * Gets the custom item config instance.
     */
    private static CustomItemConfig getConfig() {
        return LifeSteal.getCustomItemConfig();
    }

    /**
     * Gets a custom item definition by ID.
     */
    private static Optional<CustomItemDefinition> getDef(String id) {
        return getConfig().getItem(id);
    }

    /**
     * Creates an item stack from a custom item definition.
     */
    private static ItemStack createFromDef(CustomItemDefinition def) {
        Optional<Item> baseItemOpt = def.getBaseItem();
        if (baseItemOpt.isEmpty()) {
            LifeSteal.LOGGER.warn("Invalid base item for custom item '{}': {}", def.id(), def.baseItem());
            return ItemStack.EMPTY;
        }
        Item baseItem = baseItemOpt.get();
        ItemStack stack = new ItemStack(baseItem);
        
        // Set CustomModelData - value must be in floats list (index 0) to match resource pack range_dispatch
        stack.set(DataComponents.CUSTOM_MODEL_DATA, 
            new CustomModelData(List.of((float) def.customModelData()), List.of(), List.of(), List.of()));
        
        // Set CustomData for server-side identification
        if (def.customDataKey() != null && !def.customDataKey().isBlank() 
                && def.customDataValue() != null && !def.customDataValue().isBlank()) {
            CompoundTag tag = new CompoundTag();
            tag.putString(def.customDataKey(), def.customDataValue());
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        }
        
        // Apply equipment model for FireNegrit armor
        if (def.equipmentModel() != null && !def.equipmentModel().isBlank()) {
            applyEquipmentModel(stack, def.equipmentModel());
        }
        
        // Set max stack size if different from default
        if (def.maxStackSize() > 0 && def.maxStackSize() != stack.getMaxStackSize()) {
            // Note: maxStackSize is typically fixed per item type in vanilla
            // This is just for reference; actual stack size is set by caller
        }
        
        return stack;
    }
    
    /**
     * Applies the equipment model to the item stack for custom armor rendering.
     */
    private static void applyEquipmentModel(ItemStack stack, String equipmentModel) {
        // The equipment model is applied via the equippable component's asset field
        // The equipmentModel is a resource location like "just_smp:firenegrit"
        // Determine the equipment slot from the base item
        EquipmentSlot slot = getEquipmentSlot(stack.getItem());
        if (slot == null) {
            LifeSteal.LOGGER.warn("Cannot apply equipment model '{}' to non-armor item: {}", equipmentModel, stack.getItem());
            return;
        }
        
        try {
            Identifier modelId = Identifier.tryParse(equipmentModel);
            if (modelId != null) {
                // Create the Equippable component with the asset_id
                // The asset is referenced by its registry key
                // EquipmentAsset registry key is "equipment_asset"
                ResourceKey<net.minecraft.world.item.equipment.EquipmentAsset> assetKey = 
                    ResourceKey.create(ResourceKey.createRegistryKey(Identifier.parse("minecraft:equipment_asset")), modelId);
                
                Equippable equippable = Equippable.builder(slot)
                    .setAsset(assetKey)
                    .build();
                
                stack.set(DataComponents.EQUIPPABLE, equippable);
                LifeSteal.LOGGER.debug("Applied equipment model '{}' to {} with slot {}", equipmentModel, stack.getItem(), slot);
            }
        } catch (Exception e) {
            LifeSteal.LOGGER.warn("Failed to apply equipment model '{}': {}", equipmentModel, e.getMessage());
        }
    }
    
    /**
     * Determines the equipment slot for a given armor item.
     */
    private static EquipmentSlot getEquipmentSlot(Item item) {
        if (item == Items.NETHERITE_HELMET || item == Items.DIAMOND_HELMET || item == Items.IRON_HELMET || 
            item == Items.GOLDEN_HELMET || item == Items.LEATHER_HELMET || item == Items.CHAINMAIL_HELMET ||
            item == Items.COPPER_HELMET || item == Items.TURTLE_HELMET) {
            return EquipmentSlot.HEAD;
        }
        if (item == Items.NETHERITE_CHESTPLATE || item == Items.DIAMOND_CHESTPLATE || item == Items.IRON_CHESTPLATE ||
            item == Items.GOLDEN_CHESTPLATE || item == Items.LEATHER_CHESTPLATE || item == Items.CHAINMAIL_CHESTPLATE ||
            item == Items.COPPER_CHESTPLATE) {
            return EquipmentSlot.CHEST;
        }
        if (item == Items.NETHERITE_LEGGINGS || item == Items.DIAMOND_LEGGINGS || item == Items.IRON_LEGGINGS ||
            item == Items.GOLDEN_LEGGINGS || item == Items.LEATHER_LEGGINGS || item == Items.CHAINMAIL_LEGGINGS ||
            item == Items.COPPER_LEGGINGS) {
            return EquipmentSlot.LEGS;
        }
        if (item == Items.NETHERITE_BOOTS || item == Items.DIAMOND_BOOTS || item == Items.IRON_BOOTS ||
            item == Items.GOLDEN_BOOTS || item == Items.LEATHER_BOOTS || item == Items.CHAINMAIL_BOOTS ||
            item == Items.COPPER_BOOTS) {
            return EquipmentSlot.FEET;
        }
        return null;
    }

    /**
     * Creates a FireNegrit Ingot item stack.
     */
    public static ItemStack createFireNegritIngot() {
        return getDef(TYPE_FIRENEGRIT_INGOT)
                .map(LavaFishingItems::createFromDef)
                .orElseGet(() -> fallbackCreateFireNegritIngot());
    }

    /**
     * Creates a FireNegrit Upgrade Smithing Template item stack.
     */
    public static ItemStack createFireNegritUpgradeSmithingTemplate() {
        return getDef(TYPE_FIRENEGRIT_UPGRADE_SMITHING_TEMPLATE)
                .map(LavaFishingItems::createFromDef)
                .orElseGet(() -> fallbackCreateFireNegritUpgradeSmithingTemplate());
    }

    /**
     * Creates a Concentrated Lava Ball item stack.
     */
    public static ItemStack createConcentratedLavaBall() {
        return getDef(TYPE_CONCENTRATED_LAVA_BALL)
                .map(LavaFishingItems::createFromDef)
                .orElseGet(() -> fallbackCreateConcentratedLavaBall());
    }

    /**
     * Creates a Luck of the Lava Book item stack (enchanted book with custom data).
     */
    public static ItemStack createLuckOfTheLavaBook() {
        return getDef(TYPE_LUCK_OF_THE_LAVA_BOOK)
                .map(LavaFishingItems::createFromDef)
                .orElseGet(() -> fallbackCreateLuckOfTheLavaBook());
    }

    /**
     * Creates a FireNegrit Helmet item stack.
     */
    public static ItemStack createFireNegritHelmet() {
        return withFireProtection(getDef(TYPE_FIRENEGRIT_HELMET)
                .map(LavaFishingItems::createFromDef)
                .orElseGet(() -> fallbackCreateFireNegritHelmet()));
    }

    /**
     * Creates a FireNegrit Chestplate item stack.
     */
    public static ItemStack createFireNegritChestplate() {
        return withFireProtection(getDef(TYPE_FIRENEGRIT_CHESTPLATE)
                .map(LavaFishingItems::createFromDef)
                .orElseGet(() -> fallbackCreateFireNegritChestplate()));
    }

    /**
     * Creates a FireNegrit Leggings item stack.
     */
    public static ItemStack createFireNegritLeggings() {
        return withFireProtection(getDef(TYPE_FIRENEGRIT_LEGGINGS)
                .map(LavaFishingItems::createFromDef)
                .orElseGet(() -> fallbackCreateFireNegritLeggings()));
    }

    /**
     * Creates a FireNegrit Boots item stack.
     */
    public static ItemStack createFireNegritBoots() {
        return withFireProtection(getDef(TYPE_FIRENEGRIT_BOOTS)
                .map(LavaFishingItems::createFromDef)
                .orElseGet(() -> fallbackCreateFireNegritBoots()));
    }

    /**
     * FireNegrit armor ships with its Fire Protection enchantment (stored as custom data
     * so it survives enchantment-exclusivity and vanilla-client book combine limits).
     */
    private static ItemStack withFireProtection(ItemStack stack) {
        if (isFireNegritArmor(stack)) {
            FireNegritEnchanting.applyDefault(stack);
        }
        return stack;
    }

    // Reinforced Diamond creators (config values win, fallback keeps parity)

    public static ItemStack createReinforcedDiamondHelmet() {
        return createReinforcedDiamond(TYPE_REINFORCED_DIAMOND_HELMET, () -> fallbackCreateReinforcedDiamondHelmet());
    }

    public static ItemStack createReinforcedDiamondChestplate() {
        return createReinforcedDiamond(TYPE_REINFORCED_DIAMOND_CHESTPLATE, () -> fallbackCreateReinforcedDiamondChestplate());
    }

    public static ItemStack createReinforcedDiamondLeggings() {
        return createReinforcedDiamond(TYPE_REINFORCED_DIAMOND_LEGGINGS, () -> fallbackCreateReinforcedDiamondLeggings());
    }

    public static ItemStack createReinforcedDiamondBoots() {
        return createReinforcedDiamond(TYPE_REINFORCED_DIAMOND_BOOTS, () -> fallbackCreateReinforcedDiamondBoots());
    }

    private static ItemStack createReinforcedDiamond(String type, java.util.function.Supplier<ItemStack> fallback) {
        return getDef(type)
                .map(def -> withArmorAttributes(createFromDef(def), def))
                .orElseGet(fallback);
    }

    /**
     * Applies the config armor attributes (armor / toughness / knockback resistance).
     * Replaces the vanilla diamond attribute modifiers so the reinforced diamond armor
     * has better defensive stats than ordinary diamond armor.
     * FireNegrit armor keeps its vanilla netherite modifiers, so this is only called for reinforced pieces.
     */
    private static ItemStack withArmorAttributes(ItemStack stack, CustomItemDefinition def) {
        if (stack.isEmpty() || def.armorAttributes() == null) {
            return stack;
        }
        EquipmentSlot slot = getEquipmentSlot(stack.getItem());
        if (slot == null) {
            return stack;
        }
        EquipmentSlotGroup group = EquipmentSlotGroup.bySlot(slot);
        String idPrefix = def.id();
        ItemAttributeModifiers.Builder builder = ItemAttributeModifiers.builder();
        builder.add(Attributes.ARMOR,
                new AttributeModifier(Identifier.fromNamespaceAndPath("lifesteal", idPrefix + "_armor"), def.armorAttributes().armor, AttributeModifier.Operation.ADD_VALUE), group);
        builder.add(Attributes.ARMOR_TOUGHNESS,
                new AttributeModifier(Identifier.fromNamespaceAndPath("lifesteal", idPrefix + "_toughness"), def.armorAttributes().toughness, AttributeModifier.Operation.ADD_VALUE), group);
        if (def.armorAttributes().knockbackResistance > 0f) {
            builder.add(Attributes.KNOCKBACK_RESISTANCE,
                    new AttributeModifier(Identifier.fromNamespaceAndPath("lifesteal", idPrefix + "_knockback_resistance"), def.armorAttributes().knockbackResistance, AttributeModifier.Operation.ADD_VALUE), group);
        }
        stack.set(DataComponents.ATTRIBUTE_MODIFIERS, builder.build());
        return stack;
    }

    private static ItemStack fallbackCreateReinforcedDiamondHelmet() {
        return reinforcedDiamondStack(Items.DIAMOND_HELMET, 1012, TYPE_REINFORCED_DIAMOND_HELMET, 4, 3, 1);
    }

    private static ItemStack fallbackCreateReinforcedDiamondChestplate() {
        return reinforcedDiamondStack(Items.DIAMOND_CHESTPLATE, 1013, TYPE_REINFORCED_DIAMOND_CHESTPLATE, 10, 3, 1);
    }

    private static ItemStack fallbackCreateReinforcedDiamondLeggings() {
        return reinforcedDiamondStack(Items.DIAMOND_LEGGINGS, 1014, TYPE_REINFORCED_DIAMOND_LEGGINGS, 7, 3, 1);
    }

    private static ItemStack fallbackCreateReinforcedDiamondBoots() {
        return reinforcedDiamondStack(Items.DIAMOND_BOOTS, 1015, TYPE_REINFORCED_DIAMOND_BOOTS, 4, 3, 1);
    }

    private static ItemStack reinforcedDiamondStack(Item base, int cmd, String type, int armor, int toughness, int kbTenths) {
        ItemStack stack = new ItemStack(base);
        stack.set(DataComponents.CUSTOM_MODEL_DATA,
                new CustomModelData(List.of((float) cmd), List.of(), List.of(), List.of()));
        CompoundTag tag = new CompoundTag();
        tag.putString(LAVA_FISHING_ITEM_TYPE_KEY, type);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        applyEquipmentModel(stack, "just_smp:reinforced_diamond");
        EquipmentSlotGroup group = EquipmentSlotGroup.bySlot(getEquipmentSlot(base));
        ItemAttributeModifiers.Builder builder = ItemAttributeModifiers.builder();
        builder.add(Attributes.ARMOR,
                new AttributeModifier(Identifier.fromNamespaceAndPath("lifesteal", "reinforced_diamond_armor"), armor, AttributeModifier.Operation.ADD_VALUE), group);
        builder.add(Attributes.ARMOR_TOUGHNESS,
                new AttributeModifier(Identifier.fromNamespaceAndPath("lifesteal", "reinforced_diamond_toughness"), toughness, AttributeModifier.Operation.ADD_VALUE), group);
        builder.add(Attributes.KNOCKBACK_RESISTANCE,
                new AttributeModifier(Identifier.fromNamespaceAndPath("lifesteal", "reinforced_diamond_knockback_resistance"), kbTenths / 10.0, AttributeModifier.Operation.ADD_VALUE), group);
        stack.set(DataComponents.ATTRIBUTE_MODIFIERS, builder.build());
        return stack;
    }

    // Fallback methods for when config is not loaded or item not found
    private static ItemStack fallbackCreateFireNegritIngot() {
        ItemStack stack = new ItemStack(Items.NETHERITE_INGOT);
        stack.set(DataComponents.CUSTOM_MODEL_DATA, 
            new CustomModelData(List.of(1001f), List.of(), List.of(), List.of()));
        CompoundTag tag = new CompoundTag();
        tag.putString(LAVA_FISHING_ITEM_TYPE_KEY, TYPE_FIRENEGRIT_INGOT);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    private static ItemStack fallbackCreateFireNegritUpgradeSmithingTemplate() {
        ItemStack stack = new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE);
        stack.set(DataComponents.CUSTOM_MODEL_DATA, 
            new CustomModelData(List.of(1002f), List.of(), List.of(), List.of()));
        CompoundTag tag = new CompoundTag();
        tag.putString(LAVA_FISHING_ITEM_TYPE_KEY, TYPE_FIRENEGRIT_UPGRADE_SMITHING_TEMPLATE);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    private static ItemStack fallbackCreateConcentratedLavaBall() {
        ItemStack stack = new ItemStack(Items.MAGMA_CREAM);
        stack.set(DataComponents.CUSTOM_MODEL_DATA, 
            new CustomModelData(List.of(1003f), List.of(), List.of(), List.of()));
        CompoundTag tag = new CompoundTag();
        tag.putString(LAVA_FISHING_ITEM_TYPE_KEY, TYPE_CONCENTRATED_LAVA_BALL);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    private static ItemStack fallbackCreateLuckOfTheLavaBook() {
        ItemStack stack = new ItemStack(Items.ENCHANTED_BOOK);
        stack.set(DataComponents.CUSTOM_MODEL_DATA, 
            new CustomModelData(List.of(1008f), List.of(), List.of(), List.of()));
        CompoundTag tag = new CompoundTag();
        tag.putString(LAVA_FISHING_ITEM_TYPE_KEY, TYPE_LUCK_OF_THE_LAVA_BOOK);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return stack;
    }

    private static ItemStack fallbackCreateFireNegritHelmet() {
        ItemStack stack = new ItemStack(Items.NETHERITE_HELMET);
        stack.set(DataComponents.CUSTOM_MODEL_DATA, 
            new CustomModelData(List.of(1004f), List.of(), List.of(), List.of()));
        CompoundTag tag = new CompoundTag();
        tag.putString(LAVA_FISHING_ITEM_TYPE_KEY, TYPE_FIRENEGRIT_HELMET);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        applyEquipmentModel(stack, "just_smp:firenegrit");
        return stack;
    }

    private static ItemStack fallbackCreateFireNegritChestplate() {
        ItemStack stack = new ItemStack(Items.NETHERITE_CHESTPLATE);
        stack.set(DataComponents.CUSTOM_MODEL_DATA, 
            new CustomModelData(List.of(1005f), List.of(), List.of(), List.of()));
        CompoundTag tag = new CompoundTag();
        tag.putString(LAVA_FISHING_ITEM_TYPE_KEY, TYPE_FIRENEGRIT_CHESTPLATE);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        applyEquipmentModel(stack, "just_smp:firenegrit");
        return stack;
    }

    private static ItemStack fallbackCreateFireNegritLeggings() {
        ItemStack stack = new ItemStack(Items.NETHERITE_LEGGINGS);
        stack.set(DataComponents.CUSTOM_MODEL_DATA, 
            new CustomModelData(List.of(1006f), List.of(), List.of(), List.of()));
        CompoundTag tag = new CompoundTag();
        tag.putString(LAVA_FISHING_ITEM_TYPE_KEY, TYPE_FIRENEGRIT_LEGGINGS);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        applyEquipmentModel(stack, "just_smp:firenegrit");
        return stack;
    }

    private static ItemStack fallbackCreateFireNegritBoots() {
        ItemStack stack = new ItemStack(Items.NETHERITE_BOOTS);
        stack.set(DataComponents.CUSTOM_MODEL_DATA, 
            new CustomModelData(List.of(1007f), List.of(), List.of(), List.of()));
        CompoundTag tag = new CompoundTag();
        tag.putString(LAVA_FISHING_ITEM_TYPE_KEY, TYPE_FIRENEGRIT_BOOTS);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        applyEquipmentModel(stack, "just_smp:firenegrit");
        return stack;
    }

    /**
     * Checks if an item stack is a Lava Fishing custom item.
     */
    public static boolean isLavaFishingItem(ItemStack stack) {
        if (stack.isEmpty()) return false;
        var customData = stack.get(DataComponents.CUSTOM_DATA);
        if (customData == null) return false;
        CompoundTag nbt = customData.copyTag();
        return nbt.contains(LAVA_FISHING_ITEM_TYPE_KEY);
    }

    /**
     * Gets the Lava Fishing item type from an item stack.
     * Returns null if not a Lava Fishing item.
     */
    public static String getLavaFishingItemType(ItemStack stack) {
        if (!isLavaFishingItem(stack)) return null;
        var customData = stack.get(DataComponents.CUSTOM_DATA);
        if (customData == null) return null;
        CompoundTag nbt = customData.copyTag();
        return nbt.getStringOr(LAVA_FISHING_ITEM_TYPE_KEY, "");
    }

    /**
     * Checks if an item stack is a FireNegrit armor piece.
     */
    public static boolean isFireNegritArmor(ItemStack stack) {
        String type = getLavaFishingItemType(stack);
        return type != null && (type.equals(TYPE_FIRENEGRIT_HELMET) || type.equals(TYPE_FIRENEGRIT_CHESTPLATE)
                || type.equals(TYPE_FIRENEGRIT_LEGGINGS) || type.equals(TYPE_FIRENEGRIT_BOOTS));
    }

    /**
     * Checks if an item stack is a specific FireNegrit armor piece.
     */
    public static boolean isFireNegritHelmet(ItemStack stack) {
        return TYPE_FIRENEGRIT_HELMET.equals(getLavaFishingItemType(stack));
    }

    public static boolean isFireNegritChestplate(ItemStack stack) {
        return TYPE_FIRENEGRIT_CHESTPLATE.equals(getLavaFishingItemType(stack));
    }

    public static boolean isFireNegritLeggings(ItemStack stack) {
        return TYPE_FIRENEGRIT_LEGGINGS.equals(getLavaFishingItemType(stack));
    }

    public static boolean isFireNegritBoots(ItemStack stack) {
        return TYPE_FIRENEGRIT_BOOTS.equals(getLavaFishingItemType(stack));
    }

    /**
     * Checks if an item stack is a FireNegrit Ingot.
     */
    public static boolean isFireNegritIngot(ItemStack stack) {
        return TYPE_FIRENEGRIT_INGOT.equals(getLavaFishingItemType(stack));
    }

    /**
     * Checks if an item stack is a FireNegrit Upgrade Smithing Template.
     */
    public static boolean isFireNegritUpgradeSmithingTemplate(ItemStack stack) {
        return TYPE_FIRENEGRIT_UPGRADE_SMITHING_TEMPLATE.equals(getLavaFishingItemType(stack));
    }

    /**
     * Checks if an item stack is a Concentrated Lava Ball.
     */
    public static boolean isConcentratedLavaBall(ItemStack stack) {
        return TYPE_CONCENTRATED_LAVA_BALL.equals(getLavaFishingItemType(stack));
    }

    /**
     * Checks if an item stack is a Luck of the Lava Book.
     */
    public static boolean isLuckOfTheLavaBook(ItemStack stack) {
        return TYPE_LUCK_OF_THE_LAVA_BOOK.equals(getLavaFishingItemType(stack));
    }

    /**
     * Checks if an item stack is a Reinforced Diamond armor piece.
     */
    public static boolean isReinforcedDiamondArmor(ItemStack stack) {
        String type = getLavaFishingItemType(stack);
        return type != null && (type.equals(TYPE_REINFORCED_DIAMOND_HELMET) || type.equals(TYPE_REINFORCED_DIAMOND_CHESTPLATE)
                || type.equals(TYPE_REINFORCED_DIAMOND_LEGGINGS) || type.equals(TYPE_REINFORCED_DIAMOND_BOOTS));
    }

    public static boolean isReinforcedDiamondHelmet(ItemStack stack) {
        return TYPE_REINFORCED_DIAMOND_HELMET.equals(getLavaFishingItemType(stack));
    }

    public static boolean isReinforcedDiamondChestplate(ItemStack stack) {
        return TYPE_REINFORCED_DIAMOND_CHESTPLATE.equals(getLavaFishingItemType(stack));
    }

    public static boolean isReinforcedDiamondLeggings(ItemStack stack) {
        return TYPE_REINFORCED_DIAMOND_LEGGINGS.equals(getLavaFishingItemType(stack));
    }

    public static boolean isReinforcedDiamondBoots(ItemStack stack) {
        return TYPE_REINFORCED_DIAMOND_BOOTS.equals(getLavaFishingItemType(stack));
    }
}