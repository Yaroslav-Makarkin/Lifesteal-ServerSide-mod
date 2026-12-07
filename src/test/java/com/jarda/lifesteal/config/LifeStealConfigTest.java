package com.jarda.lifesteal.config;

import com.google.gson.Gson;
import com.jarda.lifesteal.item.HeartItemUtil;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class LifeStealConfigTest {
    @TempDir
    Path tempDir;

    @Test
    void preservesUnreadableConfigBeforeRecovery() throws IOException {
        Path configFile = tempDir.resolve("lifesteal.json");
        String unreadableData = "{invalid json";
        Files.writeString(configFile, unreadableData);

        Path backup = LifeStealConfig.preserveCorruptConfig(configFile);

        assertNotEquals(configFile, backup);
        assertEquals(unreadableData, Files.readString(configFile));
        assertEquals(unreadableData, Files.readString(backup));
    }

    @Test
    void airCannotBeUsedAsHeartItem() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();

        // Manually bind components to the HEART_OF_THE_SEA holder so ItemStack creation works
        // This avoids running all data component initializers which need data pack registries (like damage_type)
        Holder.Reference<Item> heartHolder = (Holder.Reference<Item>) Items.HEART_OF_THE_SEA.builtInRegistryHolder();
        DataComponentMap commonComponents = DataComponents.COMMON_ITEM_COMPONENTS;
        heartHolder.bindComponents(commonComponents);

        LifeStealConfig config = new Gson().fromJson("{\"heartItem\":\"minecraft:air\"}", LifeStealConfig.class);

        assertEquals(Items.HEART_OF_THE_SEA, HeartItemUtil.createHeart(config, 1).getItem());
    }

    @Test
    void unknownHeartItemIdFallsBackToVanillaHeart() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Holder.Reference<Item> heartHolder = (Holder.Reference<Item>) Items.HEART_OF_THE_SEA.builtInRegistryHolder();
        heartHolder.bindComponents(DataComponents.COMMON_ITEM_COMPONENTS);

        // F-09: a syntactically valid but unregistered ID must produce a clear
        // diagnostic and use the documented fallback instead of crashing.
        LifeStealConfig config = new Gson().fromJson("{\"heartItem\":\"lifesteal:no_such_item\"}", LifeStealConfig.class);
        config.validateAndFixForTesting();

        assertEquals("lifesteal:no_such_item", config.getHeartItem(),
                "a well-formed ID must survive format validation");
        assertEquals(Items.HEART_OF_THE_SEA, HeartItemUtil.createHeart(config, 1).getItem(),
                "existence is resolved at use time with a documented fallback");
    }

    @Test
    void malformedHeartItemIdIsRejectedAtConfigLoad() {
        // Format validation happens at load, before the registry is consulted.
        LifeStealConfig config = new Gson().fromJson("{\"heartItem\":\"not-an-id\"}", LifeStealConfig.class);
        config.setConfigPathForTesting(tempDir.resolve("lifesteal.json"));
        config.validateAndFixForTesting();

        assertEquals("minecraft:heart_of_the_sea", config.getHeartItem());
    }

    @Test
    void deliveredRewardIdCanBeReconciledWithoutDuplicatingIt() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Holder.Reference<Item> heartHolder = (Holder.Reference<Item>) Items.HEART_OF_THE_SEA.builtInRegistryHolder();
        heartHolder.bindComponents(DataComponents.COMMON_ITEM_COMPONENTS);
        LifeStealConfig config = new Gson().fromJson("{}", LifeStealConfig.class);
        UUID rewardId = UUID.randomUUID();

        var stack = HeartItemUtil.createHeart(config, 2, rewardId);

        assertEquals(true, HeartItemUtil.isHeartReward(stack, rewardId));
        assertEquals(false, HeartItemUtil.isHeartReward(stack, UUID.randomUUID()));
        assertNotNull(HeartItemUtil.getHeartItemId(HeartItemUtil.createHeart(config, 1)));
    }
}
