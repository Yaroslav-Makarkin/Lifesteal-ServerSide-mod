package com.jarda.lifesteal.menu;

import com.jarda.lifesteal.LifeSteal;
import com.jarda.lifesteal.config.LifeStealConfig;
import com.jarda.lifesteal.data.PlayerDataManager;
import com.jarda.lifesteal.item.HeartItemUtil;
import net.minecraft.ChatFormatting;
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
 * Hlavní menu LifeSteal - informace, obchod (kámen, hlína) a tlačítko PvP sady.
 * Všechno zamčené - nelze manipulovat s žádnými sloty.
 */
public class LifeStealMenu extends LockedGuiMenu {

    // 3 řádky = 27 slotů (0-26)
    private static final int ROWS = 3;
    private static final int SIZE = ROWS * 9;

    // Řada 0: informační sloty
    private static final int SLOT_HEARTS = 0;
    private static final int SLOT_KILLS = 1;
    private static final int SLOT_DEATHS = 2;

    // Řada 1: obchodní sloty (kámen na 10, hlína na 11)
    private static final int SLOT_SHOP_STONE = 10;
    private static final int SLOT_SHOP_DIRT = 11;

    // Řada 2: tlačítko sady
    private static final int SLOT_KIT_BUTTON = 19;

    // Sloty záhlaví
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
        // Vyplníme všechny sloty výplní
        fillAllWithFiller();

        // Řada 0: informační část
        buildInfoSection();

        // Řada 1: obchodní část
        buildShopSection();

