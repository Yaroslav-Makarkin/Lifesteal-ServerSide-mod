package com.jarda.lifesteal.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.jarda.lifesteal.LifeSteal;
import com.jarda.lifesteal.config.CustomItemConfig;
import com.jarda.lifesteal.config.LifeStealConfig;
import com.jarda.lifesteal.event.FireNegritAbilities;
import com.jarda.lifesteal.item.LavaFishingItems;

import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.Holder;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;

/**
 * Persistence of the Magma Shield cooldown: the cooldown end epoch is stored in the existing
 * player data record, survives serialization (a fresh manager reads it back from disk) and a
 * restart, and an expired cooldown is dropped instead of re-applied.
 */
class FireNegritCooldownPersistenceTest {

    @TempDir
    Path tempDir;

    private Path dataFile;

    private static LifeStealConfig newConfig() throws Exception {
        Constructor<LifeStealConfig> constructor = LifeStealConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        return constructor.newInstance();
    }

    @BeforeEach
    void setUp() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        bindItems();
        LifeStealConfig config = newConfig();
        dataFile = tempDir.resolve("lifesteal").resolve("lifesteal_playerdata.json");
        setLifeStealManager(new PlayerDataManager(config, dataFile));

        Constructor<CustomItemConfig> constructor = CustomItemConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        CustomItemConfig customItemConfig = constructor.newInstance();
        java.lang.reflect.Method generateDefaults = CustomItemConfig.class.getDeclaredMethod("generateDefaults");
        generateDefaults.setAccessible(true);
        generateDefaults.invoke(customItemConfig);
        Field field = LifeSteal.class.getDeclaredField("customItemConfig");
        field.setAccessible(true);
        field.set(null, customItemConfig);

        FireNegritAbilities.handleRemove(lavaPlayer());
    }

    private static void bindItems() {
        DataComponentMap commonComponents = DataComponents.COMMON_ITEM_COMPONENTS;
        for (Item item : List.of(net.minecraft.world.item.Items.NETHERITE_HELMET,
                net.minecraft.world.item.Items.NETHERITE_CHESTPLATE,
                net.minecraft.world.item.Items.NETHERITE_LEGGINGS,
                net.minecraft.world.item.Items.NETHERITE_BOOTS)) {
            Holder.Reference<Item> holder = (Holder.Reference<Item>) item.builtInRegistryHolder();
            if (holder != null) {
                holder.bindComponents(commonComponents);
            }
        }
    }

    private static void setLifeStealManager(PlayerDataManager manager) throws Exception {
        Field field = LifeSteal.class.getDeclaredField("playerDataManager");
        field.setAccessible(true);
        field.set(null, manager);
    }

    private static ServerPlayer lavaPlayer() {
        ServerPlayer player = mock(ServerPlayer.class);
        UUID id = UUID.randomUUID();
        when(player.getUUID()).thenReturn(id);
        when(player.getItemBySlot(EquipmentSlot.HEAD)).thenReturn(LavaFishingItems.createFireNegritHelmet());
        when(player.getItemBySlot(EquipmentSlot.CHEST)).thenReturn(LavaFishingItems.createFireNegritChestplate());
        when(player.getItemBySlot(EquipmentSlot.LEGS)).thenReturn(LavaFishingItems.createFireNegritLeggings());
        when(player.getItemBySlot(EquipmentSlot.FEET)).thenReturn(LavaFishingItems.createFireNegritBoots());
        ServerLevel level = mock(ServerLevel.class);
        when(player.level()).thenReturn(level);
        return player;
    }

    @Test
    void activationWritesTheCooldownIntoThePlayerRecord() {
        UUID id = UUID.randomUUID();
        PlayerDataManager manager = LifeSteal.getPlayerDataManager();
        manager.getOrCreate(id, "Tester");

        ServerPlayer player = lavaPlayer();
        when(player.getUUID()).thenReturn(id);
        assertTrue(FireNegritAbilities.tryActivate(player), "the shield activates with the full set");
        assertTrue(FireNegritAbilities.isCoolingDown(player));

        long persisted = manager.getMagmaShieldCooldownUntil(id);
        assertTrue(persisted > System.currentTimeMillis(), "the end is persisted as epoch millis");
    }

    @Test
    void cooldownSurvivesSerializationAndARestart() throws Exception {
        UUID id = UUID.randomUUID();
        PlayerDataManager first = LifeSteal.getPlayerDataManager();
        first.getOrCreate(id, "Tester");
        long future = System.currentTimeMillis() + 60_000L;
        first.setMagmaShieldCooldownUntil(id, future);

        LifeStealConfig config = newConfig();
        PlayerDataManager restarted = new PlayerDataManager(config, dataFile);
        restarted.load();
        assertEquals(future, restarted.getMagmaShieldCooldownUntil(id),
                "a fresh server process reads the cooldown back");

        FireNegritAbilities.restoreCooldown(id);
        ServerPlayer joining = lavaPlayer();
        when(joining.getUUID()).thenReturn(id);
        assertTrue(FireNegritAbilities.isCoolingDown(joining), "the joining player is still cooling down");
    }

    @Test
    void anExpiredCooldownIsDroppedOnJoin() {
        UUID id = UUID.randomUUID();
        PlayerDataManager manager = LifeSteal.getPlayerDataManager();
        manager.getOrCreate(id, "Tester");
        manager.setMagmaShieldCooldownUntil(id, System.currentTimeMillis() - 5_000L);

        FireNegritAbilities.restoreCooldown(id);
        ServerPlayer joining = lavaPlayer();
        when(joining.getUUID()).thenReturn(id);
        assertFalse(FireNegritAbilities.isCoolingDown(joining), "an expired cooldown must not keep blocking");
        assertEquals(0L, manager.getMagmaShieldCooldownUntil(id), "the stale record is cleared");
    }
}