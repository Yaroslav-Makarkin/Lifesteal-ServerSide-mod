package com.jarda.lifesteal.menu;

import com.jarda.lifesteal.LifeSteal;
import com.jarda.lifesteal.config.CustomItemConfig;
import com.jarda.lifesteal.config.CustomItemDefinition;
import com.jarda.lifesteal.config.LifeStealConfig;
import com.jarda.lifesteal.data.PlayerDataManager;
import com.jarda.lifesteal.event.WeeklyEvent;
import com.jarda.lifesteal.event.WeeklyEventManager;
import com.jarda.lifesteal.item.HeartItemUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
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
    private static final int SLOT_HEARTS = 2;
    private static final int SLOT_KILLS = 4;
    private static final int SLOT_DEATHS = 6;

    // Řada 0: aktivní event (levé horní rohu)
    private static final int SLOT_EVENT_INFO = 0;

    private static final int SLOT_SHOP_BUTTON = 13;

    // Řada 2: tlačítko sady
    private static final int SLOT_KIT_BUTTON = 22;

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

        // Řada 0: informace o hráči
        buildInfoSection();

        // Řada 0: aktivní event
        buildEventSection();

        // Řada 1: navigace do obchodu
        buildShopSection();

        // Řada 2: nákupní akce
        buildKitSection();

        refreshAll();
    }

    private void fillAllWithFiller() {
        CustomItemConfig itemConfig = LifeSteal.getCustomItemConfig();
        Optional<CustomItemDefinition> fillerDef = itemConfig != null ? itemConfig.getItem("gui_filler") : Optional.empty();
        
        Item item = BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace("black_stained_glass_pane"));
        ItemStack filler = new ItemStack(item != null ? item : Items.GLASS_PANE);
        filler.set(DataComponents.CUSTOM_NAME, Component.literal(" "));
        
        int fillerCmd = 1012;
        if (fillerDef.isPresent()) {
            fillerCmd = fillerDef.get().customModelData();
        }
        filler.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of((float) fillerCmd), List.of(), List.of(), List.of()));
        for (int i = 0; i < SIZE; i++) {
            setItem(i, filler);
        }
    }

    private void buildInfoSection() {
        PlayerDataManager.PlayerData data = dataManager.get(player.getUUID());
        if (data == null) return;

        CustomItemConfig itemConfig = LifeSteal.getCustomItemConfig();
        
        // Srdce - slot 2
        Optional<CustomItemDefinition> heartsDef = itemConfig != null ? itemConfig.getItem("gui_hearts") : Optional.empty();
        ItemStack heartsStack = new ItemStack(Items.REDSTONE);
        String heartsName = "Srdce: " + data.hearts;
        String heartsLore = "Tvůj aktuální počet srdcí";
        int heartsCmd = 1016;
        if (heartsDef.isPresent()) {
            CustomItemDefinition def = heartsDef.get();
            heartsName = def.displayName().replace("{value}", String.valueOf(data.hearts));
            heartsLore = def.lore().isEmpty() ? "Tvůj aktuální počet srdcí" : def.lore().get(0);
            heartsCmd = def.customModelData();
        }
        heartsStack.set(DataComponents.CUSTOM_NAME, Component.literal(heartsName).withStyle(ChatFormatting.RED));
        heartsStack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal(heartsLore).withStyle(ChatFormatting.GRAY))));
        heartsStack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of((float) heartsCmd), List.of(), List.of(), List.of()));
        setItem(SLOT_HEARTS, heartsStack);

        // Zabití - slot 4
        Optional<CustomItemDefinition> killsDef = itemConfig != null ? itemConfig.getItem("gui_kills") : Optional.empty();
        ItemStack killsStack = new ItemStack(Items.DIAMOND_SWORD);
        String killsName = "Zabití: " + data.kills;
        String killsLore = "Počet zabitých hráčů";
        int killsCmd = 1014;
        if (killsDef.isPresent()) {
            CustomItemDefinition def = killsDef.get();
            killsName = def.displayName().replace("{value}", String.valueOf(data.kills));
            killsLore = def.lore().isEmpty() ? "Počet zabitých hráčů" : def.lore().get(0);
            killsCmd = def.customModelData();
        }
        killsStack.set(DataComponents.CUSTOM_NAME, Component.literal(killsName).withStyle(ChatFormatting.GREEN));
        killsStack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal(killsLore).withStyle(ChatFormatting.GRAY))));
        killsStack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of((float) killsCmd), List.of(), List.of(), List.of()));
        setItem(SLOT_KILLS, killsStack);

        // Smrti - slot 6 - BONE with CMD 1015 (matches resource pack)
        Optional<CustomItemDefinition> deathsDef = itemConfig != null ? itemConfig.getItem("gui_deaths") : Optional.empty();
        ItemStack deathsStack = new ItemStack(Items.BONE);
        String deathsName = "Smrti: " + data.deaths;
        String deathsLore = "Počet smrtí";
        int deathsCmd = 1015;
        if (deathsDef.isPresent()) {
            CustomItemDefinition def = deathsDef.get();
            deathsName = def.displayName().replace("{value}", String.valueOf(data.deaths));
            deathsLore = def.lore().isEmpty() ? "Počet smrtí" : def.lore().get(0);
            deathsCmd = def.customModelData();
        }
        deathsStack.set(DataComponents.CUSTOM_NAME, Component.literal(deathsName).withStyle(ChatFormatting.RED));
        deathsStack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal(deathsLore).withStyle(ChatFormatting.GRAY))));
        deathsStack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of((float) deathsCmd), List.of(), List.of(), List.of()));
        setItem(SLOT_DEATHS, deathsStack);
    }

    private void buildEventSection() {
        WeeklyEventManager eventManager = LifeSteal.getWeeklyEventManager();
        if (eventManager == null) return;

        Optional<WeeklyEventManager.ActiveEvent> activeEvent = eventManager.getActiveEvent();
        if (activeEvent.isEmpty()) {
            // No active event - slot remains filler
            return;
        }

        WeeklyEventManager.ActiveEvent event = activeEvent.get();
        WeeklyEvent weeklyEvent = event.getEvent();
        
        long currentTick = player.level().getServer().getTickCount();
        long remainingTicks = event.getRemainingTicks(currentTick);
        long durationTicks = event.getDurationTicks();

        // Format remaining time
        String timeStr;
        if (durationTicks <= 0) {
            timeStr = "Neomezeno";
        } else if (remainingTicks <= 0) {
            timeStr = "Vypršelo";
        } else {
            long remainingSeconds = remainingTicks / 20;
            long hours = remainingSeconds / 3600;
            long minutes = (remainingSeconds % 3600) / 60;
            long seconds = remainingSeconds % 60;
            if (hours > 0) {
                timeStr = hours + "h " + minutes + "m";
            } else if (minutes > 0) {
                timeStr = minutes + "m " + seconds + "s";
            } else {
                timeStr = seconds + "s";
            }
        }

        CustomItemConfig itemConfig = LifeSteal.getCustomItemConfig();
        Optional<CustomItemDefinition> eventDef = itemConfig != null ? itemConfig.getItem("gui_event") : Optional.empty();
        
        // Use a clock/item frame as default icon for events
        ItemStack eventStack = new ItemStack(Items.CLOCK);
        String eventName = "§6" + weeklyEvent.getDisplayName();
        List<String> eventLore = List.of(
                "§7" + weeklyEvent.getDescription(),
                "§eZbývá: §a" + timeStr);
        int eventCmd = 1017; // Default custom model data for event

        if (eventDef.isPresent()) {
            CustomItemDefinition def = eventDef.get();
            eventName = "§6" + def.displayName().replace("{name}", weeklyEvent.getDisplayName());
            // Lore is rendered one Component per line. The previous code joined the
            // configured lines with "\n" into a single Component, so a multi-line
            // event entry did not render as separate lines.
            if (!def.lore().isEmpty()) {
                eventLore = LoreText.substituteAll(def.lore(), LoreText.values(
                        "name", weeklyEvent.getDisplayName(),
                        "description", weeklyEvent.getDescription(),
                        "time", timeStr));
            }
            eventCmd = def.customModelData();
            // Try to get item from custom item definition if specified
            if (!def.baseItem().isEmpty()) {
                Optional<Item> itemOpt = def.getBaseItem();
                if (itemOpt.isPresent()) {
                    eventStack = new ItemStack(itemOpt.get());
                }
            }
        }

        eventStack.set(DataComponents.CUSTOM_NAME, Component.literal(eventName).withStyle(ChatFormatting.GOLD));
        eventStack.set(DataComponents.LORE, new ItemLore(eventLore.stream()
                .map(line -> (Component) Component.literal(line).withStyle(ChatFormatting.GRAY))
                .toList()));
        eventStack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of((float) eventCmd), List.of(), List.of(), List.of()));
        setItem(SLOT_EVENT_INFO, eventStack);
    }

    private void buildShopSection() {
        CustomItemConfig itemConfig = LifeSteal.getCustomItemConfig();
        Optional<CustomItemDefinition> shopDef = itemConfig != null ? itemConfig.getItem("gui_shop") : Optional.empty();
        
        ItemStack shopButton = new ItemStack(Items.EMERALD);
        String shopName = "Obchod";
        List<String> shopLore = List.of(
            "Kámen: " + config.getShopStoneAmount() + " za " + config.getShopStonePrice() + " rudy",
            "Hlína: " + config.getShopDirtAmount() + " za " + config.getShopDirtPrice() + " rudy",
            "Levým kliknutím otevřeš obchod"
        );
        int shopCmd = 1010;
        
        if (shopDef.isPresent()) {
            CustomItemDefinition def = shopDef.get();
            shopName = def.displayName();
            shopLore = LoreText.substituteAll(def.lore(), LoreText.values(
                    "stone_amount", String.valueOf(config.getShopStoneAmount()),
                    "stone_price", String.valueOf(config.getShopStonePrice()),
                    "dirt_amount", String.valueOf(config.getShopDirtAmount()),
                    "dirt_price", String.valueOf(config.getShopDirtPrice())));
            shopCmd = def.customModelData();
        }
        
        shopButton.set(DataComponents.CUSTOM_NAME, Component.literal(shopName).withStyle(ChatFormatting.GREEN));
        shopButton.set(DataComponents.LORE, new ItemLore(shopLore.stream()
                .map(line -> (Component) Component.literal(line).withStyle(ChatFormatting.GRAY))
                .toList()));
        shopButton.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of((float) shopCmd), List.of(), List.of(), List.of()));
        setItem(SLOT_SHOP_BUTTON, shopButton);
    }

    private void buildKitSection() {
        CustomItemConfig itemConfig = LifeSteal.getCustomItemConfig();
        Optional<CustomItemDefinition> kitDef = itemConfig != null ? itemConfig.getItem("gui_kit") : Optional.empty();
        
        int kitPrice = config.getKitPrice();
        ItemStack kitButton = new ItemStack(Items.NETHER_STAR);
        String kitName = "Koupit PvP Kit";
        List<String> kitLore = List.of(
            "Obsah: železná zbroj, diamantový meč,",
            "1x zlaté jablko, 2x ender perla",
            "Vše s Curse of Vanishing + enchanty",
            "Cena: " + kitPrice + "x Diamond Ore / Deepslate Diamond Ore"
        );
        int kitCmd = 1011;
        
        if (kitDef.isPresent()) {
            CustomItemDefinition def = kitDef.get();
            kitName = def.displayName();
            kitLore = LoreText.substituteAll(def.lore(),
                    LoreText.values("kit_price", String.valueOf(kitPrice)));
            kitCmd = def.customModelData();
        }
        
        kitButton.set(DataComponents.CUSTOM_NAME, Component.literal(kitName).withStyle(ChatFormatting.LIGHT_PURPLE));
        kitButton.set(DataComponents.LORE, new ItemLore(kitLore.stream()
                .map(line -> (Component) Component.literal(line).withStyle(ChatFormatting.GRAY))
                .toList()));
        kitButton.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of((float) kitCmd), List.of(), List.of(), List.of()));
        setItem(SLOT_KIT_BUTTON, kitButton);
    }

    private void onClick(ClickContext context) {
        int slot = context.getSlot();

        // Ignorujeme kliknutí na výplň a hlavičky
        if (isFillerSlot(slot)) {
            return;
        }

        if (slot == SLOT_SHOP_BUTTON) {
            MenuNavigation.openShop(player);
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
               slot != SLOT_SHOP_BUTTON &&
               slot != SLOT_KIT_BUTTON;
    }

    private void handleKitPurchase() {
        // Zkontrolujeme, zda hráč už sadu má (inventář, zbroj, druhá ruka)
        if (hasKitItems(player)) {
            player.sendSystemMessage(Component.literal("Už máš PvP kit v inventáři, zbroji nebo offhandu!").withStyle(ChatFormatting.RED));
            player.playSound(net.minecraft.sounds.SoundEvents.VILLAGER_NO, 1.0f, 1.0f);
            return;
        }

        int kitPrice = config.getKitPrice();
        List<ItemStack> kit = List.of(
                createEnchantedArmor(Items.IRON_BOOTS, "Kit Boots", "Iron boots with Protection I"),
                createEnchantedArmor(Items.IRON_LEGGINGS, "Kit Leggings", "Iron leggings with Protection I"),
                createEnchantedArmor(Items.IRON_CHESTPLATE, "Kit Chestplate", "Iron chestplate with Protection I"),
                createEnchantedArmor(Items.IRON_HELMET, "Kit Helmet", "Iron helmet with Protection I"),
                createEnchantedSword(Items.DIAMOND_SWORD, "Kit Sword", "Diamond sword with Sharpness I"),
                createKitItem(new ItemStack(Items.GOLDEN_APPLE), "Golden Apple", "Curse of Vanishing"),
                createKitItem(new ItemStack(Items.ENDER_PEARL, 2), "Ender Pearls", "2x Curse of Vanishing"));
        ItemStack[] storage = new ItemStack[36];
        for (int i = 0; i < storage.length; i++) storage[i] = player.getInventory().getItem(i);
        PurchasePlan plan = PurchasePlan.create(storage, player.getOffhandItem(), kitPrice, kit);
        if (plan == null) {
            String message = countOre(player) < kitPrice
                    ? "Not enough Diamond Ore. Required: " + kitPrice + ", available: " + countOre(player)
                    : "Your inventory has no room for the complete PvP kit.";
            player.sendSystemMessage(Component.literal(message).withStyle(ChatFormatting.RED));
            player.playSound(net.minecraft.sounds.SoundEvents.VILLAGER_NO, 1.0f, 1.0f);
            return;
        }
        plan.apply(player.getInventory());
        player.sendSystemMessage(Component.literal("PvP kit purchased for " + kitPrice + " ore.").withStyle(ChatFormatting.GREEN));
        player.playSound(net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 1.0f, 1.0f);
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

}
