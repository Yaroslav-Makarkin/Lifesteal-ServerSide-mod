package com.jarda.lifesteal.item;

import com.jarda.lifesteal.LifeSteal;
import com.jarda.lifesteal.config.LifeStealConfig;
import com.jarda.lifesteal.combat.HeartMath;
import com.jarda.lifesteal.data.PlayerDataManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.Level;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.Optional;

/**
 * Utility pro práci se srdci jako vanilla item s custom data komponentami.
 * Srdce je vanilla item (konfigurovatelné, default heart_of_the_sea) s markerem v CUSTOM_DATA.
 */
public class HeartItemUtil {

    private static final String HEART_MARKER_KEY = "lifesteal_heart";
    private static final String HEART_VALUE_KEY = "heart_value";

    private HeartItemUtil() {}

    /**
     * Vytvoří ItemStack srdce podle konfigurace.
     *
     * @param config konfigurace modu
     * @param value  počet srdcí (výchozí 1)
     * @return ItemStack s nastavenými datovými komponentami
     */
    public static ItemStack createHeart(LifeStealConfig config, int value) {
        Item heartItem = getHeartItem(config);
        ItemStack stack = new ItemStack(heartItem);
        
        CompoundTag tag = new CompoundTag();
        tag.putInt(HEART_VALUE_KEY, value);
        tag.putBoolean(HEART_MARKER_KEY, true);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        
        // CUSTOM_NAME: "Srdce" (barevné)
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Srdce").withStyle(ChatFormatting.LIGHT_PURPLE));
        
        // LORE: jeden český řádek
        ItemLore lore = new ItemLore(List.of(Component.literal("Zvýší tvé maximum zdraví při použití").withStyle(ChatFormatting.GRAY)));
        stack.set(DataComponents.LORE, lore);
        
        return stack;
    }

    /**
     * Vrací vanilla item pro srdce podle konfigurace.
     * Pokud item neexistuje, loguje varování a vrací heart_of_the_sea.
     */
    private static Item getHeartItem(LifeStealConfig config) {
        String heartItemId = config.getHeartItem();
        if (heartItemId == null || heartItemId.isBlank()) {
            heartItemId = "minecraft:heart_of_the_sea";
        }
        
        Identifier rl = Identifier.tryParse(heartItemId);
        if (rl == null) {
            LifeSteal.LOGGER.warn("Neplatné ID itemu pro srdce: '{}', používám výchozí: minecraft:heart_of_the_sea", heartItemId);
            return Items.HEART_OF_THE_SEA;
        }
        
        Optional<Item> itemOpt = BuiltInRegistries.ITEM.getOptional(rl);
        if (itemOpt.isEmpty()) {
            LifeSteal.LOGGER.warn("Item '{}' neexistuje v registru, používám výchozí: minecraft:heart_of_the_sea", heartItemId);
            return Items.HEART_OF_THE_SEA;
        }
        
        return itemOpt.get();
    }

    /**
     * Zkontroluje, zda je daný ItemStack srdcem (má marker v CUSTOM_DATA).
     */
    public static boolean isHeart(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        var customData = stack.get(DataComponents.CUSTOM_DATA);
        if (customData == null) {
            return false;
        }
        CompoundTag nbt = customData.copyTag();
        return nbt.contains(HEART_MARKER_KEY) && nbt.getBooleanOr(HEART_MARKER_KEY, false);
    }

    /**
     * Získá hodnotu srdce (kolik srdcí přidá).
     */
    public static int getHeartValue(ItemStack stack) {
        if (!isHeart(stack)) {
            return 1;
        }
        var customData = stack.get(DataComponents.CUSTOM_DATA);
        if (customData == null) {
            return 1;
        }
        CompoundTag nbt = customData.copyTag();
        return nbt.getInt(HEART_VALUE_KEY).orElse(1);
    }

    /**
     * Handler pro UseItemCallback - pravé kliknutí se srdcem.
     *
     * @param player hráč
     * @param hand   ruka (MAIN_HAND nebo OFF_HAND)
     * @param level  úroveň
     * @return InteractionResult
     */
    public static InteractionResult handleHeartUse(ServerPlayer player, InteractionHand hand, Level level) {
        ItemStack stack = player.getItemInHand(hand);
        
        if (!isHeart(stack)) {
            return InteractionResult.PASS;
        }
        
        // Pouze na serveru
        if (level.isClientSide()) {
            return InteractionResult.PASS;
        }

        PlayerDataManager dataManager = LifeSteal.getPlayerDataManager();
        if (dataManager == null) {
            return InteractionResult.PASS;
        }

        int heartValue = getHeartValue(stack);
        if (heartValue <= 0) {
            return InteractionResult.PASS;
        }

        // Získáme současné srdce hráče
        PlayerDataManager.PlayerData data = dataManager.get(player.getUUID());
        if (data == null) {
            return InteractionResult.PASS;
        }

        int maxHearts = dataManager.getConfig().getMaxHearts();
        int currentHearts = data.hearts;

        // Kontrola zda hráč už nemá maximum
        if (currentHearts >= maxHearts) {
            player.sendSystemMessage(Component.literal("Již máš maximum srdcí (" + maxHearts + ")!").withStyle(ChatFormatting.RED));
            return InteractionResult.FAIL; // Neconsumuje, ale zabrání dalším akcím (např. umístění bloku)
        }

        // Přidáme srdce (oříznuto na maximum)
        int newHearts = HeartMath.add(currentHearts, heartValue, dataManager.getConfig().getMinHearts(), maxHearts);
        int actualGain = newHearts - currentHearts;
        
        if (actualGain > 0) {
            // Konzumujeme přesně 1 item ze stacku
            stack.shrink(1);
            
            dataManager.setHearts(player.getUUID(), newHearts);
            dataManager.applyMaxHealth(player);
            
            player.sendSystemMessage(Component.literal("Přidáno " + actualGain + " srdce. Celkem: " + newHearts).withStyle(ChatFormatting.GREEN));
            
            // Zvuk konzumace
            player.playSound(net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, 1.0f, 1.0f);
            
            return InteractionResult.SUCCESS;
        }

        return InteractionResult.PASS;
    }
}
