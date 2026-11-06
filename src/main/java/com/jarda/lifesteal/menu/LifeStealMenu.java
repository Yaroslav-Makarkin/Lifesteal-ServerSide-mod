package com.jarda.lifesteal.menu;

import com.jarda.lifesteal.LifeSteal;
import com.jarda.lifesteal.config.LifeStealConfig;
import com.jarda.lifesteal.data.PlayerDataManager;
import com.jarda.lifesteal.item.HeartItemUtil;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.List;
import java.util.Optional;

/**
 * Hlavní menu LifeSteal - info, shop (stone, dirt) a PvP kit tlačítko.
 * Všechno zamčené - nelze manipulovat s žádnými sloty.
 */
public class LifeStealMenu extends LockedGuiMenu {

    // 3 řádky = 27 slotů (0-26)
    private static final int ROWS = 3;
    private static final int SIZE = ROWS * 9;

    // Row 0: Info slots
    private static final int SLOT_HEARTS = 0;
    private static final int SLOT_KILLS = 1;
    private static final int SLOT_DEATHS = 2;

    // Row 1: Shop slots (stone at 10, dirt at 11)
    private static final int SLOT_SHOP_STONE = 10;
    private static final int SLOT_SHOP_DIRT = 11;

    // Row 2: Kit button slot
    private static final int SLOT_KIT_BUTTON = 19;

    // Header slots (filled with filler)
    private static final int SLOT_HEADER_1 = 9;
    private static final int SLOT_HEADER_2 = 18;

    private final ServerPlayer player;
    private final PlayerDataManager dataManager;
    private final LifeStealConfig config;

    public LifeStealMenu(int containerId, ServerPlayer player, PlayerDataManager dataManager, LifeStealConfig config) {
        super(MenuType.GENERIC_9x3, containerId, player, ROWS, null);
        this.player = player;
        this.dataManager = dataManager;
        this.config = config;

        // Nastavíme callback po konstrukci
        this.clickCallback = this::onClick;

        buildMenu();
    }

    @Override
    public boolean stillValid(net.minecraft.world.entity.player.Player player) {
        return true;
    }

    @Override
    public ItemStack quickMoveStack(net.minecraft.world.entity.player.Player player, int index) {
        return ItemStack.EMPTY;
    }

    private void buildMenu() {
        // Vyplníme všechno fillerem
        fillAllWithFiller();

        // Row 0: Info sekce
        buildInfoSection();

        // Row 1: Shop sekce
        buildShopSection();

        // Row 2: Kit button
        buildKitSection();

        refreshAll();
    }

    private void fillAllWithFiller() {
        ItemStack filler = new ItemStack(Items.GLASS_PANE);
        filler.set(DataComponents.CUSTOM_NAME, Component.literal(" "));
        for (int i = 0; i < SIZE; i++) {
            setItem(i, filler);
        }
    }

