package com.jarda.lifesteal.item;

import com.google.gson.Gson;
import com.jarda.lifesteal.LifeSteal;
import com.jarda.lifesteal.config.CustomItemConfig;
import com.jarda.lifesteal.config.LifeStealConfig;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.Equippable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class LavaFishingItemsTest {

    private LifeStealConfig config;
    private CustomItemConfig customItemConfig;
    private final Gson gson = new Gson();

    @TempDir
    Path tempDir;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // Bind common components to armor items for ItemStack creation
        bindComponentsToArmorItems();
    }

    private static void bindComponentsToArmorItems() {
        DataComponentMap commonComponents = DataComponents.COMMON_ITEM_COMPONENTS;
        bindIfPresent(Items.NETHERITE_HELMET, commonComponents);
        bindIfPresent(Items.NETHERITE_CHESTPLATE, commonComponents);
        bindIfPresent(Items.NETHERITE_LEGGINGS, commonComponents);
        bindIfPresent(Items.NETHERITE_BOOTS, commonComponents);
    }

    private static void bindIfPresent(Item item, DataComponentMap commonComponents) {
        Holder.Reference<Item> holder = (Holder.Reference<Item>) item.builtInRegistryHolder();
        if (holder != null) {
            holder.bindComponents(commonComponents);
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        config = gson.fromJson("{}", LifeStealConfig.class);
        config.setConfigPathForTesting(tempDir.resolve("lifesteal.json"));
        config.validateAndFixForTesting();
        
        // Create custom item config with defaults using reflection (constructor and method are private)
        customItemConfig = createCustomItemConfigWithDefaults();
        
        // Set the custom item config on LifeSteal for testing
        setCustomItemConfigForTesting(customItemConfig);
    }

    private CustomItemConfig createCustomItemConfigWithDefaults() throws Exception {
        Constructor<CustomItemConfig> constructor = CustomItemConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        CustomItemConfig config = constructor.newInstance();
        Method generateDefaults = CustomItemConfig.class.getDeclaredMethod("generateDefaults");
        generateDefaults.setAccessible(true);
        generateDefaults.invoke(config);
        return config;
    }

    private void setCustomItemConfigForTesting(CustomItemConfig customItemConfig) throws Exception {
        Field field = LifeSteal.class.getDeclaredField("customItemConfig");
        field.setAccessible(true);
        field.set(null, customItemConfig);
    }

    @Test
    void testFireNegritHelmet_HasEquippableComponent() throws Exception {
        // Test using fallback method directly (bypasses config lookup)
        ItemStack stack = createFallbackFireNegritHelmet();
        
        assertFalse(stack.isEmpty());
        assertEquals(Items.NETHERITE_HELMET, stack.getItem());
        
        // Verify CustomModelData
        var customModelData = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        assertNotNull(customModelData);
        assertEquals(1004f, customModelData.floats().getFirst(), 0.001f);
        
        // Verify Equippable component
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        assertNotNull(equippable, "FireNegrit Helmet should have Equippable component");
        assertEquals(EquipmentSlot.HEAD, equippable.slot());
    }

    @Test
    void testFireNegritChestplate_HasEquippableComponent() throws Exception {
        ItemStack stack = createFallbackFireNegritChestplate();
        
        assertFalse(stack.isEmpty());
        assertEquals(Items.NETHERITE_CHESTPLATE, stack.getItem());
        
        var customModelData = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        assertNotNull(customModelData);
        assertEquals(1005f, customModelData.floats().getFirst(), 0.001f);
        
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        assertNotNull(equippable, "FireNegrit Chestplate should have Equippable component");
        assertEquals(EquipmentSlot.CHEST, equippable.slot());
    }

    @Test
    void testFireNegritLeggings_HasEquippableComponent() throws Exception {
        ItemStack stack = createFallbackFireNegritLeggings();
        
        assertFalse(stack.isEmpty());
        assertEquals(Items.NETHERITE_LEGGINGS, stack.getItem());
        
        var customModelData = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        assertNotNull(customModelData);
        assertEquals(1006f, customModelData.floats().getFirst(), 0.001f);
        
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        assertNotNull(equippable, "FireNegrit Leggings should have Equippable component");
        assertEquals(EquipmentSlot.LEGS, equippable.slot());
    }

    @Test
    void testFireNegritBoots_HasEquippableComponent() throws Exception {
        ItemStack stack = createFallbackFireNegritBoots();
        
        assertFalse(stack.isEmpty());
        assertEquals(Items.NETHERITE_BOOTS, stack.getItem());
        
        var customModelData = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        assertNotNull(customModelData);
        assertEquals(1007f, customModelData.floats().getFirst(), 0.001f);
        
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        assertNotNull(equippable, "FireNegrit Boots should have Equippable component");
        assertEquals(EquipmentSlot.FEET, equippable.slot());
    }

    @Test
    void testFireNegritArmor_AllHaveCorrectCustomModelData() throws Exception {
        var helmet = createFallbackFireNegritHelmet();
        var chestplate = createFallbackFireNegritChestplate();
        var leggings = createFallbackFireNegritLeggings();
        var boots = createFallbackFireNegritBoots();
        
        assertEquals(1004f, helmet.get(DataComponents.CUSTOM_MODEL_DATA).floats().getFirst(), 0.001f);
        assertEquals(1005f, chestplate.get(DataComponents.CUSTOM_MODEL_DATA).floats().getFirst(), 0.001f);
        assertEquals(1006f, leggings.get(DataComponents.CUSTOM_MODEL_DATA).floats().getFirst(), 0.001f);
        assertEquals(1007f, boots.get(DataComponents.CUSTOM_MODEL_DATA).floats().getFirst(), 0.001f);
    }

    private ItemStack createFallbackFireNegritHelmet() throws Exception {
        Method method = LavaFishingItems.class.getDeclaredMethod("fallbackCreateFireNegritHelmet");
        method.setAccessible(true);
        try {
            return (ItemStack) method.invoke(null);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw new RuntimeException("fallbackCreateFireNegritHelmet threw exception", e.getCause());
        }
    }

    private ItemStack createFallbackFireNegritChestplate() throws Exception {
        Method method = LavaFishingItems.class.getDeclaredMethod("fallbackCreateFireNegritChestplate");
        method.setAccessible(true);
        try {
            return (ItemStack) method.invoke(null);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw new RuntimeException("fallbackCreateFireNegritChestplate threw exception", e.getCause());
        }
    }

    private ItemStack createFallbackFireNegritLeggings() throws Exception {
        Method method = LavaFishingItems.class.getDeclaredMethod("fallbackCreateFireNegritLeggings");
        method.setAccessible(true);
        try {
            return (ItemStack) method.invoke(null);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw new RuntimeException("fallbackCreateFireNegritLeggings threw exception", e.getCause());
        }
    }

    private ItemStack createFallbackFireNegritBoots() throws Exception {
        Method method = LavaFishingItems.class.getDeclaredMethod("fallbackCreateFireNegritBoots");
        method.setAccessible(true);
        try {
            return (ItemStack) method.invoke(null);
        } catch (java.lang.reflect.InvocationTargetException e) {
            throw new RuntimeException("fallbackCreateFireNegritBoots threw exception", e.getCause());
        }
    }
}