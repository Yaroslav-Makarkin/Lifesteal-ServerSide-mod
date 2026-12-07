package com.jarda.lifesteal.event;

import com.jarda.lifesteal.config.LifeStealConfig;
import com.jarda.lifesteal.event.WeeklyEvent.WeeklyEventContext;
import com.jarda.lifesteal.item.FlagRushItems;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Behavioral tests for Flag Rush rules: flag transfer on PvP kill, return to
 * origin on environmental death/disconnect, integrity reconciliation (no
 * duplicates, restore exactly one flag), delivery win with exactly-once
 * payout, and restart recovery through saveState/loadState.
 */
class FlagRushEventBehaviorTest {

    private FlagRushEvent event;
    private LifeStealConfig config;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        bindItems();
    }

    private static void bindItems() {
        DataComponentMap commonComponents = DataComponents.COMMON_ITEM_COMPONENTS;
        for (Item item : new Item[]{
                Items.BANNER.pick(DyeColor.WHITE), Items.NETHERITE_SWORD, Items.DIAMOND_ORE,
                Items.HEART_OF_THE_SEA}) {
            Holder.Reference<Item> holder = (Holder.Reference<Item>) item.builtInRegistryHolder();
            if (holder != null) {
                holder.bindComponents(commonComponents);
            }
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        config = newConfig();
        event = new FlagRushEvent(config);
    }

    private static LifeStealConfig newConfig() throws Exception {
        Constructor<LifeStealConfig> constructor = LifeStealConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        return constructor.newInstance();
    }

    // ---------------------------------------------------------- test scaffolding

    /** Mutable fake inventory: {@code add} consumes everything and records offers. */
    private static final class FakeInventory {
        private final ItemStack[] slots;
        private final List<Integer> offers = new ArrayList<>();
        private final Inventory inventory = mock(Inventory.class);

        private FakeInventory(ItemStack... contents) {
            this.slots = contents;
            when(inventory.getContainerSize()).thenReturn(slots.length);
            when(inventory.getItem(org.mockito.ArgumentMatchers.anyInt()))
                    .thenAnswer(invocation -> slots[(int) invocation.getArgument(0)]);
            org.mockito.Mockito.doAnswer(invocation -> {
                slots[(int) invocation.getArgument(0)] = invocation.getArgument(1);
                return null;
            }).when(inventory).setItem(org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.any());
            when(inventory.add(org.mockito.ArgumentMatchers.any())).thenAnswer(invocation -> {
                offers.add(invocation.<ItemStack>getArgument(0).getCount());
                return true;
            });
        }

        private ItemStack get(int slot) {
            return slots[slot];
        }

        private List<Integer> offers() {
            return offers;
        }

        private Inventory handle() {
            return inventory;
        }
    }

    private static ServerPlayer player(UUID uuid, FakeInventory inventory) {
        ServerPlayer player = mock(ServerPlayer.class);
        doReturn(uuid).when(player).getUUID();
        doReturn(inventory.handle()).when(player).getInventory();
        doReturn(net.minecraft.network.chat.Component.literal("Player")).when(player).getName();
        doReturn(false).when(player).hasDisconnected();
        seedContainerMenu(player);
        return player;
    }

    /** {@code removeFlagsFromPlayer} refreshes the open container; give it one. */
    private static void seedContainerMenu(ServerPlayer player) {
        try {
            java.lang.reflect.Field containerMenu = net.minecraft.world.entity.player.Player.class
                    .getDeclaredField("containerMenu");
            containerMenu.setAccessible(true);
            containerMenu.set(player, mock(net.minecraft.world.inventory.AbstractContainerMenu.class));
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("cannot seed the container menu", ex);
        }
    }

    private static MinecraftServer server(List<ServerPlayer> players, ServerLevel level, List<ItemEntity> entities) {
        MinecraftServer server = mock(MinecraftServer.class);
        net.minecraft.server.players.PlayerList playerList = mock(net.minecraft.server.players.PlayerList.class);
        when(playerList.getPlayers()).thenReturn(players);
        for (ServerPlayer player : players) {
            when(playerList.getPlayer(player.getUUID())).thenReturn(player);
        }
        when(server.getPlayerList()).thenReturn(playerList);
        // MinecraftServer.overworld() and getAllLevels() do not see stubs the same
        // way: seed the level map the real methods read and mirror getAllLevels.
        seedLevel(server, net.minecraft.world.level.Level.OVERWORLD, level);
        if (entities != null && level != null) {
            when(level.getAllEntities()).thenReturn(new ArrayList<>(entities));
        }
        return server;
    }

    /** Puts (or replaces) a level in the server's level map. */
    private static void seedLevel(MinecraftServer server, net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level> key,
                                  ServerLevel level) {
        try {
            java.lang.reflect.Field levels = MinecraftServer.class.getDeclaredField("levels");
            levels.setAccessible(true);
            @SuppressWarnings("unchecked")
            java.util.Map<net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level>, ServerLevel> map =
                    (java.util.Map<net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level>, ServerLevel>) levels.get(server);
            java.util.Map<net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level>, ServerLevel> merged =
                    new java.util.HashMap<>(map == null ? java.util.Map.of() : map);
            if (level != null) {
                merged.put(key, level);
            }
            levels.set(server, merged);
            when(server.getAllLevels()).thenAnswer(invocation -> new ArrayList<>(merged.values()));
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException("cannot seed the levels", ex);
        }
    }

    private static ServerLevel level() {
        ServerLevel level = mock(ServerLevel.class);
        when(level.addFreshEntity(any())).thenReturn(true);
        when(level.getHeight(any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(64);
        when(level.getServer()).thenReturn(null);
        return level;
    }

    /** Puts the event into a running round with the given origin/target. */
    private void startEvent(MinecraftServer server, WeeklyEventContext context, BlockPos origin, BlockPos target) {
        try {
            java.lang.reflect.Field runId = FlagRushEvent.class.getDeclaredField("runId");
            runId.setAccessible(true);
            runId.set(event, UUID.randomUUID());
            java.lang.reflect.Field originField = FlagRushEvent.class.getDeclaredField("origin");
            originField.setAccessible(true);
            originField.set(event, origin);
            java.lang.reflect.Field targetField = FlagRushEvent.class.getDeclaredField("target");
            targetField.setAccessible(true);
            targetField.set(event, target);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
        assertNotNull(context);
        assertNotNull(server);
    }

    // ---------------------------------------------------------- PvP / environment / leave

    @Test
    @DisplayName("A PvP kill of the carrier transfers the flag to the killer")
    void pvpKillTransfersFlagToTheKiller() throws Exception {
        BlockPos origin = new BlockPos(0, 64, 0);
        BlockPos target = new BlockPos(1401, 64, 0);
        java.lang.reflect.Field carrier = FlagRushEvent.class.getDeclaredField("carrier");
        carrier.setAccessible(true);
        java.lang.reflect.Field state = FlagRushEvent.class.getDeclaredField("state");
        state.setAccessible(true);
        UUID victimId = UUID.randomUUID();
        UUID killerId = UUID.randomUUID();
        carrier.set(event, victimId);
        state.set(event, FlagRushEvent.State.CARRIED);

        ServerPlayer victim = player(victimId, new FakeInventory(FlagRushItems.createFlag(config)));
        FakeInventory killerInv = new FakeInventory(ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY);
        ServerPlayer killer = player(killerId, killerInv);
        ItemEntity droppedFlag = mock(ItemEntity.class);
        doReturn(FlagRushItems.createFlag(config)).when(droppedFlag).getItem();
        ServerLevel level = level();
        MinecraftServer server = server(List.of(victim, killer), level, List.of(droppedFlag));
        startEvent(server, context(), origin, target);

        event.handleCarrierDeath(victim, killer, server);
        event.reconcile(server);

        assertEquals(FlagRushEvent.State.CARRIED, event.currentState());
        assertEquals(killerId, event.currentCarrier());
        // Regression: the dropped flag must survive the tick until the killer picks it up.
        verify(droppedFlag, never()).discard();

        // The killer picks the flag up: they are now the carrier and no ground flag remains.
        killerInv.handle().setItem(0, FlagRushItems.createFlag(config));
        when(level.getAllEntities()).thenReturn(new ArrayList<>());
        event.reconcile(server);

        assertEquals(FlagRushEvent.State.CARRIED, event.currentState());
        assertEquals(killerId, event.currentCarrier());
    }

    @Test
    @DisplayName("An environmental death returns the flag to origin")
    void environmentalDeathReturnsFlagToOrigin() throws Exception {
        BlockPos origin = new BlockPos(0, 64, 0);
        BlockPos target = new BlockPos(1401, 64, 0);
        java.lang.reflect.Field carrier = FlagRushEvent.class.getDeclaredField("carrier");
        carrier.setAccessible(true);
        java.lang.reflect.Field state = FlagRushEvent.class.getDeclaredField("state");
        state.setAccessible(true);
        UUID victimId = UUID.randomUUID();
        carrier.set(event, victimId);
        state.set(event, FlagRushEvent.State.CARRIED);

        ServerPlayer victim = player(victimId, new FakeInventory(FlagRushItems.createFlag(config)));
        ItemEntity droppedFlag = mock(ItemEntity.class);
        doReturn(FlagRushItems.createFlag(config)).when(droppedFlag).getItem();
        ServerLevel level = level();
        MinecraftServer server = server(List.of(victim), level, List.of(droppedFlag));
        startEvent(server, context(), origin, target);

        event.handleCarrierDeath(victim, null, server);

        assertEquals(FlagRushEvent.State.AT_ORIGIN, event.currentState());
        assertNull(event.currentCarrier());
        // Regression: the death drop must not be adopted as the origin flag.
        verify(droppedFlag).discard();
        verify(level).addFreshEntity(org.mockito.ArgumentMatchers.any(Entity.class));
    }

    @Test
    @DisplayName("A stray ground flag in another dimension does not duplicate the origin flag")
    void strayGroundFlagInAnotherDimensionIsDiscarded() throws Exception {
        BlockPos origin = new BlockPos(0, 64, 0);
        BlockPos target = new BlockPos(1401, 64, 0);
        java.lang.reflect.Field state = FlagRushEvent.class.getDeclaredField("state");
        state.setAccessible(true);
        state.set(event, FlagRushEvent.State.AT_ORIGIN);

        ItemEntity originFlag = mock(ItemEntity.class);
        doReturn(FlagRushItems.createFlag(config)).when(originFlag).getItem();
        ItemEntity netherFlag = mock(ItemEntity.class);
        doReturn(FlagRushItems.createFlag(config)).when(netherFlag).getItem();
        ServerLevel level = level();
        MinecraftServer server = server(List.of(), level, List.of(originFlag));
        // A second level (e.g. the Nether) holding a flag entity.
        seedLevel(server, net.minecraft.world.level.Level.NETHER, netherLevel(List.of(netherFlag)));
        startEvent(server, context(), origin, target);

        event.reconcile(server);

        // Exactly one flag must survive; the map iteration order decides which,
        // so assert the invariant ("never multiple valid flags"), not the survivor.
        int discarded = discards(originFlag) + discards(netherFlag);
        assertEquals(1, discarded, "exactly one of the two ground flags must be discarded");
        verify(level, never()).addFreshEntity(any());
    }

    /**
     * Counts {@code discard()} calls on a mock. {@code Entity.discard()} executes the
     * real (final) method under the subclass mock maker, so what actually gets
     * recorded is the inner {@code remove(RemovalReason)} call.
     */
    private static int discards(ItemEntity flag) {
        int count = 0;
        for (org.mockito.invocation.Invocation invocation : Mockito.mockingDetails(flag).getInvocations()) {
            String name = invocation.getMethod().getName();
            boolean isDiscard = "discard".equals(name) && invocation.getArguments().length == 0;
            boolean isRemove = "remove".equals(name)
                    && invocation.getArguments().length == 1
                    && invocation.getArguments()[0] instanceof net.minecraft.world.entity.Entity.RemovalReason;
            if (isDiscard || isRemove) {
                count++;
            }
        }
        return count;
    }

    /** A second dimension (e.g. the Nether) holding a flag entity. */
    private static net.minecraft.server.level.ServerLevel netherLevel(List<ItemEntity> entities) {
        ServerLevel level = mock(ServerLevel.class);
        when(level.getAllEntities()).thenReturn(new ArrayList<>(entities));
        return level;
    }

    @Test
    @DisplayName("A self-inflicted death returns the flag to origin")
    void selfInflictedDeathReturnsFlagToOrigin() throws Exception {
        java.lang.reflect.Field carrier = FlagRushEvent.class.getDeclaredField("carrier");
        carrier.setAccessible(true);
        UUID victimId = UUID.randomUUID();
        carrier.set(event, victimId);

        ServerPlayer victim = player(victimId, new FakeInventory(FlagRushItems.createFlag(config)));
        MinecraftServer server = server(List.of(victim), level(), List.of());
        startEvent(server, context(), new BlockPos(0, 64, 0), new BlockPos(1401, 64, 0));
        event.handleCarrierDeath(victim, victim, server);

        assertEquals(FlagRushEvent.State.AT_ORIGIN, event.currentState());
        assertNull(event.currentCarrier());
    }

    @Test
    @DisplayName("A disconnect of the carrier returns the flag to origin")
    void disconnectOfTheCarrierReturnsFlagToOrigin() throws Exception {
        BlockPos origin = new BlockPos(0, 64, 0);
        BlockPos target = new BlockPos(1401, 64, 0);
        java.lang.reflect.Field carrier = FlagRushEvent.class.getDeclaredField("carrier");
        carrier.setAccessible(true);
        java.lang.reflect.Field state = FlagRushEvent.class.getDeclaredField("state");
        state.setAccessible(true);
        UUID playerId = UUID.randomUUID();
        carrier.set(event, playerId);
        state.set(event, FlagRushEvent.State.CARRIED);

        FakeInventory inventory = new FakeInventory(FlagRushItems.createFlag(config), ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY);
        ServerPlayer player = player(playerId, inventory);
        ServerLevel level = level();
        MinecraftServer server = server(List.of(player), level, List.of());
        startEvent(server, context(), origin, target);

        event.handleCarrierDisconnect(player, server);

        assertEquals(FlagRushEvent.State.AT_ORIGIN, event.currentState());
        assertNull(event.currentCarrier());
        // Regression: the flag must not stay in the offline inventory, or the
        // reconnecting player is adopted as the carrier again.
        assertFalse(FlagRushItems.isFlag(inventory.get(0)), "the flag must leave the inventory");
        verify(level).addFreshEntity(org.mockito.ArgumentMatchers.any(Entity.class));
    }

    @Test
    @DisplayName("A reconnect of a former carrier does not create another flag")
    void reconnectOfAFormerCarrierCreatesNoFlag() throws Exception {
        BlockPos origin = new BlockPos(0, 64, 0);
        BlockPos target = new BlockPos(1401, 64, 0);
        java.lang.reflect.Field carrier = FlagRushEvent.class.getDeclaredField("carrier");
        carrier.setAccessible(true);
        java.lang.reflect.Field state = FlagRushEvent.class.getDeclaredField("state");
        state.setAccessible(true);
        UUID playerId = UUID.randomUUID();
        carrier.set(event, playerId);
        state.set(event, FlagRushEvent.State.CARRIED);

        ItemEntity originFlag = mock(ItemEntity.class);
        doReturn(FlagRushItems.createFlag(config)).when(originFlag).getItem();
        FakeInventory inventory = new FakeInventory(FlagRushItems.createFlag(config), ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY);
        ServerLevel level = level();
        MinecraftServer server = server(List.of(player(playerId, inventory)), level, List.of(originFlag));
        startEvent(server, context(), origin, target);

        // The carrier left while the flag was already restored at the origin.
        state.set(event, FlagRushEvent.State.AT_ORIGIN);
        carrier.set(event, null);

        event.reconcile(server);

        // The still-in-inventory flag of the returning player is a duplicate.
        assertFalse(FlagRushItems.isFlag(inventory.get(0)), "the duplicate flag must be removed");
        verify(level, never()).addFreshEntity(any());
    }

    @Test
    @DisplayName("A disconnect of another player changes nothing")
    void disconnectOfAnotherPlayerChangesNothing() throws Exception {
        java.lang.reflect.Field carrier = FlagRushEvent.class.getDeclaredField("carrier");
        carrier.setAccessible(true);
        UUID carrierId = UUID.randomUUID();
        carrier.set(event, carrierId);

        event.handleCarrierDisconnect(player(UUID.randomUUID(), new FakeInventory(ItemStack.EMPTY)), server(List.of(), level(), List.of()));

        assertEquals(carrierId, event.currentCarrier());
    }

    // ---------------------------------------------------------- start guard

    @Test
    @DisplayName("Flag Rush refuses to start without participants (no bogus round is created)")
    void refusesToStartWithoutParticipants() throws Exception {
        MinecraftServer empty = server(List.of(), level(), List.of());
        assertFalse(event.canStart(empty, context()),
                "the origin is derived from live participants, so an empty server must refuse");

        MinecraftServer withPlayer = server(List.of(player(UUID.randomUUID(), new FakeInventory(ItemStack.EMPTY))), level(), List.of());
        assertTrue(event.canStart(withPlayer, context()),
                "one online participant is enough for a balanced origin");
    }

    // ---------------------------------------------------------- integrity / reconcile

    @Test
    @DisplayName("A duplicate flag in another player's inventory is destroyed")
    void duplicateFlagInAnotherInventoryIsDestroyed() throws Exception {
        BlockPos origin = new BlockPos(0, 64, 0);
        BlockPos target = new BlockPos(1401, 64, 0);
        java.lang.reflect.Field carrier = FlagRushEvent.class.getDeclaredField("carrier");
        carrier.setAccessible(true);
        UUID carrierId = UUID.randomUUID();
        UUID otherId = UUID.randomUUID();
        carrier.set(event, carrierId);

        FakeInventory carrierInv = new FakeInventory(FlagRushItems.createFlag(config));
        FakeInventory otherInv = new FakeInventory(FlagRushItems.createFlag(config));
        ServerPlayer carrierPlayer = player(carrierId, carrierInv);
        ServerPlayer other = player(otherId, otherInv);
        List<ServerPlayer> players = List.of(carrierPlayer, other);

        MinecraftServer server = server(players, level(), List.of());
        startEvent(server, context(), origin, target);
        java.lang.reflect.Field state = FlagRushEvent.class.getDeclaredField("state");
        state.setAccessible(true);
        state.set(event, FlagRushEvent.State.CARRIED);

        event.reconcile(server);

        for (int slot = 0; slot < otherInv.slots.length; slot++) {
            assertFalse(FlagRushItems.isFlag(otherInv.get(slot)),
                    "the duplicate flag must be removed");
        }
        assertEquals(FlagRushEvent.State.CARRIED, event.currentState());
        assertEquals(carrierId, event.currentCarrier());
    }

    @Test
    @DisplayName("A missing flag is restored at the origin")
    void missingFlagIsRestoredAtOrigin() throws Exception {
        BlockPos origin = new BlockPos(0, 64, 0);
        BlockPos target = new BlockPos(1401, 64, 0);
        java.lang.reflect.Field state = FlagRushEvent.class.getDeclaredField("state");
        state.setAccessible(true);
        state.set(event, FlagRushEvent.State.AT_ORIGIN);

        ServerLevel level = level();
        MinecraftServer server = server(List.of(), level, List.of());
        startEvent(server, context(), origin, target);

        event.reconcile(server);

        ArgumentCaptor<Entity> captor = ArgumentCaptor.forClass(Entity.class);
        verify(level).addFreshEntity(captor.capture());
        assertTrue(captor.getValue() instanceof ItemEntity, "exactly one flag entity must be spawned");
        assertEquals(FlagRushEvent.State.AT_ORIGIN, event.currentState());
    }

    @Test
    @DisplayName("A carrier who lost the flag returns it to origin and it is restored")
    void carrierWhoLostTheFlagReturnsItToOrigin() throws Exception {
        BlockPos origin = new BlockPos(0, 64, 0);
        BlockPos target = new BlockPos(1401, 64, 0);
        java.lang.reflect.Field carrier = FlagRushEvent.class.getDeclaredField("carrier");
        carrier.setAccessible(true);
        UUID carrierId = UUID.randomUUID();
        carrier.set(event, carrierId);
        java.lang.reflect.Field state = FlagRushEvent.class.getDeclaredField("state");
        state.setAccessible(true);
        state.set(event, FlagRushEvent.State.CARRIED);

        ServerLevel level = level();
        FakeInventory empty = new FakeInventory(ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY);
        MinecraftServer server = server(List.of(player(carrierId, empty)), level, List.of());
        startEvent(server, context(), origin, target);

        event.reconcile(server);

        assertEquals(FlagRushEvent.State.AT_ORIGIN, event.currentState());
        assertNull(event.currentCarrier());
        ArgumentCaptor<Entity> captor = ArgumentCaptor.forClass(Entity.class);
        verify(level).addFreshEntity(captor.capture());
        assertTrue(captor.getValue() instanceof ItemEntity);
    }

    @Test
    @DisplayName("A ground flag while someone carries it is treated as a duplicate")
    void groundFlagWhileCarriedIsADuplicate() throws Exception {
        BlockPos origin = new BlockPos(0, 64, 0);
        BlockPos target = new BlockPos(1401, 64, 0);
        java.lang.reflect.Field carrier = FlagRushEvent.class.getDeclaredField("carrier");
        carrier.setAccessible(true);
        UUID carrierId = UUID.randomUUID();
        carrier.set(event, carrierId);
        java.lang.reflect.Field state = FlagRushEvent.class.getDeclaredField("state");
        state.setAccessible(true);
        state.set(event, FlagRushEvent.State.CARRIED);

        FakeInventory carrierInv = new FakeInventory(FlagRushItems.createFlag(config));
        ItemEntity groundFlag = mock(ItemEntity.class);
        doReturn(FlagRushItems.createFlag(config)).when(groundFlag).getItem();
        ServerLevel level = level();
        MinecraftServer server = server(List.of(player(carrierId, carrierInv)), level, List.of(groundFlag));
        startEvent(server, context(), origin, target);

        event.reconcile(server);

        verify(groundFlag).discard();
        verify(level, never()).addFreshEntity(any());
    }

    // ---------------------------------------------------------- delivery / payout

    @Test
    @DisplayName("Delivering the flag inside the target area wins and pays exactly once")
    void deliveryWinsAndPaysExactlyOnce() throws Exception {
        BlockPos origin = new BlockPos(0, 64, 0);
        BlockPos target = new BlockPos(1401, 64, 1);
        java.lang.reflect.Field carrier = FlagRushEvent.class.getDeclaredField("carrier");
        carrier.setAccessible(true);
        UUID carrierId = UUID.randomUUID();
        carrier.set(event, carrierId);
        java.lang.reflect.Field state = FlagRushEvent.class.getDeclaredField("state");
        state.setAccessible(true);
        state.set(event, FlagRushEvent.State.CARRIED);

        FakeInventory inventory = new FakeInventory(FlagRushItems.createFlag(config), ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY);
        ServerPlayer player = player(carrierId, inventory);
        doReturn(new Vec3(target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5)).when(player).position();
        // The vanilla enchantment lookup must degrade to "nothing found".
        @SuppressWarnings("unchecked")
        net.minecraft.core.Registry registry = mock(net.minecraft.core.Registry.class);
        when(registry.get(org.mockito.ArgumentMatchers.<net.minecraft.resources.ResourceKey<?>>any()))
                .thenReturn(Optional.empty());
        net.minecraft.core.RegistryAccess access = mock(net.minecraft.core.RegistryAccess.class);
        doReturn(registry).when(access).lookupOrThrow(org.mockito.ArgumentMatchers.any());
        doReturn(access).when(player).registryAccess();

        ServerLevel level = level();
        MinecraftServer server = server(List.of(player), level, List.of());
        startEvent(server, context(), origin, target);

        event.onTick(server, context(), 0L);

        assertEquals(carrierId, event.winnerId(), "the carrier is the winner");
        assertTrue(event.hasPaidOut(), "exactly one payout was made");
        assertEquals(FlagRushEvent.State.AT_ORIGIN, event.currentState());
        // Regression: the delivered flag must not stay in the winner's inventory.
        assertFalse(FlagRushItems.isFlag(inventory.get(0)), "the delivered flag must be consumed");
        // heart + 2 diamond ore + champion sword
        List<Integer> offers = inventory.offers();
        assertEquals(3, offers.size(), "exactly three reward stacks were delivered: " + offers);
        assertTrue(offers.contains(1) && offers.contains(2),
                "rewards must be 1 heart, 2 diamond ore and 1 sword: " + offers);

        // A second tick after delivery must not pay again.
        int offersAfterWin = inventory.offers().size();
        event.onTick(server, context(), 1L);
        assertEquals(offersAfterWin, inventory.offers().size(),
                "no reward may be paid twice");
    }

    @Test
    @DisplayName("A player outside the target area does not win")
    void playerOutsideTargetDoesNotWin() throws Exception {
        BlockPos origin = new BlockPos(0, 64, 0);
        BlockPos target = new BlockPos(5000, 64, 5000);
        java.lang.reflect.Field carrier = FlagRushEvent.class.getDeclaredField("carrier");
        carrier.setAccessible(true);
        UUID carrierId = UUID.randomUUID();
        carrier.set(event, carrierId);
        java.lang.reflect.Field state = FlagRushEvent.class.getDeclaredField("state");
        state.setAccessible(true);
        state.set(event, FlagRushEvent.State.CARRIED);

        FakeInventory inventory = new FakeInventory(FlagRushItems.createFlag(config));
        ServerPlayer player = player(carrierId, inventory);
        doReturn(new Vec3(0.5, 64.5, 0.5)).when(player).position();
        ServerLevel level = level();
        MinecraftServer server = server(List.of(player), level, List.of());
        startEvent(server, context(), origin, target);

        event.onTick(server, context(), 0L);

        assertNull(event.winnerId());
        assertFalse(FlagRushItems.isChampionSword(ItemStack.EMPTY));
        assertTrue(inventory.offers().isEmpty(), "no payout may be handed out");
    }

    @Test
    @DisplayName("Delivery is impossible without the flag in hand")
    void deliveryRequiresTheFlag() throws Exception {
        BlockPos origin = new BlockPos(0, 64, 0);
        BlockPos target = new BlockPos(1401, 64, 1);
        java.lang.reflect.Field carrier = FlagRushEvent.class.getDeclaredField("carrier");
        carrier.setAccessible(true);
        UUID carrierId = UUID.randomUUID();
        carrier.set(event, carrierId);
        java.lang.reflect.Field state = FlagRushEvent.class.getDeclaredField("state");
        state.setAccessible(true);
        state.set(event, FlagRushEvent.State.CARRIED);

        FakeInventory inventory = new FakeInventory(ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY);
        ServerPlayer player = player(carrierId, inventory);
        doReturn(new Vec3(target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5)).when(player).position();
        ServerLevel level = level();
        MinecraftServer server = server(List.of(player), level, List.of());
        startEvent(server, context(), origin, target);

        event.onTick(server, context(), 0L);

        assertNull(event.winnerId(), "the flag must be carried to win");
    }

    

    private static WeeklyEventContext context() {
        WeeklyEventContext context = mock(WeeklyEventContext.class);
        doReturn(UUID.randomUUID()).when(context).getRunId();
        return context;
    }

    // ---------------------------------------------------------- restart recovery

    @Test
    @DisplayName("The round state survives a restart round trip")
    void stateSurvivesARestartRoundTrip() throws Exception {
        java.lang.reflect.Field originField = FlagRushEvent.class.getDeclaredField("origin");
        originField.setAccessible(true);
        originField.set(event, new BlockPos(100, 64, 200));
        java.lang.reflect.Field targetField = FlagRushEvent.class.getDeclaredField("target");
        targetField.setAccessible(true);
        targetField.set(event, new BlockPos(1500, 70, 400));
        java.lang.reflect.Field radiusField = FlagRushEvent.class.getDeclaredField("targetRadius");
        radiusField.setAccessible(true);
        radiusField.set(event, 3.0);
        java.lang.reflect.Field stateField = FlagRushEvent.class.getDeclaredField("state");
        stateField.setAccessible(true);
        stateField.set(event, FlagRushEvent.State.CARRIED);
        UUID carrierId = UUID.randomUUID();
        UUID winnerId = UUID.randomUUID();
        java.lang.reflect.Field carrierField = FlagRushEvent.class.getDeclaredField("carrier");
        carrierField.setAccessible(true);
        carrierField.set(event, carrierId);
        java.lang.reflect.Field winnerField = FlagRushEvent.class.getDeclaredField("winner");
        winnerField.setAccessible(true);
        winnerField.set(event, winnerId);
        java.lang.reflect.Field paidField = FlagRushEvent.class.getDeclaredField("paidOut");
        paidField.setAccessible(true);
        paidField.set(event, true);

        Object saved = event.saveState();
        assertNotNull(saved);

        FlagRushEvent restored = new FlagRushEvent(config);
        restored.loadState(saved);

        assertEquals(new BlockPos(100, 64, 200), restored.originPos());
        assertEquals(new BlockPos(1500, 70, 400), restored.targetPos());
        assertEquals(3.0, restored.targetRadiusValue(), 0.001);
        assertEquals(FlagRushEvent.State.CARRIED, restored.currentState());
        assertEquals(carrierId, restored.currentCarrier());
        assertEquals(winnerId, restored.winnerId());
        assertTrue(restored.hasPaidOut(), "a completed payout must not be re-armed by a restart");
    }

    @Test
    @DisplayName("Invalid restored state falls back to origin without crashing")
    void invalidRestoredStateFallsBackToOrigin() {
        FlagRushEvent restored = new FlagRushEvent(config);
        restored.loadState("not a json object");
        restored.loadState(new com.google.gson.JsonObject());

        assertEquals(FlagRushEvent.State.AT_ORIGIN, restored.currentState());
        assertNull(restored.currentCarrier());
        assertNull(restored.winnerId());
        assertTrue(restored.targetRadiusValue() > 0, "a positive radius must always survive");
        // The configured flag item must resolve to the real vanilla white banner.
        ItemStack flag = FlagRushItems.createFlag(config);
        Item configured = BuiltInRegistries.ITEM.getOptional(
                net.minecraft.resources.Identifier.parse(config.flagRushFlagItem)).orElse(null);
        assertEquals(configured, flag.getItem());
    }

    @Test
    @DisplayName("A restored round without coordinates lets the reconcile restore the flag")
    void restoredRoundWithoutCoordinatesRestoresTheFlag() throws Exception {
        FlagRushEvent restored = new FlagRushEvent(config);
        restored.loadState("{}");
        java.lang.reflect.Field runId = FlagRushEvent.class.getDeclaredField("runId");
        runId.setAccessible(true);
        runId.set(restored, UUID.randomUUID());

        ServerLevel level = level();
        MinecraftServer server = server(List.of(), level, List.of());
        restored.reconcile(server);

        ArgumentCaptor<Entity> captor = ArgumentCaptor.forClass(Entity.class);
        verify(level, org.mockito.Mockito.atLeastOnce()).addFreshEntity(captor.capture());
        assertTrue(captor.getValue() instanceof ItemEntity);
    }

    // ---------------------------------------------------------- champion sword

    @Test
    @DisplayName("The champion sword is a vanilla netherite sword identified only by server data")
    void championSwordIsVanillaAndServerIdentified() {
        ItemStack sword = FlagRushItems.createChampionSword();
        assertEquals(Items.NETHERITE_SWORD, sword.getItem(), "must stay a vanilla netherite sword");
        assertTrue(FlagRushItems.isChampionSword(sword), "identity must come from CustomData");
        assertNotNull(sword.get(DataComponents.CUSTOM_NAME));
        assertFalse(sword.get(DataComponents.CUSTOM_NAME).getStyle().isItalic(),
                "custom text must not be italic");
        // Curse of Vanishing is applied at payout time through the vanilla
        // enchantment component, so the reward stays anvil-compatible.
        assertTrue(sword.getEnchantments().isEmpty(), "no invented enchantments on the base reward");
    }
}