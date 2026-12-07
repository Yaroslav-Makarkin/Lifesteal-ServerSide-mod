package com.jarda.lifesteal.item;

import com.google.gson.Gson;
import com.jarda.lifesteal.config.LifeStealConfig;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeartItemTransferRulesTest {
    @BeforeAll
    static void initializeItems() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        ((Holder.Reference<Item>) Items.HEART_OF_THE_SEA.builtInRegistryHolder()).bindComponents(DataComponents.COMMON_ITEM_COMPONENTS);
        ((Holder.Reference<Item>) Items.STONE.builtInRegistryHolder()).bindComponents(DataComponents.COMMON_ITEM_COMPONENTS);
    }

    @Test
    void heartCannotEnterExternalContainersButCanMoveInsidePlayerInventory() {
        ItemStack heart = HeartItemUtil.createHeart(new Gson().fromJson("{}", LifeStealConfig.class), 1);

        assertFalse(HeartItemTransferRules.mayEnterSlot(heart, false));
        assertTrue(HeartItemTransferRules.mayEnterSlot(heart, true));
        assertTrue(HeartItemTransferRules.mayEnterSlot(new ItemStack(Items.STONE), false));
    }

    @Test
    void hopperCannotTransportHeartItemsInEitherDirectionOrPickThemUp() {
        ItemStack heart = HeartItemUtil.createHeart(new Gson().fromJson("{}", LifeStealConfig.class), 1);

        assertFalse(HeartItemTransferRules.mayEnterHopper(heart));
        assertTrue(HeartItemTransferRules.mayEnterHopper(new ItemStack(Items.STONE)));
    }
}
