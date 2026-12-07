package com.jarda.lifesteal.item;

import com.jarda.lifesteal.LifeSteal;
import com.jarda.lifesteal.config.CustomItemConfig;
import com.jarda.lifesteal.config.CustomItemDefinition;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.Equippable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

/**
 * Focused tests for the Reinforced Diamond Armor progression:
 * config defaults, item identification, equipment asset, attributes, lore,
 * both Smithing Table stages and the server-side burning behaviour.
 *
 * <p>Minecraft 26.3 vanilla diamond armor defense values (from ArmorMaterials.DIAMOND):
 * helmet 3, chestplate 8, leggings 6, boots 3; toughness 2 for every piece.
 */
class ReinforcedDiamondArmorTest {

    @TempDir
    Path tempDir;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        bindComponentsToArmorItems();
    }

    private static void bindComponentsToArmorItems() {
        DataComponentMap commonComponents = DataComponents.COMMON_ITEM_COMPONENTS;
        bindIfPresent(Items.DIAMOND_HELMET, commonComponents);
        bindIfPresent(Items.DIAMOND_CHESTPLATE, commonComponents);
        bindIfPresent(Items.DIAMOND_LEGGINGS, commonComponents);
        bindIfPresent(Items.DIAMOND_BOOTS, commonComponents);
        bindIfPresent(Items.DIAMOND, commonComponents);
        bindIfPresent(Items.NETHERITE_HELMET, commonComponents);
        bindIfPresent(Items.NETHERITE_CHESTPLATE, commonComponents);
        bindIfPresent(Items.NETHERITE_LEGGINGS, commonComponents);
        bindIfPresent(Items.NETHERITE_BOOTS, commonComponents);
        bindIfPresent(Items.NETHERITE_INGOT, commonComponents);
        bindIfPresent(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE, commonComponents);
        bindIfPresent(Items.MAGMA_CREAM, commonComponents);
    }

    private static void bindIfPresent(Item item, DataComponentMap commonComponents) {
        Holder.Reference<Item> holder = (Holder.Reference<Item>) item.builtInRegistryHolder();
        if (holder != null) {
            holder.bindComponents(commonComponents);
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        CustomItemConfig customItemConfig = createCustomItemConfigWithDefaults();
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

    // ---------- configuration ----------

    @Test
    void reinforcedDiamondDefaults_existWithRequiredValues() {
        record Piece(int cmd, Item base, EquipmentSlot slot, int armor, int toughness, String id) {}
        Piece[] expected = {
                new Piece(1012, Items.DIAMOND_HELMET, EquipmentSlot.HEAD, 4, 3, "reinforced_diamond_helmet"),
                new Piece(1013, Items.DIAMOND_CHESTPLATE, EquipmentSlot.CHEST, 10, 3, "reinforced_diamond_chestplate"),
                new Piece(1014, Items.DIAMOND_LEGGINGS, EquipmentSlot.LEGS, 7, 3, "reinforced_diamond_leggings"),
                new Piece(1015, Items.DIAMOND_BOOTS, EquipmentSlot.FEET, 4, 3, "reinforced_diamond_boots"),
        };

        for (Piece piece : expected) {
            Optional<CustomItemDefinition> def = Optional.ofNullable(LifeSteal.getCustomItemConfig()).flatMap(c -> c.getItem(piece.id()));
            assertTrue(def.isPresent(), "missing config definition: " + piece.id());
            CustomItemDefinition d = def.get();
            assertEquals(piece.cmd(), d.customModelData());
            assertEquals(piece.base(), d.getBaseItem().orElseThrow());
            assertEquals("just_smp:reinforced_diamond", d.equipmentModel());
            assertEquals("lava_fishing_item_type", d.customDataKey());
            assertEquals(piece.id(), d.customDataValue());
            assertFalse(d.isGuiItem());
            assertNotNull(d.armorAttributes());
            assertEquals(piece.armor(), d.armorAttributes().armor);
            assertEquals(piece.toughness(), d.armorAttributes().toughness);
            String lore = String.join(" ", d.lore());
            assertTrue(lore.contains("Nedokončená"), "lore must say unfinished: " + lore);
            assertTrue(lore.contains("upaluje"), "lore must say it burns when worn: " + lore);
            assertTrue(lore.contains("FireNegrit vylepšovací šablony"), "lore must mention the upgrade template: " + lore);
            assertTrue(lore.contains("FireNegrit zlata"), "lore must mention the FireNegrit ingot: " + lore);
        }
    }

    // ---------- item identification ----------

    @Test
    void reinforcedPieces_areIdentifiedByCustomDataAndEquipmentAsset() {
        checkReinforcedPiece(LavaFishingItems.createReinforcedDiamondHelmet(),
                Items.DIAMOND_HELMET, 1012f, EquipmentSlot.HEAD, "reinforced_diamond_helmet");
        checkReinforcedPiece(LavaFishingItems.createReinforcedDiamondChestplate(),
                Items.DIAMOND_CHESTPLATE, 1013f, EquipmentSlot.CHEST, "reinforced_diamond_chestplate");
        checkReinforcedPiece(LavaFishingItems.createReinforcedDiamondLeggings(),
                Items.DIAMOND_LEGGINGS, 1014f, EquipmentSlot.LEGS, "reinforced_diamond_leggings");
        checkReinforcedPiece(LavaFishingItems.createReinforcedDiamondBoots(),
                Items.DIAMOND_BOOTS, 1015f, EquipmentSlot.FEET, "reinforced_diamond_boots");
    }

    private void checkReinforcedPiece(ItemStack stack, Item base, float cmd, EquipmentSlot slot, String type) {
        assertFalse(stack.isEmpty());
        assertEquals(base, stack.getItem());

        var customModelData = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        assertNotNull(customModelData);
        assertEquals(cmd, customModelData.floats().getFirst(), 0.001f);

        var customData = stack.get(DataComponents.CUSTOM_DATA);
        assertNotNull(customData);
        assertEquals(type, customData.copyTag().getStringOr("lava_fishing_item_type", ""));

        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        assertNotNull(equippable, "piece must be equippable");
        assertEquals(slot, equippable.slot());
        assertTrue(equippable.assetId().isPresent(), "piece must carry an equipment asset");
        assertEquals("just_smp:reinforced_diamond", equippable.assetId().get().identifier().toString());

        assertTrue(LavaFishingItems.isReinforcedDiamondArmor(stack), "isReinforcedDiamondArmor");
        boolean correctPredicate = switch (slot) {
            case HEAD -> LavaFishingItems.isReinforcedDiamondHelmet(stack);
            case CHEST -> LavaFishingItems.isReinforcedDiamondChestplate(stack);
            case LEGS -> LavaFishingItems.isReinforcedDiamondLeggings(stack);
            case FEET -> LavaFishingItems.isReinforcedDiamondBoots(stack);
            default -> false;
        };
        assertTrue(correctPredicate, "piece predicate for " + type);
    }

    // ---------- attributes ----------

    @Test
    void reinforcedAttributes_beatVanillaDiamondAndFireNegritIsUntouched() {
        assertArmorStats(LavaFishingItems.createReinforcedDiamondHelmet(), Items.DIAMOND_HELMET, EquipmentSlot.HEAD, 4, 3);
        assertArmorStats(LavaFishingItems.createReinforcedDiamondChestplate(), Items.DIAMOND_CHESTPLATE, EquipmentSlot.CHEST, 10, 3);
        assertArmorStats(LavaFishingItems.createReinforcedDiamondLeggings(), Items.DIAMOND_LEGGINGS, EquipmentSlot.LEGS, 7, 3);
        assertArmorStats(LavaFishingItems.createReinforcedDiamondBoots(), Items.DIAMOND_BOOTS, EquipmentSlot.FEET, 4, 3);

        // FireNegrit pieces keep their vanilla netherite modifiers: our creators add none.
        ItemStack fireNegritHelmet = LavaFishingItems.createFireNegritHelmet();
        assertEquals(Items.NETHERITE_HELMET, fireNegritHelmet.getItem());
        assertEquals(1004f, fireNegritHelmet.get(DataComponents.CUSTOM_MODEL_DATA).floats().getFirst(), 0.001f);
        ItemAttributeModifiers vanillaMods = new ItemStack(Items.NETHERITE_HELMET).get(DataComponents.ATTRIBUTE_MODIFIERS);
        ItemAttributeModifiers fireNegritMods = fireNegritHelmet.get(DataComponents.ATTRIBUTE_MODIFIERS);
        if (vanillaMods != null) {
            assertEquals(vanillaMods, fireNegritMods, "FireNegrit must keep vanilla netherite attributes");
        }
    }

    private void assertArmorStats(ItemStack reinforced, Item vanillaBase, EquipmentSlot slot, int armor, int toughness) {
        EquipmentSlotGroup group = EquipmentSlotGroup.bySlot(slot);
        double vanillaArmor = vanillaDefense(vanillaBase, slot);
        double vanillaToughness = 2.0; // every vanilla diamond piece has toughness 2
        double reinforcedArmor = modifierAmount(reinforced, Attributes.ARMOR, group);
        double reinforcedToughness = modifierAmount(reinforced, Attributes.ARMOR_TOUGHNESS, group);

        assertTrue(reinforcedArmor > vanillaArmor, "armor " + armor + " must beat vanilla " + vanillaArmor);
        assertEquals(armor, reinforcedArmor, 0.001);
        assertEquals(toughness, reinforcedToughness, 0.001);
        assertTrue(reinforcedToughness > vanillaToughness, "toughness must beat vanilla " + vanillaToughness);
        // Modifiers must be bound to the piece's own slot so they apply when worn.
        assertEquals(group, groupOf(reinforced, Attributes.ARMOR));
    }

    /** Vanilla diamond defense per slot (ArmorMaterials.DIAMOND): helmet 3, chestplate 8, leggings 6, boots 3. */
    private static double vanillaDefense(Item vanillaBase, EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> 3;
            case CHEST -> 8;
            case LEGS -> 6;
            case FEET -> 3;
            default -> throw new AssertionError(slot);
        };
    }

    private static EquipmentSlotGroup groupOf(ItemStack stack, Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute) {
        ItemAttributeModifiers mods = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
        assertNotNull(mods, "missing attribute modifiers on " + stack);
        for (ItemAttributeModifiers.Entry entry : mods.modifiers()) {
            if (entry.attribute().value().equals(attribute.value())) {
                return entry.slot();
            }
        }
        throw new AssertionError("no modifier for " + attribute.value() + " on " + stack);
    }

    private static double modifierAmount(ItemStack stack, Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute,
                                         EquipmentSlotGroup group) {
        ItemAttributeModifiers mods = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
        assertNotNull(mods, "missing attribute modifiers on " + stack);
        final double[] amount = {Double.NaN};
        for (ItemAttributeModifiers.Entry entry : mods.modifiers()) {
            if (entry.attribute().value().equals(attribute.value()) && entry.slot().equals(group)) {
                amount[0] = entry.modifier().amount();
            }
        }
        assertFalse(Double.isNaN(amount[0]), "no modifier for " + attribute.value() + " in " + group);
        return amount[0];
    }

    // ---------- smithing stage 1 ----------

    @Test
    void smithingStage1_upgradesDiamondArmorWithLavaBall() {
        ItemStack template = new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE);
        ItemStack lavaBall = LavaFishingItems.createConcentratedLavaBall();
        assertFalse(lavaBall.isEmpty());

        assertUpgraded(smithing(template, new ItemStack(Items.DIAMOND_HELMET), lavaBall), Items.DIAMOND_HELMET, 1012f, "helmet");
        assertUpgraded(smithing(template, new ItemStack(Items.DIAMOND_CHESTPLATE), lavaBall), Items.DIAMOND_CHESTPLATE, 1013f, "chestplate");
        assertUpgraded(smithing(template, new ItemStack(Items.DIAMOND_LEGGINGS), lavaBall), Items.DIAMOND_LEGGINGS, 1014f, "leggings");
        assertUpgraded(smithing(template, new ItemStack(Items.DIAMOND_BOOTS), lavaBall), Items.DIAMOND_BOOTS, 1015f, "boots");
    }

    @Test
    void smithingStage1_rejectsWrongInputs() {
        ItemStack template = new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE);
        ItemStack lavaBall = LavaFishingItems.createConcentratedLavaBall();
        ItemStack diamond = new ItemStack(Items.DIAMOND_BOOTS);
        ItemStack netherite = new ItemStack(Items.NETHERITE_BOOTS);

        // Vanilla netherite upgrade (no lava ball) is left to the vanilla recipe.
        assertTrue(smithing(template, diamond, new ItemStack(Items.NETHERITE_INGOT)).isEmpty());
        // Wrong base for a diamond-based upgrade.
        assertTrue(smithing(template, netherite, lavaBall).isEmpty());
        // Wrong inventory slot combination.
        assertTrue(smithing(template, ItemStack.EMPTY, lavaBall).isEmpty());
        assertTrue(smithing(template, diamond, ItemStack.EMPTY).isEmpty());
    }

    private ItemStack smithing(ItemStack template, ItemStack base, ItemStack addition) {
        return SmithingUpgrades.smithingResult(template, base, addition);
    }

    private void assertUpgraded(ItemStack result, Item base, float cmd, String piece) {
        assertFalse(result.isEmpty(), "smithing result for " + piece + " must not be empty");
        assertEquals(base, result.getItem());
        assertEquals(cmd, result.get(DataComponents.CUSTOM_MODEL_DATA).floats().getFirst(), 0.001f);
        assertTrue(LavaFishingItems.isReinforcedDiamondArmor(result), piece + " must be reinforced diamond armor");
    }

    // ---------- smithing stage 2 ----------

    @Test
    void smithingStage2_upgradesReinforcedArmorToFireNegrit() {
        ItemStack template = LavaFishingItems.createFireNegritUpgradeSmithingTemplate();
        ItemStack ingot = LavaFishingItems.createFireNegritIngot();

        checkFireNegrit(smithing(template, LavaFishingItems.createReinforcedDiamondHelmet(), ingot), Items.NETHERITE_HELMET, 1004f, LavaFishingItems::isFireNegritHelmet);
        checkFireNegrit(smithing(template, LavaFishingItems.createReinforcedDiamondChestplate(), ingot), Items.NETHERITE_CHESTPLATE, 1005f, LavaFishingItems::isFireNegritChestplate);
        checkFireNegrit(smithing(template, LavaFishingItems.createReinforcedDiamondLeggings(), ingot), Items.NETHERITE_LEGGINGS, 1006f, LavaFishingItems::isFireNegritLeggings);
        checkFireNegrit(smithing(template, LavaFishingItems.createReinforcedDiamondBoots(), ingot), Items.NETHERITE_BOOTS, 1007f, LavaFishingItems::isFireNegritBoots);
    }

    private void checkFireNegrit(ItemStack result, Item base, float cmd, java.util.function.Predicate<ItemStack> predicate) {
        assertFalse(result.isEmpty());
        assertEquals(base, result.getItem());
        assertEquals(cmd, result.get(DataComponents.CUSTOM_MODEL_DATA).floats().getFirst(), 0.001f);
        assertTrue(predicate.test(result), "result must be the existing FireNegrit piece");
        var equippable = result.get(DataComponents.EQUIPPABLE);
        assertNotNull(equippable);
        assertEquals("just_smp:firenegrit", equippable.assetId().orElseThrow().identifier().toString());
    }

    @Test
    void smithingStage2_rejectsWrongInputs() {
        ItemStack template = LavaFishingItems.createFireNegritUpgradeSmithingTemplate();
        ItemStack ingot = LavaFishingItems.createFireNegritIngot();
        ItemStack reinforced = LavaFishingItems.createReinforcedDiamondBoots();

        assertTrue(smithing(template, reinforced, new ItemStack(Items.DIAMOND_BOOTS)).isEmpty(), "wrong addition");
        assertTrue(smithing(template, new ItemStack(Items.DIAMOND_BOOTS), ingot).isEmpty(), "vanilla diamond is not a stage-2 base");
        assertTrue(smithing(new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE), reinforced, ingot).isEmpty(), "wrong template");
    }

    // ---------- burning mechanic ----------

    @Test
    void wearingAnyReinforcedPieceBurnsThePlayer() {
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack piece = stackForSlot(slot);
            assertTrue(ReinforcedArmorBurner.isBurningFromArmor(playerWearing(slot, piece)), slot + " worn must burn");
        }
        assertFalse(ReinforcedArmorBurner.isBurningFromArmor(playerWearing(EquipmentSlot.HEAD, ItemStack.EMPTY)),
                "no reinforced armor means no burning");
    }

    /** @return a player whose armor slots hold the given piece in the given slot and nothing else. */
    private net.minecraft.world.entity.player.Player playerWearing(EquipmentSlot slot, ItemStack piece) {
        net.minecraft.world.entity.player.Player player = mock(net.minecraft.world.entity.player.Player.class);
        for (EquipmentSlot s : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            when(player.getItemBySlot(s)).thenReturn(s == slot ? piece : ItemStack.EMPTY);
        }
        return player;
    }

    private static ItemStack stackForSlot(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> LavaFishingItems.createReinforcedDiamondHelmet();
            case CHEST -> LavaFishingItems.createReinforcedDiamondChestplate();
            case LEGS -> LavaFishingItems.createReinforcedDiamondLeggings();
            default -> LavaFishingItems.createReinforcedDiamondBoots();
        };
    }

    @Test
    void removingTheArmorStopsApplyingBurning() {
        net.minecraft.server.level.ServerPlayer player = mock(net.minecraft.server.level.ServerPlayer.class);
        when(player.isAlive()).thenReturn(true);
        when(player.getRemainingFireTicks()).thenReturn(ReinforcedArmorBurner.FIRE_TICKS_PER_TICK);
        when(player.getItemBySlot(any(EquipmentSlot.class))).thenReturn(ItemStack.EMPTY);

        assertFalse(ReinforcedArmorBurner.isBurningFromArmor(player));
        ReinforcedArmorBurner.tickPlayer(player);
        verify(player, never()).setRemainingFireTicks(anyInt());
    }

    @Test
    void otherArmorAndDeadPlayersDoNotBurn() {
        net.minecraft.world.entity.player.Player fireNegrit = mock(net.minecraft.world.entity.player.Player.class);
        when(fireNegrit.getItemBySlot(any(EquipmentSlot.class)))
                .thenReturn(LavaFishingItems.createFireNegritHelmet());
        assertFalse(ReinforcedArmorBurner.isBurningFromArmor(fireNegrit));

        net.minecraft.world.entity.player.Player diamond = mock(net.minecraft.world.entity.player.Player.class);
        when(diamond.getItemBySlot(any(EquipmentSlot.class))).thenReturn(new ItemStack(Items.DIAMOND_CHESTPLATE));
        assertFalse(ReinforcedArmorBurner.isBurningFromArmor(diamond));

        net.minecraft.server.level.ServerPlayer dead = mock(net.minecraft.server.level.ServerPlayer.class);
        when(dead.isAlive()).thenReturn(false);
        ReinforcedArmorBurner.tickPlayer(dead);
        verify(dead, never()).setRemainingFireTicks(anyInt());
    }

    @Test
    void vanillaFireIsNeverReducedOrCleared() {
        net.minecraft.server.level.ServerPlayer player = mock(net.minecraft.server.level.ServerPlayer.class);
        when(player.isAlive()).thenReturn(true);
        when(player.getRemainingFireTicks()).thenReturn(200);
        when(player.getItemBySlot(any(EquipmentSlot.class)))
                .thenReturn(LavaFishingItems.createReinforcedDiamondLeggings());

        ReinforcedArmorBurner.tickPlayer(player);
        verify(player, never()).setRemainingFireTicks(anyInt());
        verify(player, never()).clearFire();
    }

    // ---------- /lifesteal give ----------

    @Test
    void giveCommand_acceptedForAllFourReinforcedPieces() throws Exception {
        Method executeGive = Class.forName("com.jarda.lifesteal.command.LifeStealCommands")
                .getDeclaredMethod("executeGive", com.mojang.brigadier.context.CommandContext.class);
        executeGive.setAccessible(true);

        for (String[] item : new String[][]{
                {"reinforced_diamond_helmet", "1012.0"},
                {"reinforced_diamond_chestplate", "1013.0"},
                {"reinforced_diamond_leggings", "1014.0"},
                {"reinforced_diamond_boots", "1015.0"}}) {
            @SuppressWarnings("unchecked")
            com.mojang.brigadier.context.CommandContext<net.minecraft.commands.CommandSourceStack> context =
                    mock(com.mojang.brigadier.context.CommandContext.class);
            net.minecraft.commands.CommandSourceStack source = mock(net.minecraft.commands.CommandSourceStack.class);
            net.minecraft.server.level.ServerPlayer target = mock(net.minecraft.server.level.ServerPlayer.class);
            net.minecraft.world.entity.player.Inventory inventory = mock(net.minecraft.world.entity.player.Inventory.class);
            net.minecraft.network.chat.Component targetName = net.minecraft.network.chat.Component.literal("TestPlayer");

            when(context.getSource()).thenReturn(source);
            doReturn(item[0]).when(context).getArgument("item", String.class);
            net.minecraft.commands.arguments.selector.EntitySelector selector =
                    mock(net.minecraft.commands.arguments.selector.EntitySelector.class);
            when(context.<net.minecraft.commands.arguments.selector.EntitySelector>getArgument(
                    "target", net.minecraft.commands.arguments.selector.EntitySelector.class)).thenReturn(selector);
            when(selector.findPlayers(any())).thenReturn(java.util.List.of(target));
            when(inventory.add(any(net.minecraft.world.item.ItemStack.class))).thenReturn(true);
            when(target.getInventory()).thenReturn(inventory);
            when(target.getName()).thenReturn(targetName);

            Object result = executeGive.invoke(null, context);
            assertEquals(1, result, "give must deliver one stack of " + item[0]);

            var stackCaptor = org.mockito.ArgumentCaptor.forClass(net.minecraft.world.item.ItemStack.class);
            verify(inventory).add(stackCaptor.capture());
            ItemStack given = stackCaptor.getValue();
            assertEquals(item[1], String.valueOf(given.get(DataComponents.CUSTOM_MODEL_DATA).floats().getFirst()));
            assertTrue(LavaFishingItems.isReinforcedDiamondArmor(given));
            // display applied by the command
            assertNotNull(given.get(DataComponents.CUSTOM_NAME));
            ItemLore lore = given.get(DataComponents.LORE);
            assertNotNull(lore);
            assertEquals(4, lore.lines().size());
        }
    }

    }