        // Řada 2: tlačítko sady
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
        heartsStack.set(DataComponents.CUSTOM_NAME, Component.literal("Srdce: " + data.hearts).withStyle(ChatFormatting.RED));
        heartsStack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("Tvůj aktuální počet srdcí").withStyle(ChatFormatting.GRAY))));
        setItem(SLOT_HEARTS, heartsStack);

        // Zabití - slot 1
        ItemStack killsStack = new ItemStack(Items.DIAMOND_SWORD);
        killsStack.set(DataComponents.CUSTOM_NAME, Component.literal("Zabití: " + data.kills).withStyle(ChatFormatting.GREEN));
        killsStack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("Počet zabitých hráčů").withStyle(ChatFormatting.GRAY))));
        setItem(SLOT_KILLS, killsStack);

        // Smrti - slot 2
        ItemStack deathsStack = new ItemStack(Items.SKELETON_SKULL);
        deathsStack.set(DataComponents.CUSTOM_NAME, Component.literal("Smrti: " + data.deaths).withStyle(ChatFormatting.RED));
        deathsStack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("Počet smrtí").withStyle(ChatFormatting.GRAY))));
        setItem(SLOT_DEATHS, deathsStack);
    }

    private void buildShopSection() {
        // Hlavička obchodu - slot 9
        ItemStack shopHeader = new ItemStack(Items.EMERALD);
        shopHeader.set(DataComponents.CUSTOM_NAME, Component.literal("SHOP").withStyle(ChatFormatting.GREEN));
        shopHeader.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("Platba: Diamond Ore nebo Deepslate Diamond Ore").withStyle(ChatFormatting.GRAY))));
        setItem(SLOT_HEADER_1, shopHeader);

        // Kámen - slot 10
        int stoneAmount = config.getShopStoneAmount();
        int stonePrice = config.getShopStonePrice();
        ItemStack stoneStack = new ItemStack(Items.STONE, stoneAmount);
        stoneStack.set(DataComponents.CUSTOM_NAME, Component.literal("Kamení (" + stoneAmount + "x)").withStyle(ChatFormatting.WHITE));
        stoneStack.set(DataComponents.LORE, new ItemLore(List.of(
            Component.literal("Cena: " + stonePrice + "x Diamond Ore / Deepslate Diamond Ore").withStyle(ChatFormatting.GRAY)
        )));
        setItem(SLOT_SHOP_STONE, stoneStack);

        // Hlína - slot 11
        int dirtAmount = config.getShopDirtAmount();
        int dirtPrice = config.getShopDirtPrice();
        ItemStack dirtStack = new ItemStack(Items.DIRT, dirtAmount);
        dirtStack.set(DataComponents.CUSTOM_NAME, Component.literal("Země (" + dirtAmount + "x)").withStyle(ChatFormatting.GOLD));
        dirtStack.set(DataComponents.LORE, new ItemLore(List.of(
            Component.literal("Cena: " + dirtPrice + "x Diamond Ore / Deepslate Diamond Ore").withStyle(ChatFormatting.GRAY)
        )));
        setItem(SLOT_SHOP_DIRT, dirtStack);
    }

    private void buildKitSection() {
        // Hlavička sady - slot 18
        ItemStack kitHeader = new ItemStack(Items.NETHERITE_SWORD);
        kitHeader.set(DataComponents.CUSTOM_NAME, Component.literal("PVP KIT").withStyle(ChatFormatting.RED));
        kitHeader.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("Kup si kompletní PvP kit").withStyle(ChatFormatting.GRAY))));
        setItem(SLOT_HEADER_2, kitHeader);

        // Tlačítko sady - slot 19
        int kitPrice = config.getKitPrice();
        ItemStack kitButton = new ItemStack(Items.NETHER_STAR);
        kitButton.set(DataComponents.CUSTOM_NAME, Component.literal("Koupit PvP Kit").withStyle(ChatFormatting.LIGHT_PURPLE));
        kitButton.set(DataComponents.LORE, new ItemLore(List.of(
            Component.literal("Obsah: železná zbroj, diamantový meč,").withStyle(ChatFormatting.GRAY),
            Component.literal("1x zlaté jablko, 2x ender perla").withStyle(ChatFormatting.GRAY),
            Component.literal("Vše s Curse of Vanishing + enchanty").withStyle(ChatFormatting.GRAY),
            Component.literal("Cena: " + kitPrice + "x Diamond Ore / Deepslate Diamond Ore").withStyle(ChatFormatting.GRAY)
        )));
        setItem(SLOT_KIT_BUTTON, kitButton);
    }

    private void onClick(ClickContext context) {
        int slot = context.getSlot();

        // Ignorujeme kliknutí na výplň a hlavičky
        if (isFillerSlot(slot)) {
            return;
        }

        // Obchodní část
        if (slot == SLOT_SHOP_STONE) {
            handleShopPurchase(Items.STONE, config.getShopStoneAmount(), config.getShopStonePrice(), "Kamení");
            return;
        }
        if (slot == SLOT_SHOP_DIRT) {
            handleShopPurchase(Items.DIRT, config.getShopDirtAmount(), config.getShopDirtPrice(), "Země");
            return;
        }

        // Tlačítko sady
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
        // Zkontrolujeme celkový počet diamantové a břidlicové diamantové rudy
        int totalOre = countOre(player);
        
        if (totalOre < price) {
            player.sendSystemMessage(Component.literal("Nedostatek Diamond Ore! Potřebuješ: " + price + "x, máš: " + totalOre + "x").withStyle(ChatFormatting.RED));
            player.playSound(net.minecraft.sounds.SoundEvents.VILLAGER_NO, 1.0f, 1.0f);
            return;
        }

        // Zkontrolujeme volné místo v inventáři PŘED odebráním platby
        if (!hasFreeInventorySpace(new ItemStack(item), amount)) {
            player.sendSystemMessage(Component.literal("Není volné místo v inventáři pro " + amount + "x " + displayName + "!").withStyle(ChatFormatting.RED));
            player.playSound(net.minecraft.sounds.SoundEvents.VILLAGER_NO, 1.0f, 1.0f);
            return;
        }

        // Odebereme platbu (nejprve diamantovou rudu, potom břidlicovou)
        removeOre(player, price);

        // Předáme předmět hráči
        ItemStack reward = new ItemStack(item, amount);
        player.getInventory().add(reward);

        player.sendSystemMessage(Component.literal("Koupeno: " + amount + "x " + displayName + " za " + price + "x Diamond Ore").withStyle(ChatFormatting.GREEN));
        player.playSound(net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);
    }

    private void handleKitPurchase() {
        // Zkontrolujeme, zda hráč už sadu má (inventář, zbroj, druhá ruka)
        if (hasKitItems(player)) {
            player.sendSystemMessage(Component.literal("Už máš PvP kit v inventáři, zbroji nebo offhandu!").withStyle(ChatFormatting.RED));
            player.playSound(net.minecraft.sounds.SoundEvents.VILLAGER_NO, 1.0f, 1.0f);
            return;
        }

        int kitPrice = config.getKitPrice();
        int totalOre = countOre(player);

        if (totalOre < kitPrice) {
            player.sendSystemMessage(Component.literal("Nedostatek Diamond Ore! Potřebuješ: " + kitPrice + "x, máš: " + totalOre + "x").withStyle(ChatFormatting.RED));
            player.playSound(net.minecraft.sounds.SoundEvents.VILLAGER_NO, 1.0f, 1.0f);
            return;
        }

        // Zkontrolujeme volné místo - sada obsahuje 7 předmětů (4 části zbroje, meč, jablko a stoh perel)
        if (!hasFreeInventorySpace(null, 7)) {
            player.sendSystemMessage(Component.literal("Není volné místo v inventáři pro celý PvP kit! Potřebuješ 7 volných slotů.").withStyle(ChatFormatting.RED));
            player.playSound(net.minecraft.sounds.SoundEvents.VILLAGER_NO, 1.0f, 1.0f);
            return;
        }

        // Odebereme platbu
        removeOre(player, kitPrice);

        // Předáme kompletní sadu
        giveFullKit();

        player.sendSystemMessage(Component.literal("PvP kit koupen za " + kitPrice + "x Diamond Ore!").withStyle(ChatFormatting.GREEN));
        player.playSound(net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 1.0f, 1.0f);
    }

    private void giveFullKit() {
        // Železná helma s Protection I + Curse of Vanishing
        giveKitItem(createEnchantedArmor(Items.IRON_HELMET, "Kit Helma", "Železná helma s Protection I"));

        // Železný plášť s Protection I + Curse of Vanishing
        giveKitItem(createEnchantedArmor(Items.IRON_CHESTPLATE, "Kit Plášť", "Železný plášť s Protection I"));

        // Železné nohavice s Protection I + Curse of Vanishing
        giveKitItem(createEnchantedArmor(Items.IRON_LEGGINGS, "Kit Nohavice", "Železné nohavice s Protection I"));

        // Železné boty s Protection I + Curse of Vanishing
        giveKitItem(createEnchantedArmor(Items.IRON_BOOTS, "Kit Boty", "Železné boty s Protection I"));

        // Diamantový meč s Sharpness I + Curse of Vanishing
        giveKitItem(createEnchantedSword(Items.DIAMOND_SWORD, "Kit Meč", "Diamantový meč s Sharpness I"));

        // 1x Zlaté jablko s Curse of Vanishing
        giveKitItem(createKitItem(new ItemStack(Items.GOLDEN_APPLE, 1), "Zlaté jablko", "S Curse of Vanishing"));

        // 2x Ender perla s Curse of Vanishing
        giveKitItem(createKitItem(new ItemStack(Items.ENDER_PEARL, 2), "Ender Perly", "2x s Curse of Vanishing"));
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
        // Druhá ruka (40)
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
        // Započítáme také druhou ruku
        ItemStack offhand = player.getOffhandItem();
        if (offhand.getItem() == Items.DIAMOND_ORE || offhand.getItem() == Items.DEEPSLATE_DIAMOND_ORE) {
            count += offhand.getCount();
        }
        return count;
    }

    private void removeOre(ServerPlayer player, int amount) {
        int remaining = amount;
        
        // Nejprve diamantová ruda
        for (int i = 0; i < 36 && remaining > 0; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.getItem() == Items.DIAMOND_ORE) {
                int toRemove = Math.min(stack.getCount(), remaining);
                stack.shrink(toRemove);
                remaining -= toRemove;
            }
        }
        // Diamantová ruda v druhé ruce
        ItemStack offhand = player.getOffhandItem();
        if (remaining > 0 && offhand.getItem() == Items.DIAMOND_ORE) {
            int toRemove = Math.min(offhand.getCount(), remaining);
            offhand.shrink(toRemove);
            remaining -= toRemove;
        }

        // Poté břidlicová diamantová ruda
        for (int i = 0; i < 36 && remaining > 0; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.getItem() == Items.DEEPSLATE_DIAMOND_ORE) {
                int toRemove = Math.min(stack.getCount(), remaining);
                stack.shrink(toRemove);
                remaining -= toRemove;
            }
        }
        // Břidlicová diamantová ruda v druhé ruce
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