    private void buildInfoSection() {
        PlayerDataManager.PlayerData data = dataManager.get(player.getUUID());
        if (data == null) return;

        // Srdce - slot 0
        ItemStack heartsStack = new ItemStack(Items.REDSTONE);
        heartsStack.set(DataComponents.CUSTOM_NAME, Component.literal("§cSrdce: §f" + data.hearts));
        heartsStack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("§7Tvůj aktuální počet srdcí"))));
        setItem(SLOT_HEARTS, heartsStack);

        // Zabití - slot 1
        ItemStack killsStack = new ItemStack(Items.DIAMOND_SWORD);
        killsStack.set(DataComponents.CUSTOM_NAME, Component.literal("§aZabití: §f" + data.kills));
        killsStack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("§7Počet zabitých hráčů"))));
        setItem(SLOT_KILLS, killsStack);

        // Smrti - slot 2
        ItemStack deathsStack = new ItemStack(Items.SKELETON_SKULL);
        deathsStack.set(DataComponents.CUSTOM_NAME, Component.literal("§cSmrti: §f" + data.deaths));
        deathsStack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("§7Počet smrtí"))));
        setItem(SLOT_DEATHS, deathsStack);
    }

    private void buildShopSection() {
        // Hlavička shopu - slot 9
        ItemStack shopHeader = new ItemStack(Items.EMERALD);
        shopHeader.set(DataComponents.CUSTOM_NAME, Component.literal("§a§lSHOP"));
        shopHeader.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("§7Platba: §bDiamond Ore §7nebo §bDeepslate Diamond Ore"))));
        setItem(SLOT_HEADER_1, shopHeader);

        // Stone - slot 10
        int stoneAmount = config.getShopStoneAmount();
        int stonePrice = config.getShopStonePrice();
        ItemStack stoneStack = new ItemStack(Items.STONE, stoneAmount);
        stoneStack.set(DataComponents.CUSTOM_NAME, Component.literal("§fKamení (" + stoneAmount + "x)"));
        stoneStack.set(DataComponents.LORE, new ItemLore(List.of(
            Component.literal("§7Cena: §b" + stonePrice + "x Diamond Ore / Deepslate Diamond Ore")
        )));
        setItem(SLOT_SHOP_STONE, stoneStack);

        // Dirt - slot 11
        int dirtAmount = config.getShopDirtAmount();
        int dirtPrice = config.getShopDirtPrice();
        ItemStack dirtStack = new ItemStack(Items.DIRT, dirtAmount);
        dirtStack.set(DataComponents.CUSTOM_NAME, Component.literal("§6Země (" + dirtAmount + "x)"));
        dirtStack.set(DataComponents.LORE, new ItemLore(List.of(
            Component.literal("§7Cena: §b" + dirtPrice + "x Diamond Ore / Deepslate Diamond Ore")
        )));
        setItem(SLOT_SHOP_DIRT, dirtStack);
    }

    private void buildKitSection() {
        // Hlavička kit - slot 18
        ItemStack kitHeader = new ItemStack(Items.NETHERITE_SWORD);
        kitHeader.set(DataComponents.CUSTOM_NAME, Component.literal("§c§lPVP KIT"));
        kitHeader.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("§7Kup si kompletní PvP kit"))));
        setItem(SLOT_HEADER_2, kitHeader);

        // Kit button - slot 19
        int kitPrice = config.getKitPrice();
        ItemStack kitButton = new ItemStack(Items.NETHER_STAR);
        kitButton.set(DataComponents.CUSTOM_NAME, Component.literal("§d§lKoupit PvP Kit"));
        kitButton.set(DataComponents.LORE, new ItemLore(List.of(
            Component.literal("§7Obsah: železná zbroj, diamantový meč,"),
            Component.literal("§71x zlaté jablko, 2x ender perla"),
            Component.literal("§7Vše s Curse of Vanishing + enchanty"),
            Component.literal("§7Cena: §b" + kitPrice + "x Diamond Ore / Deepslate Diamond Ore")
        )));
        setItem(SLOT_KIT_BUTTON, kitButton);
    }

    private void onClick(ClickContext context) {
        int slot = context.getSlot();

        // Ignorujeme kliknutí na filler a hlavičky
        if (isFillerSlot(slot)) {
            return;
        }

        // Shop sekce
        if (slot == SLOT_SHOP_STONE) {
            handleShopPurchase(Items.STONE, config.getShopStoneAmount(), config.getShopStonePrice(), "Kamení");
            return;
        }
        if (slot == SLOT_SHOP_DIRT) {
            handleShopPurchase(Items.DIRT, config.getShopDirtAmount(), config.getShopDirtPrice(), "Země");
            return;
        }

        // Kit button
        if (slot == SLOT_KIT_BUTTON) {
            handleKitPurchase();
            return;
        }
    }

    private boolean isFillerSlot(int slot) {
        return slot != SLOT_HEARTS && slot != SLOT_KILLS && slot != SLOT_DEATHS &&
               slot != SLOT_SHOP_STONE && slot != SLOT_SHOP_DIRT &&
               slot != SLOT_KIT_BUTTON &&
               slot != SLOT_HEADER_1 && slot != SLOT_HEADER_2;
    }

    private void handleShopPurchase(Item item, int amount, int price, String displayName) {
        // Zkontrolujeme celkový počet diamond ore + deepslate diamond ore
        int totalOre = countOre(player);
        
        if (totalOre < price) {
            player.sendSystemMessage(Component.literal("§cNedostatek Diamond Ore! Potřebuješ: " + price + "x, máš: " + totalOre + "x"));
            player.playSound(net.minecraft.sounds.SoundEvents.VILLAGER_NO, 1.0f, 1.0f);
            return;
        }

        // Zkontrolujeme volné místo v inventáři PŘED odebráním platby
        if (!hasFreeInventorySpace(new ItemStack(item), amount)) {
            player.sendSystemMessage(Component.literal("§cNení volné místo v inventáři pro " + amount + "x " + displayName + "!"));
            player.playSound(net.minecraft.sounds.SoundEvents.VILLAGER_NO, 1.0f, 1.0f);
            return;
        }

        // Odebereme platbu (nejprve diamond ore, pak deepslate)
        removeOre(player, price);

        // Dáme item hráči
        ItemStack reward = new ItemStack(item, amount);
        player.getInventory().add(reward);

        player.sendSystemMessage(Component.literal("§aKoupeno: " + amount + "x " + displayName + " za " + price + "x Diamond Ore"));
        player.playSound(net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);
    }

    private void handleKitPurchase() {
        // Zkontrolujeme, zda hráč už kit má (inventář, zbroj, offhand)
        if (hasKitItems(player)) {
            player.sendSystemMessage(Component.literal("§cUž máš PvP kit v inventáři, zbroji nebo offhandu!"));
            player.playSound(net.minecraft.sounds.SoundEvents.VILLAGER_NO, 1.0f, 1.0f);
            return;
        }

        int kitPrice = config.getKitPrice();
        int totalOre = countOre(player);

        if (totalOre < kitPrice) {
            player.sendSystemMessage(Component.literal("§cNedostatek Diamond Ore! Potřebuješ: " + kitPrice + "x, máš: " + totalOre + "x"));
            player.playSound(net.minecraft.sounds.SoundEvents.VILLAGER_NO, 1.0f, 1.0f);
            return;
        }

        // Zkontrolujeme volné místo - kit obsahuje 7 itemů (4 zbroj, 1 meč, 1 jablko, 1 perly stack)
        if (!hasFreeInventorySpace(null, 7)) {
            player.sendSystemMessage(Component.literal("§cNení volné místo v inventáři pro celý PvP kit! Potřebuješ 7 volných slotů."));
            player.playSound(net.minecraft.sounds.SoundEvents.VILLAGER_NO, 1.0f, 1.0f);
            return;
        }

        // Odebereme platbu
        removeOre(player, kitPrice);

        // Dáme kompletní kit
        giveFullKit();

        player.sendSystemMessage(Component.literal("§aPvP kit koupen za " + kitPrice + "x Diamond Ore!"));
        player.playSound(net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 1.0f, 1.0f);
    }

    private void giveFullKit() {
        // Železná helma s Protection I + Curse of Vanishing
        giveKitItem(createEnchantedArmor(Items.IRON_HELMET, "§fKit Helma", "§7Železná helma s Protection I"));

        // Železný plášť s Protection I + Curse of Vanishing
        giveKitItem(createEnchantedArmor(Items.IRON_CHESTPLATE, "§fKit Plášť", "§7Železný plášť s Protection I"));

        // Železné nohavice s Protection I + Curse of Vanishing
        giveKitItem(createEnchantedArmor(Items.IRON_LEGGINGS, "§fKit Nohavice", "§7Železné nohavice s Protection I"));

        // Železné boty s Protection I + Curse of Vanishing
        giveKitItem(createEnchantedArmor(Items.IRON_BOOTS, "§fKit Boty", "§7Železné boty s Protection I"));

        // Diamantový meč s Sharpness I + Curse of Vanishing
        giveKitItem(createEnchantedSword(Items.DIAMOND_SWORD, "§bKit Meč", "§7Diamantový meč s Sharpness I"));

        // 1x Zlaté jablko s Curse of Vanishing
        giveKitItem(createKitItem(new ItemStack(Items.GOLDEN_APPLE, 1), "§6Zlaté jablko", "§7S Curse of Vanishing"));

        // 2x Ender perla s Curse of Vanishing
        giveKitItem(createKitItem(new ItemStack(Items.ENDER_PEARL, 2), "§dEnder Perly", "§72x s Curse of Vanishing"));
    }

    private ItemStack createEnchantedArmor(Item armorItem, String name, String lore) {
        ItemStack stack = new ItemStack(armorItem);
        addKitMarkerAndCurse(stack);
        addEnchantment(stack, Enchantments.PROTECTION, 1);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        stack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal(lore))));
        return stack;
    }

    private ItemStack createEnchantedSword(Item swordItem, String name, String lore) {
        ItemStack stack = new ItemStack(swordItem);
        addKitMarkerAndCurse(stack);
        addEnchantment(stack, Enchantments.SHARPNESS, 1);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        stack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal(lore))));
        return stack;
    }

    private ItemStack createKitItem(ItemStack base, String name, String lore) {
        ItemStack stack = base.copy();
        addKitMarkerAndCurse(stack);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        stack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal(lore))));
        return stack;
    }

    private void addKitMarkerAndCurse(ItemStack stack) {
        // Přidáme lifesteal_kit marker
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("lifesteal_kit", true);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));

        // Přidáme Curse of Vanishing
        addEnchantment(stack, Enchantments.VANISHING_CURSE, 1);
    }

    private void addEnchantment(ItemStack stack, ResourceKey<Enchantment> enchantmentKey, int level) {
        // Získáme Holder z registru hráče
        var registry = player.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        var holder = registry.get(enchantmentKey);
        if (holder.isEmpty()) return;
        
        EnchantmentHelper.updateEnchantments(stack, mutable -> mutable.upgrade(holder.get(), level));
    }

    private void giveKitItem(ItemStack stack) {
        if (!player.getInventory().add(stack)) {
            // Toto by nemělo nastat, protože kontrolujeme místo předem
            player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
        }
    }

    private boolean hasKitItems(ServerPlayer player) {
        // Hlavní inventář (0-35)
        for (int i = 0; i < 36; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (KitFactory.isKitItem(stack)) {
                return true;
            }
        }
        // Zbrojní sloty (36-39: boty, nohavice, plášť, helma)
        for (int i = 36; i < 40; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (KitFactory.isKitItem(stack)) {
                return true;
            }
        }
        // Offhand (40)
        if (player.getOffhandItem() != null && KitFactory.isKitItem(player.getOffhandItem())) {
            return true;
        }
        return false;
    }

    private int countOre(ServerPlayer player) {
        int count = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.getItem() == Items.DIAMOND_ORE || stack.getItem() == Items.DEEPSLATE_DIAMOND_ORE) {
                count += stack.getCount();
            }
        }
        // Také offhand
        ItemStack offhand = player.getOffhandItem();
        if (offhand.getItem() == Items.DIAMOND_ORE || offhand.getItem() == Items.DEEPSLATE_DIAMOND_ORE) {
            count += offhand.getCount();
        }
        return count;
    }

    private void removeOre(ServerPlayer player, int amount) {
        int remaining = amount;
        
        // Nejprve diamond ore
        for (int i = 0; i < 36 && remaining > 0; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.getItem() == Items.DIAMOND_ORE) {
                int toRemove = Math.min(stack.getCount(), remaining);
                stack.shrink(toRemove);
                remaining -= toRemove;
            }
        }
        // Offhand diamond ore
        ItemStack offhand = player.getOffhandItem();
        if (remaining > 0 && offhand.getItem() == Items.DIAMOND_ORE) {
            int toRemove = Math.min(offhand.getCount(), remaining);
            offhand.shrink(toRemove);
            remaining -= toRemove;
        }

        // Pak deepslate diamond ore
        for (int i = 0; i < 36 && remaining > 0; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.getItem() == Items.DEEPSLATE_DIAMOND_ORE) {
                int toRemove = Math.min(stack.getCount(), remaining);
                stack.shrink(toRemove);
                remaining -= toRemove;
            }
        }
        // Offhand deepslate
        offhand = player.getOffhandItem();
        if (remaining > 0 && offhand.getItem() == Items.DEEPSLATE_DIAMOND_ORE) {
            int toRemove = Math.min(offhand.getCount(), remaining);
            offhand.shrink(toRemove);
            remaining -= toRemove;
        }
    }

    private boolean hasFreeInventorySpace(ItemStack requestedStack, int amount) {
        int capacity = 0;
        int maxStackSize = requestedStack == null ? 1 : requestedStack.getMaxStackSize();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.isEmpty()) {
                capacity += maxStackSize;
            } else if (requestedStack != null && ItemStack.isSameItemSameComponents(stack, requestedStack)) {
                capacity += stack.getMaxStackSize() - stack.getCount();
            }
            if (capacity >= amount) return true;
        }
        ItemStack offhand = player.getOffhandItem();
        if (requestedStack != null && ItemStack.isSameItemSameComponents(offhand, requestedStack)) {
            capacity += offhand.getMaxStackSize() - offhand.getCount();
        }
        return capacity >= amount;
    }
}
