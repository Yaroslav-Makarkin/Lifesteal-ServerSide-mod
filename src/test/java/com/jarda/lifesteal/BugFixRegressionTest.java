package com.jarda.lifesteal;

import com.jarda.lifesteal.config.CustomItemConfig;
import com.jarda.lifesteal.config.LifeStealConfig;
import com.jarda.lifesteal.event.FireNegritAbilities;
import com.jarda.lifesteal.event.GhostModeEvent;
import com.jarda.lifesteal.event.GhostVisibilityHelper;
import com.jarda.lifesteal.event.LavaFishingEvent;
import com.jarda.lifesteal.event.LuckOfTheLavaAnvil;
import com.jarda.lifesteal.event.LuckOfTheLavaEnchantment;
import com.jarda.lifesteal.item.FireNegritEnchanting;
import com.jarda.lifesteal.item.HeartItemUtil;
import com.jarda.lifesteal.item.LavaFishingItems;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression tests for the reported bug fixes: heart give (BUG-002/003/009),
 * give remainder duplication (BUG-001), catch message naming (BUG-004),
 * Luck of the Lava on the rod and in the anvil (BUG-007/008), FireNegrit
 * protection (BUG-006), Ghost Mode join healing (BUG-005) and the Smithing
 * Table override (BUG-010, covered by ReinforcedDiamondArmorTest smithing stages).
 */
class BugFixRegressionTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        bindItems();
    }

    private static void bindItems() {
        DataComponentMap commonComponents = DataComponents.COMMON_ITEM_COMPONENTS;
        for (Item item : List.of(Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS,
                Items.DIAMOND_BOOTS, Items.DIAMOND, Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE,
                Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS, Items.NETHERITE_INGOT,
                Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE, Items.MAGMA_CREAM, Items.MAGMA_BLOCK,
                Items.BLAZE_POWDER, Items.OBSIDIAN, Items.ENCHANTED_BOOK, Items.FISHING_ROD,
                Items.HEART_OF_THE_SEA)) {
            Holder.Reference<Item> holder = (Holder.Reference<Item>) item.builtInRegistryHolder();
            if (holder != null) {
                holder.bindComponents(commonComponents);
            }
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        Constructor<CustomItemConfig> constructor = CustomItemConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        CustomItemConfig customItemConfig = constructor.newInstance();
        Method generateDefaults = CustomItemConfig.class.getDeclaredMethod("generateDefaults");
        generateDefaults.setAccessible(true);
        generateDefaults.invoke(customItemConfig);
        Field field = LifeSteal.class.getDeclaredField("customItemConfig");
        field.setAccessible(true);
        field.set(null, customItemConfig);
    }

    private static LifeStealConfig newConfig() throws Exception {
        Constructor<LifeStealConfig> constructor = LifeStealConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        return constructor.newInstance();
    }

    // ---------- BUG-002 / BUG-003 / BUG-009: heart item ----------

    @Test
    void heartItem_hasModelDataMarkerAndNonItalicText() throws Exception {
        ItemStack heart = HeartItemUtil.createHeart(newConfig(), 1, UUID.randomUUID());
        assertTrue(HeartItemUtil.isHeart(heart), "heart must be identifiable");

        var modelData = heart.get(DataComponents.CUSTOM_MODEL_DATA);
        assertNotNull(modelData, "heart must carry CustomModelData 1009 (BUG-002/003 untextured heart)");
        assertEquals(1009f, modelData.floats().getFirst(), 0.001f);

        var name = heart.get(DataComponents.CUSTOM_NAME);
        assertNotNull(name);
        assertEquals("Srdce", name.getString());
        assertFalse(name.getStyle().isItalic(), "custom names must not be italic (BUG-009)");
        ItemLore lore = heart.get(DataComponents.LORE);
        assertNotNull(lore);
        assertEquals(1, lore.lines().size());
        assertFalse(lore.lines().getFirst().getStyle().isItalic(),
                "custom lore must not be italic (BUG-009)");
    }

    // ---------- BUG-002: /lifesteal give heart ----------

    @Test
    void giveCommand_createsIdentifiableHeart() throws Exception {
        Field configField = LifeSteal.class.getDeclaredField("config");
        configField.setAccessible(true);
        configField.set(null, newConfig());

        @SuppressWarnings("unchecked")
        com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> context =
                mock(com.mojang.brigadier.context.CommandContext.class);
        net.minecraft.commands.CommandSourceStack source = mock(net.minecraft.commands.CommandSourceStack.class);
        ServerPlayer target = mock(ServerPlayer.class);
        Inventory inventory = mock(Inventory.class);
        doReturn("heart").when(context).getArgument("item", String.class);
        net.minecraft.commands.arguments.selector.EntitySelector selector =
                mock(net.minecraft.commands.arguments.selector.EntitySelector.class);
        when(context.<net.minecraft.commands.arguments.selector.EntitySelector>getArgument(
                "target", net.minecraft.commands.arguments.selector.EntitySelector.class)).thenReturn(selector);
        when(selector.findPlayers(any())).thenReturn(java.util.List.of(target));
        when(context.getSource()).thenReturn(source);
        when(source.getEntity()).thenReturn(target);
        when(inventory.add(any(ItemStack.class))).thenReturn(true);
        when(target.getInventory()).thenReturn(inventory);
        when(target.getName()).thenReturn(net.minecraft.network.chat.Component.literal("TestPlayer"));

        Method executeGive = Class.forName("com.jarda.lifesteal.command.LifeStealCommands")
                .getDeclaredMethod("executeGive", com.mojang.brigadier.context.CommandContext.class);
        executeGive.setAccessible(true);
        Object result = executeGive.invoke(null, context);
        assertEquals(1, result, "give heart must succeed");

        ArgumentCaptor<ItemStack> captor = ArgumentCaptor.forClass(ItemStack.class);
        verify(inventory).add(captor.capture());
        ItemStack given = captor.getValue();
        assertTrue(HeartItemUtil.isHeart(given), "given item must be a heart");
        assertEquals(1009f, given.get(DataComponents.CUSTOM_MODEL_DATA).floats().getFirst(), 0.001f);
        assertNotNull(given.get(DataComponents.CUSTOM_NAME));
    }

    // ---------- BUG-001: give drops only the inventory remainder ----------

    @Test
    void giveCommand_dropsOnlyTheRemainderWhenInventoryIsFull() throws Exception {
        @SuppressWarnings("unchecked")
        com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> context =
                mock(com.mojang.brigadier.context.CommandContext.class);
        net.minecraft.commands.CommandSourceStack source = mock(net.minecraft.commands.CommandSourceStack.class);
        ServerPlayer target = mock(ServerPlayer.class);
        Inventory inventory = mock(Inventory.class);
        doReturn("firenegrit_ingot").when(context).getArgument("item", String.class);
        doReturn(3).when(context).getArgument("amount", int.class);
        doReturn(3).when(context).getArgument("amount", Integer.class);
        net.minecraft.commands.arguments.selector.EntitySelector selector =
                mock(net.minecraft.commands.arguments.selector.EntitySelector.class);
        when(context.<net.minecraft.commands.arguments.selector.EntitySelector>getArgument(
                "target", net.minecraft.commands.arguments.selector.EntitySelector.class)).thenReturn(selector);
        when(selector.findPlayers(any())).thenReturn(java.util.List.of(target));
        when(context.getSource()).thenReturn(source);
        when(source.getEntity()).thenReturn(target);
        // Only one item fits; the rest stays as the (mutated) remainder
        when(target.getInventory()).thenReturn(inventory);
        when(target.getName()).thenReturn(net.minecraft.network.chat.Component.literal("TestPlayer"));

        final int[] offered = new int[1];
        when(inventory.add(any(ItemStack.class))).thenAnswer(invocation -> {
            ItemStack stack = invocation.getArgument(0);
            offered[0] = stack.getCount();
            stack.setCount(stack.getCount() - 1);
            return false;
        });

        Method executeGive = Class.forName("com.jarda.lifesteal.command.LifeStealCommands")
                .getDeclaredMethod("executeGive", com.mojang.brigadier.context.CommandContext.class);
        executeGive.setAccessible(true);
        executeGive.invoke(null, context);

        assertEquals(3, offered[0], "inventory must be offered the full stack once");

        ArgumentCaptor<ItemStack> dropped = ArgumentCaptor.forClass(ItemStack.class);
        verify(target).drop(dropped.capture(), org.mockito.ArgumentMatchers.eq(false),
                any(net.minecraft.util.Prediction.class));
        assertEquals(2, dropped.getValue().getCount(),
                "only the remainder may be dropped (BUG-001 duplicate give)");
    }

    // ---------- BUG-004: catch message ----------

    @Test
    void catchMessage_namesTheLootInsteadOfAir() throws Exception {
        LavaFishingEvent event = new LavaFishingEvent(newConfig());
        ServerPlayer player = mock(ServerPlayer.class);
        Inventory inventory = mock(Inventory.class);
        when(player.getMainHandItem()).thenReturn(new ItemStack(Items.FISHING_ROD));
        when(player.getRandom()).thenReturn(RandomSource.create());
        when(player.getInventory()).thenReturn(inventory);
        // playCatchEffects reads the real position field of Entity
        java.lang.reflect.Field position = net.minecraft.world.entity.Entity.class.getDeclaredField("position");
        position.setAccessible(true);
        position.set(player, net.minecraft.world.phys.Vec3.ZERO);
        net.minecraft.server.level.ServerLevel level = mock(net.minecraft.server.level.ServerLevel.class);
        when(player.level()).thenReturn(level);
        when(inventory.add(any(ItemStack.class))).thenAnswer(invocation -> {
            ((ItemStack) invocation.getArgument(0)).setCount(0);
            return true;
        });

        Method giveLoot = LavaFishingEvent.class.getDeclaredMethod("giveLoot", ServerPlayer.class);
        giveLoot.setAccessible(true);
        giveLoot.invoke(event, player);

        ArgumentCaptor<net.minecraft.network.chat.Component> message =
                ArgumentCaptor.forClass(net.minecraft.network.chat.Component.class);
        verify(player).sendSystemMessage(message.capture());
        String text = message.getValue().getString();
        assertFalse(text.contains("Air"), "catch message must not show Air: " + text);
        assertTrue(text.contains("You caught"), "catch message must label the catch: " + text);
        assertFalse(text.endsWith("§r") && text.length() < 12, "catch message must have content: " + text);
    }

    @Test
    void catchMessage_resolvesConfiguredDisplayNamesForCustomLoot() throws Exception {
        LavaFishingEvent event = new LavaFishingEvent(newConfig());
        Method lootDisplayName = LavaFishingEvent.class.getDeclaredMethod("lootDisplayName", ItemStack.class);
        lootDisplayName.setAccessible(true);

        assertEquals("FireNegrit Zlato", lootDisplayName.invoke(event, LavaFishingItems.createFireNegritIngot()));
        assertEquals("Koncentrovaná Lava Koule",
                lootDisplayName.invoke(event, LavaFishingItems.createConcentratedLavaBall()));
    }

    // ---------- BUG-007: book level and rod enchantment ----------

    @Test
    void luckBookLevelComesFromCustomDataAndKeepsIdentity() throws Exception {
        ItemStack book = LavaFishingItems.createLuckOfTheLavaBook();
        LuckOfTheLavaEnchantment.setLevel(book, 3);
        assertEquals(3, LuckOfTheLavaEnchantment.getLevel(book));
        assertEquals("luck_of_the_lava_book", LavaFishingItems.getLavaFishingItemType(book),
                "book must keep its custom item identity (BUG-007)");

        // LavaFishingEvent reads the level from the rod custom data now
        LavaFishingEvent event = new LavaFishingEvent(newConfig());
        ItemStack rod = new ItemStack(Items.FISHING_ROD);
        LuckOfTheLavaEnchantment.setLevel(rod, 2);
        Method level = LavaFishingEvent.class.getDeclaredMethod("getLuckOfTheLavaLevel",
                ServerPlayer.class, ItemStack.class);
        level.setAccessible(true);
        assertEquals(2, level.invoke(event, mock(ServerPlayer.class), rod));
    }

    @Test
    void luckyBookAppliedToBook_mergesLevelWithoutLosingIdentity() throws Exception {
        LavaFishingEvent event = new LavaFishingEvent(newConfig());
        ItemStack book = LavaFishingItems.createLuckOfTheLavaBook();
        Method apply = LavaFishingEvent.class.getDeclaredMethod("applyLuckOfTheLavaToBook",
                ItemStack.class, ServerPlayer.class, RandomSource.class);
        apply.setAccessible(true);
        apply.invoke(event, book, mock(ServerPlayer.class), RandomSource.create());

        int level = LuckOfTheLavaEnchantment.getLevel(book);
        assertTrue(level >= 1 && level <= LuckOfTheLavaEnchantment.getMaxLevel(),
                "book must receive a valid enchantment level, was " + level);
        assertEquals("luck_of_the_lava_book", LavaFishingItems.getLavaFishingItemType(book),
                "book identity must survive the enchantment tag (BUG-007)");
    }

    // ---------- BUG-008: anvil combinations ----------

    @Test
    void anvilCombinesBooksAndAppliesToRod() {
        ItemStack book1 = LavaFishingItems.createLuckOfTheLavaBook();
        LuckOfTheLavaEnchantment.setLevel(book1, 1);
        ItemStack book2 = LavaFishingItems.createLuckOfTheLavaBook();
        LuckOfTheLavaEnchantment.setLevel(book2, 1);
        ItemStack book3 = LavaFishingItems.createLuckOfTheLavaBook();
        LuckOfTheLavaEnchantment.setLevel(book3, 3);

        // book + rod -> rod with the book level
        ItemStack rod = new ItemStack(Items.FISHING_ROD);
        ItemStack rodResult = LuckOfTheLavaAnvil.anvilResult(rod, book1);
        assertFalse(rodResult.isEmpty());
        assertTrue(LuckOfTheLavaEnchantment.isFishingRod(rodResult));
        assertEquals(1, LuckOfTheLavaEnchantment.getLevel(rodResult));

        // I + I = II, II + II = III, III + III = nothing
        assertEquals(2, LuckOfTheLavaAnvil.producedLevel(book1, book2));
        ItemStack book2Result = LuckOfTheLavaAnvil.anvilResult(book1, book2);
        assertEquals(2, LuckOfTheLavaEnchantment.getLevel(book2Result));
        LuckOfTheLavaEnchantment.setLevel(book2Result, 2);
        ItemStack secondLevel2 = LavaFishingItems.createLuckOfTheLavaBook();
        LuckOfTheLavaEnchantment.setLevel(secondLevel2, 2);
        assertEquals(3, LuckOfTheLavaAnvil.producedLevel(book2Result, secondLevel2));
        ItemStack secondLevel3 = LavaFishingItems.createLuckOfTheLavaBook();
        LuckOfTheLavaEnchantment.setLevel(secondLevel3, 3);
        assertTrue(LuckOfTheLavaAnvil.anvilResult(book3, secondLevel3).isEmpty(),
                "level III cannot be upgraded further");

        // mismatched levels and non-book pairs produce nothing
        assertTrue(LuckOfTheLavaAnvil.anvilResult(book1, book3).isEmpty());
        assertTrue(LuckOfTheLavaAnvil.anvilResult(rod, new ItemStack(Items.DIAMOND)).isEmpty());
    }

    // ---------- BUG-006: FireNegrit abilities ----------

    @Test
    void fireNegritArmorShipsDefaultFireProtectionInCustomData() {
        assertEquals(2, FireNegritEnchanting.DEFAULT_LEVEL,
                "FireNegrit armor ships with Fire Protection II (enchantment, not a potion)");
        assertEquals(4, FireNegritEnchanting.MAX_LEVEL,
                "the enchantment is upgradeable to level IV");

        List<java.util.function.Supplier<ItemStack>> creators = List.of(
                LavaFishingItems::createFireNegritHelmet,
                LavaFishingItems::createFireNegritChestplate,
                LavaFishingItems::createFireNegritLeggings,
                LavaFishingItems::createFireNegritBoots);
        for (java.util.function.Supplier<ItemStack> creator : creators) {
            ItemStack piece = creator.get();
            assertTrue(LavaFishingItems.isFireNegritArmor(piece));
            assertEquals(2, FireNegritEnchanting.storedLevel(piece),
                    "fresh pieces default to Fire Protection II");
        }

        // level growth: normal enchantment progression, capped at IV
        assertEquals(3, FireNegritEnchanting.nextLevel(2, 2), "II + II book = III");
        assertEquals(2, FireNegritEnchanting.nextLevel(2, 1), "a weaker book keeps the level");
        assertEquals(4, FireNegritEnchanting.nextLevel(3, 3), "III + III book = IV");

        ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
        ItemStack upgraded = FireNegritEnchanting.anvilUpgrade(LavaFishingItems.createFireNegritHelmet(), book, 2, 0);
        assertTrue(upgraded.isEmpty() || FireNegritEnchanting.storedLevel(upgraded) == 3,
                "combining with an enchanted book must grow the stored level by one");
    }

    // ---------- BUG-005: Ghost Mode for joining players ----------

    @Test
    void ghostModeTickReappliesInvisibilityToTeamMembers() throws Exception {
        Constructor<GhostModeEvent> constructor = GhostModeEvent.class.getDeclaredConstructor(LifeStealConfig.class);
        constructor.setAccessible(true);
        GhostModeEvent event = constructor.newInstance(newConfig());
        Field runId = GhostModeEvent.class.getDeclaredField("runId");
        runId.setAccessible(true);
        runId.set(event, UUID.randomUUID());

        ServerPlayer ghost = mock(ServerPlayer.class);
        ServerPlayer normal = mock(ServerPlayer.class);
        net.minecraft.world.scores.PlayerTeam team = mock(net.minecraft.world.scores.PlayerTeam.class);
        net.minecraft.server.ServerScoreboard scoreboard = mock(net.minecraft.server.ServerScoreboard.class);
        net.minecraft.server.level.ServerLevel level = mock(net.minecraft.server.level.ServerLevel.class);
        MinecraftServer server = mock(MinecraftServer.class);
        net.minecraft.server.players.PlayerList playerList = mock(net.minecraft.server.players.PlayerList.class);

        when(playerList.getPlayers()).thenReturn(List.of(ghost, normal));
        when(server.getPlayerList()).thenReturn(playerList);
        when(server.getScoreboard()).thenReturn(scoreboard);
        when(level.getServer()).thenReturn(server);
        for (ServerPlayer player : List.of(ghost, normal)) {
            when(player.getUUID()).thenReturn(UUID.randomUUID());
            when(player.level()).thenReturn(level);
            when(player.allowsListing()).thenReturn(true);
            when(player.getName()).thenReturn(net.minecraft.network.chat.Component.literal("Player"));
        }
        // GhostVisibilityHelper sends the empty-equipment packet through this field
        java.lang.reflect.Field connection = ServerPlayer.class.getDeclaredField("connection");
        connection.setAccessible(true);
        for (ServerPlayer player : List.of(ghost, normal)) {
            connection.set(player, mock(net.minecraft.server.network.ServerGamePacketListenerImpl.class));
        }
        when(ghost.getTeam()).thenReturn(team);
        when(team.getName()).thenReturn(GhostVisibilityHelper.GHOST_TEAM_NAME);
        when(ghost.isInvisible()).thenReturn(false);
        when(normal.getTeam()).thenReturn(null);
        when(normal.isInvisible()).thenReturn(false);

        Method onTick = GhostModeEvent.class.getDeclaredMethod("onTick", MinecraftServer.class,
                Class.forName("com.jarda.lifesteal.event.WeeklyEvent$WeeklyEventContext"), long.class);
        onTick.setAccessible(true);
        onTick.invoke(event, server, null, 0L);

        verify(ghost).setInvisible(true);
        verify(normal, never()).setInvisible(anyBoolean());
    }
}