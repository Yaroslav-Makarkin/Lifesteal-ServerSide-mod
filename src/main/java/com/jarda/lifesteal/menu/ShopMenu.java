package com.jarda.lifesteal.menu;

import com.jarda.lifesteal.LifeSteal;
import com.jarda.lifesteal.config.CustomItemConfig;
import com.jarda.lifesteal.config.CustomItemDefinition;
import com.jarda.lifesteal.config.LifeStealConfig;
import com.jarda.lifesteal.data.PlayerDataManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;

import java.util.List;
import java.util.Optional;

public final class ShopMenu extends LockedGuiMenu {
    private static final int ROWS = 3;
    private static final int SLOT_STONE = 11;
    private static final int SLOT_DIRT = 15;
    private static final int SLOT_BACK = 22;

    private final ServerPlayer player;
    private final LifeStealConfig config;

    public ShopMenu(int containerId, ServerPlayer player, PlayerDataManager dataManager, LifeStealConfig config) {
        super(MenuType.GENERIC_9x3, containerId, player, ROWS, null);
        this.player = player;
        this.config = config;
        this.clickCallback = this::onClick;
        buildMenu();
    }

    private void buildMenu() {
        fillAllWithFiller();
        
        CustomItemConfig itemConfig = LifeSteal.getCustomItemConfig();
        
        // Shop header
        Optional<CustomItemDefinition> shopDef = itemConfig != null ? itemConfig.getItem("gui_shop") : Optional.empty();
        String shopName = "Obchod LifeSteal";
        List<String> shopLore = List.of("Platí Diamond Ore i Deepslate Diamond Ore.");
        int shopCmd = 1010;
        if (shopDef.isPresent()) {
            CustomItemDefinition def = shopDef.get();
            shopName = def.displayName();
            // Use every configured line: taking lore().get(0) silently dropped the
            // stone/dirt pricing lines and the click hint, so the header showed one
            // of three configured lines.
            if (!def.lore().isEmpty()) {
                shopLore = LoreText.substituteAll(def.lore(), LoreText.values(
                        "stone_amount", String.valueOf(config.getShopStoneAmount()),
                        "stone_price", String.valueOf(config.getShopStonePrice()),
                        "dirt_amount", String.valueOf(config.getShopDirtAmount()),
                        "dirt_price", String.valueOf(config.getShopDirtPrice())));
            }
            shopCmd = def.customModelData();
        }
        setItem(4, named(Items.EMERALD, shopName, shopLore, shopCmd));
        
        // Products - use config for amounts and prices
        setItem(SLOT_STONE, product(Items.STONE, config.getShopStoneAmount(), config.getShopStonePrice(), "Kámen"));
        setItem(SLOT_DIRT, product(Items.DIRT, config.getShopDirtAmount(), config.getShopDirtPrice(), "Hlína"));
        
        // Back button
        Optional<CustomItemDefinition> backDef = LifeSteal.getCustomItemConfig() != null ? LifeSteal.getCustomItemConfig().getItem("gui_back") : Optional.empty();
        String backName = "Zpět do hlavního menu";
        List<String> backLore = List.of("Informace o hráči a PvP sada.");
        int backCmd = 1013;
        if (backDef.isPresent()) {
            CustomItemDefinition def = backDef.get();
            backName = def.displayName();
            if (!def.lore().isEmpty()) {
                backLore = def.lore();
            }
        }
        setItem(SLOT_BACK, named(Items.ARROW, backName, backLore, backCmd));
        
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
        
        filler.set(DataComponents.CUSTOM_NAME, Component.literal(" "));
        filler.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of((float) fillerCmd), List.of(), List.of(), List.of()));
        for (int slot = 0; slot < ROWS * 9; slot++) setItem(slot, filler);
    }

    private ItemStack product(net.minecraft.world.item.Item item, int amount, int price, String name) {
        ItemStack stack = new ItemStack(item, amount);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name + " × " + amount).withStyle(ChatFormatting.WHITE));
        stack.set(DataComponents.LORE, new ItemLore(List.of(
                (Component) Component.literal("Cena: " + price + " Diamond Ore nebo Deepslate Diamond Ore").withStyle(ChatFormatting.GRAY),
                (Component) Component.literal("Levým kliknutím koupíš").withStyle(ChatFormatting.GREEN))));
        return stack;
    }

    private ItemStack named(net.minecraft.world.item.Item item, String name, List<String> lore, int customModelData) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        stack.set(DataComponents.LORE, new ItemLore(lore.stream()
                .map(line -> (Component) Component.literal(line).withStyle(ChatFormatting.GRAY))
                .toList()));
        if (customModelData > 0) {
            stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(List.of((float) customModelData), List.of(), List.of(), List.of()));
        }
        return stack;
    }

    private void onClick(ClickContext context) {
        if (context.getSlot() == SLOT_BACK) {
            MenuNavigation.openMain(player);
        } else if (context.getSlot() == SLOT_STONE) {
            purchase(Items.STONE, config.getShopStoneAmount(), config.getShopStonePrice(), "kamene");
        } else if (context.getSlot() == SLOT_DIRT) {
            purchase(Items.DIRT, config.getShopDirtAmount(), config.getShopDirtPrice(), "hlíny");
        }
    }

    private void purchase(net.minecraft.world.item.Item item, int amount, int price, String name) {
        if (countOre() < price) {
            player.sendSystemMessage(Component.literal("Nemáš dostatek rudy. Potřeba: " + price + ", máš: " + countOre()).withStyle(ChatFormatting.RED));
            return;
        }
        ItemStack[] storage = new ItemStack[36];
        for (int i = 0; i < storage.length; i++) storage[i] = player.getInventory().getItem(i);
        PurchasePlan plan = PurchasePlan.create(storage, player.getOffhandItem(), price, List.of(new ItemStack(item, amount)));
        if (plan == null) {
            player.sendSystemMessage(Component.literal("V inventáři není místo pro tento nákup.").withStyle(ChatFormatting.RED));
            return;
        }
        plan.apply(player.getInventory());
        player.sendSystemMessage(Component.literal("Koupeno " + amount + "× " + name + " za " + price + " rudy.").withStyle(ChatFormatting.GREEN));
        player.playSound(net.minecraft.sounds.SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);
    }

    private int countOre() {
        int count = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(Items.DIAMOND_ORE) || stack.is(Items.DEEPSLATE_DIAMOND_ORE)) count += stack.getCount();
        }
        ItemStack offhand = player.getOffhandItem();
        if (offhand.is(Items.DIAMOND_ORE) || offhand.is(Items.DEEPSLATE_DIAMOND_ORE)) count += offhand.getCount();
        return count;
    }
}
