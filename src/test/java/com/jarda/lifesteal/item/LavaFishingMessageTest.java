package com.jarda.lifesteal.item;

import com.jarda.lifesteal.LifeSteal;
import com.jarda.lifesteal.config.CustomItemConfig;
import com.jarda.lifesteal.config.CustomItemDefinition;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * BUG C — lava fishing catch messages named the wrong item.
 *
 * Custom loot is created from a {@link CustomItemDefinition} that never sets
 * {@code CUSTOM_NAME}, so {@code ItemStack#getHoverName()} returned the vanilla base
 * item name ("Netherite Ingot", "Enchanted Book", "Magma Cream") and the catch
 * message announced that instead of "FireNegrit Zlato" / "Kouzelná Kniha: Štěstí
 * Lavy". The fix resolves the configured display name instead.
 */
class LavaFishingMessageTest {

    private CustomItemConfig customItemConfig;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        bindComponents(Items.NETHERITE_INGOT);
        bindComponents(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE);
        bindComponents(Items.MAGMA_CREAM);
        bindComponents(Items.ENCHANTED_BOOK);
        bindComponents(Items.NETHERITE_HELMET);
        bindComponents(Items.NETHERITE_CHESTPLATE);
        bindComponents(Items.NETHERITE_LEGGINGS);
        bindComponents(Items.NETHERITE_BOOTS);
    }

    private static void bindComponents(Item item) {
        Holder.Reference<Item> holder = (Holder.Reference<Item>) item.builtInRegistryHolder();
        if (holder != null) {
            holder.bindComponents(DataComponents.COMMON_ITEM_COMPONENTS);
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        customItemConfig = createCustomItemConfigWithDefaults();
        Field field = LifeSteal.class.getDeclaredField("customItemConfig");
        field.setAccessible(true);
        field.set(null, customItemConfig);
    }

    private static CustomItemConfig createCustomItemConfigWithDefaults() throws Exception {
        Constructor<CustomItemConfig> constructor = CustomItemConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        CustomItemConfig config = constructor.newInstance();
        Method generateDefaults = CustomItemConfig.class.getDeclaredMethod("generateDefaults");
        generateDefaults.setAccessible(true);
        generateDefaults.invoke(config);
        return config;
    }

    @Test
    void customLootCarriesNoConfiguredNameOfItsOwn() {
        // Root cause: the stack has no CUSTOM_NAME, so getHoverName() can only ever
        // return the vanilla base item name, never the configured display name.
        ItemStack ingot = LavaFishingItems.createFireNegritIngot();

        assertNotNull(ingot);
        assertFalse(ingot.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME),
                "custom loot must not carry a CUSTOM_NAME, which is why the message needs the config name");
    }

    @Test
    void configuredDisplayNameIsTheIntendedMessageText() {
        // The name the config says the item has, i.e. what the message must announce.
        Optional<CustomItemDefinition> def = customItemConfig.getItem(LavaFishingItems.TYPE_FIRENEGRIT_INGOT);

        assertTrue(def.isPresent());
        assertEquals("FireNegrit Zlato", def.get().displayName());
        assertFalse(def.get().displayName().equals(LavaFishingItems.createFireNegritIngot().getHoverName().getString()),
                "configured name must differ from the vanilla name that leaked into the message");
    }

    @Test
    void legendaryBookLootWouldAnnounceTheVanillaBookName() {
        ItemStack book = LavaFishingItems.createLuckOfTheLavaBook();

        assertNotNull(book);
        // Same root cause as every other custom item: no configured name on the stack.
        assertFalse(book.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME),
                "LEGENDARY loot must not announce the vanilla enchanted book name");
        assertEquals(LavaFishingItems.TYPE_LUCK_OF_THE_LAVA_BOOK,
                LavaFishingItems.getLavaFishingItemType(book));
    }

    @Test
    void everyLavaFishingTypeResolvesAConfiguredDisplayName() {
        for (String type : List.of(
                LavaFishingItems.TYPE_FIRENEGRIT_INGOT,
                LavaFishingItems.TYPE_FIRENEGRIT_UPGRADE_SMITHING_TEMPLATE,
                LavaFishingItems.TYPE_CONCENTRATED_LAVA_BALL,
                LavaFishingItems.TYPE_LUCK_OF_THE_LAVA_BOOK,
                LavaFishingItems.TYPE_FIRENEGRIT_HELMET,
                LavaFishingItems.TYPE_FIRENEGRIT_CHESTPLATE,
                LavaFishingItems.TYPE_FIRENEGRIT_LEGGINGS,
                LavaFishingItems.TYPE_FIRENEGRIT_BOOTS)) {

            Optional<CustomItemDefinition> def = customItemConfig.getItem(type);
            assertTrue(def.isPresent(), "no configured definition for '" + type + "'");
            assertFalse(def.get().displayName().isBlank(),
                    "configured display name for '" + type + "' must not be blank");
        }
    }

    @Test
    void vanillaCommonLootKeepsItsOwnTranslatedName() {
        // COMMON loot returns vanilla items with no custom type, so the message must
        // fall back to the item's own translated name.
        ItemStack magmaCream = new ItemStack(Items.MAGMA_CREAM);

        assertNull(LavaFishingItems.getLavaFishingItemType(magmaCream));
        assertTrue(magmaCream.getHoverName().getString().isEmpty()
                        || "Magma Cream".equals(magmaCream.getHoverName().getString()),
                "a vanilla item must keep its own name rather than a configured one");
    }
}