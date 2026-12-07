package com.jarda.lifesteal.event;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.jarda.lifesteal.LifeSteal;
import com.jarda.lifesteal.config.CustomItemConfig;
import com.jarda.lifesteal.config.CustomItemDefinition;
import com.jarda.lifesteal.config.LifeStealConfig;
import com.jarda.lifesteal.item.HeartItemUtil;
import com.jarda.lifesteal.item.LavaFishingItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lava Fishing Weekly Event.
 * Allows players to fish in source lava in the Nether for special rewards.
 */
public class LavaFishingEvent implements WeeklyEvent {

    private static final Logger LOGGER = LoggerFactory.getLogger("lifesteal-lavafishing");

    // Event identification
    public static final String EVENT_ID = "lava_fishing";
    public static final String DISPLAY_NAME = "Lavové Rybaření";
    public static final String DESCRIPTION = "Rybaření v lávě v Netheru pro unikátní odměny.";

    // Default duration: 30 hours (Saturday 15:00 - Sunday 21:00 = 30 hours)
    private static final long DEFAULT_DURATION_TICKS = 30L * 60L * 60L * 20L;

    // Bite window: exactly 2 seconds = 40 ticks
    public static final int BITE_WINDOW_TICKS = 40;

    // Fixed wait time before bite: 1200 ticks = 60 seconds
    private static final long FIXED_WAIT_TICKS = 1200L;

    // Enchantment ID
    private static final Identifier LUCK_OF_THE_LAVA_ID = Identifier.parse("lifesteal:luck_of_the_lava");

    // Loot items with their rarities
    enum Rarity {
        COMMON, RARE, EPIC, LEGENDARY
    }

    // Loot item entries
    private record LootEntry(Item item, Rarity rarity) {}

    // Configuration
    private volatile LifeStealConfig config;
    private Path statePath;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    // Active state
    private final Map<UUID, ActiveHook> activeHooks = new ConcurrentHashMap<>();
    private long eventStartTick;
    private UUID runId;

    public LavaFishingEvent(LifeStealConfig config) {
        this.config = config;
    }

    /**
     * Applies a reloaded configuration without restarting the server.
     */
    public void setConfig(LifeStealConfig config) {
        if (config == null) {
            throw new IllegalArgumentException("Konfigurace nesmí být null");
        }
        this.config = config;
    }

    @Override
    public String getId() {
        return EVENT_ID;
    }

    @Override
    public String getDisplayName() {
        return DISPLAY_NAME;
    }

    @Override
    public String getDescription() {
        return DESCRIPTION;
    }

    @Override
    public long getDefaultDurationTicks() {
        return DEFAULT_DURATION_TICKS;
    }

    @Override
    public void initialize(MinecraftServer server) {
        // Register custom enchantment
        registerEnchantment(server);
        LOGGER.info("Lava Fishing event initialized");
    }

    @Override
    public void onStart(MinecraftServer server, WeeklyEventContext context) {
        this.eventStartTick = context.getStartTick();
        this.runId = context.getRunId();

        // Announce event start to all players
        Component message = Component.literal("§6[Lava Fishing] §aEvent spuštěn! §7Rybaření v lávě v Netheru je nyní aktivní do " + formatTimeRemaining(context.getDurationTicks()) + ".")
                .withStyle(ChatFormatting.GOLD);
        server.getPlayerList().broadcastSystemMessage(message, false);

        LOGGER.info("Lava Fishing event started (runId={})", runId);
    }

    @Override
    public void onTick(MinecraftServer server, WeeklyEventContext context, long currentTick) {
        // Check for expired hooks and process bite windows
        processActiveHooks(server, currentTick);
    }

    @Override
    public void onStop(MinecraftServer server, WeeklyEventContext context, StopReason reason) {
        // Clear all active hooks
        activeHooks.clear();

        // Announce event end
        String reasonText = switch (reason) {
            case COMPLETED -> "doba trvání vypršela";
            case CANCELLED -> "byl zrušen adminem";
            case SERVER_SHUTDOWN -> "server se vypíná";
            case ERROR -> "došlo k chybě";
            case SUPERSEDED -> "byl spuštěn jiný event";
        };

        Component message = Component.literal("§6[Lava Fishing] §cEvent ukončen: §7" + reasonText + ".")
                .withStyle(ChatFormatting.RED);
        server.getPlayerList().broadcastSystemMessage(message, false);

        LOGGER.info("Lava Fishing event stopped (runId={}, reason={})", runId, reason);
    }

    @Override
    public boolean canStart(MinecraftServer server, WeeklyEventContext context) {
        // Can always start if no other event is running
        return true;
    }

    @Override
    public Object saveState() {
        JsonObject state = new JsonObject();
        state.addProperty("eventStartTick", eventStartTick);
        if (runId != null) {
            state.addProperty("runId", runId.toString());
        }

        // Save active hooks state
        JsonObject hooksJson = new JsonObject();
        for (Map.Entry<UUID, ActiveHook> entry : activeHooks.entrySet()) {
            JsonObject hookJson = new JsonObject();
            hookJson.addProperty("playerUuid", entry.getKey().toString());
            hookJson.addProperty("hookId", entry.getValue().hookId());
            hookJson.addProperty("biteStartTick", entry.getValue().biteStartTick());
            hookJson.addProperty("hookX", entry.getValue().hookPos().getX());
            hookJson.addProperty("hookY", entry.getValue().hookPos().getY());
            hookJson.addProperty("hookZ", entry.getValue().hookPos().getZ());
            hooksJson.add(entry.getKey().toString(), hookJson);
        }
        state.add("activeHooks", hooksJson);

        return state;
    }

    @Override
    public void loadState(Object state) {
        if (state == null) return;

        JsonObject stateObj = (JsonObject) state;
        if (stateObj.has("eventStartTick")) {
            this.eventStartTick = stateObj.get("eventStartTick").getAsLong();
        }
        if (stateObj.has("runId")) {
            this.runId = UUID.fromString(stateObj.get("runId").getAsString());
        }

        // Note: We don't restore active hooks on restart - they are lost
        // Players will need to recast their lines
        if (stateObj.has("activeHooks")) {
            LOGGER.info("Lava Fishing: active hooks not restored on restart (players must recast)");
        }
    }

    // ===== Core Logic =====

    /**
     * Check if a player can use lava fishing at their current position.
     */
    public boolean canLavaFish(ServerPlayer player) {
        if (player.level().dimension() != Level.NETHER) {
            return false;
        }

        FishingHook hook = player.fishing;
        if (hook == null) {
            return false;
        }

        // Check if hook is in source lava in the Nether
        BlockPos hookPos = hook.blockPosition();
        BlockState state = player.level().getBlockState(hookPos);
        if (!state.is(Blocks.LAVA)) {
            return false;
        }

        // Must be source lava (level 0 for LiquidBlock)
        if (state.getBlock() instanceof LiquidBlock liquid) {
            int level = state.getValue(LiquidBlock.LEVEL);
            return level == 0;
        }

        return false;
    }

    /**
     * Get the current server tick count from a player.
     * Uses the server's tick count for consistent timing across the event.
     */
    private static long getServerTick(ServerPlayer player) {
        return player.level().getServer().getTickCount();
    }

    /**
     * Called when a player casts a fishing rod.
     */
    public void onFishingCast(ServerPlayer player) {
        if (!canLavaFish(player)) {
            return;
        }

        FishingHook hook = player.fishing;
        if (hook == null) {
            return;
        }

        // Schedule first bite: fixed wait time 1200 ticks (60 seconds)
        // Lure does NOT affect this (requirement)
        // Use SERVER tick count for consistent timing with event tick loop
        long currentTick = getServerTick(player);
        long nextBiteTick = currentTick + FIXED_WAIT_TICKS;

        // Register this hook for lava fishing
        // Use -1 as sentinel for "no active bite" (biteStartTick)
        ActiveHook activeHook = new ActiveHook(
                player.getUUID(),
                hook.getId(),
                hook.blockPosition(),
                -1,  // -1 means no active bite window
                nextBiteTick
        );
        activeHooks.put(player.getUUID(), activeHook);

        LOGGER.debug("Player {} started lava fishing (hookId={}, first bite in {} ticks)", player.getName().getString(), hook.getId(), FIXED_WAIT_TICKS);
    }

    /**
     * Called when a player reels in their fishing rod.
     */
    public InteractionResult onFishingReel(ServerPlayer player) {
        ActiveHook activeHook = activeHooks.get(player.getUUID());
        if (activeHook == null) {
            return InteractionResult.PASS; // Not lava fishing
        }

        // Check if we're in a bite window
        // Use SERVER tick count for consistent timing
        long currentTick = getServerTick(player);
        if (activeHook.biteStartTick() >= 0) {
            long elapsed = currentTick - activeHook.biteStartTick();
            if (elapsed <= BITE_WINDOW_TICKS) {
                // Successful reel-in!
                giveLoot(player);
                activeHooks.remove(player.getUUID());
                return InteractionResult.SUCCESS;
            } else {
                // Missed the window
                player.sendSystemMessage(Component.literal("§cThe loot escaped!")
                        .withStyle(ChatFormatting.RED));
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.NOTE_BLOCK_BASS, SoundSource.PLAYERS, 1.0F, 0.8F);
                activeHooks.remove(player.getUUID());
                return InteractionResult.SUCCESS;
            }
        }

        // Reeled in too early - no bite yet, just let vanilla handle it
        return InteractionResult.PASS;
    }

    /**
     * Called each tick to update active hooks.
     * Package-private for testing.
     */
    void processActiveHooks(MinecraftServer server, long currentTick) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ActiveHook activeHook = activeHooks.get(player.getUUID());
            if (activeHook == null) {
                continue;
            }

            // Verify player is still valid for lava fishing
            if (!canLavaFish(player)) {
                activeHooks.remove(player.getUUID());
                continue;
            }

            FishingHook hook = player.fishing;
            if (hook == null) {
                activeHooks.remove(player.getUUID());
                continue;
            }

            // Check if it's time for a bite (and no active bite window)
            // currentTick is already server tick count from WeeklyEventManager
            if (activeHook.biteStartTick() == -1 && activeHook.nextBiteTick() > 0 && currentTick >= activeHook.nextBiteTick()) {
                // Trigger a bite
                onBite(player, hook, currentTick);
                continue;
            }

            // Check if bite window expired
            if (activeHook.biteStartTick() >= 0) {
                long elapsed = currentTick - activeHook.biteStartTick();
                if (elapsed > BITE_WINDOW_TICKS) {
                    // Missed the window
                    player.sendSystemMessage(Component.literal("§cThe loot escaped!")
                            .withStyle(ChatFormatting.RED));
                    player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                            SoundEvents.NOTE_BLOCK_BASS, SoundSource.PLAYERS, 1.0F, 0.8F);
                    activeHooks.remove(player.getUUID());
                }
            }
        }
    }

    /**
     * Called when a bite occurs on a lava fishing hook.
     * This is called from the event's processActiveHooks when a bite is scheduled.
     */
    public void onBite(ServerPlayer player, FishingHook hook, long currentTick) {
        ActiveHook activeHook = activeHooks.get(player.getUUID());
        if (activeHook == null) {
            return;
        }

        // Create a new ActiveHook with updated biteStartTick since records are immutable
        // nextBiteTick = 0 because hook will be removed after bite window (success or miss)
        activeHooks.put(player.getUUID(), new ActiveHook(
                activeHook.playerUuid(),
                activeHook.hookId(),
                activeHook.hookPos(),
                currentTick,  // Set biteStartTick to current SERVER tick
                0
        ));

        // Visual and audio feedback - distinct bite notification sound
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 1.0F, 1.0F);

        // Particles: splash at hook position
        Vec3 hookPos = hook.position();
        player.level().sendParticles(ParticleTypes.SPLASH, hookPos.x, hookPos.y, hookPos.z, 10, 0.0, 0.0, 0.0, 1.0);

        LOGGER.debug("Bite detected for player {} (hookId={})", player.getName().getString(), hook.getId());
    }

    /**
     * Give loot to the player based on rarity probabilities.
     * Returns the rarity of the caught item for effects.
     */
    private Rarity giveLoot(ServerPlayer player) {
        // Determine enchantment level
        ItemStack rod = player.getMainHandItem();
        int luckLevel = getLuckOfTheLavaLevel(player, rod);

        // Calculate probabilities based on enchantment level
        double[] probs = calculateProbabilities(luckLevel);

        // Roll for rarity
        double roll = player.getRandom().nextDouble();
        Rarity rarity = Rarity.COMMON;
        double cumulative = 0.0;
        for (int i = 0; i < probs.length; i++) {
            cumulative += probs[i];
            if (roll < cumulative) {
                rarity = Rarity.values()[i];
                break;
            }
        }

        // Select random item from rarity
        ItemStack loot = getRandomLoot(rarity, player.getRandom(), player);

        // Resolve the display name while the loot stack still carries its components
        String catchName = lootDisplayName(loot);

        // Deliver to inventory (add mutates the stack to the part it could not store)
        player.getInventory().add(loot);
        if (!loot.isEmpty()) {
            // Inventory full - drop at feet
            player.drop(loot, false, net.minecraft.util.Prediction.SERVER_ONLY);
            player.sendSystemMessage(Component.literal("§cInventář je plný! Položka upuštěna u nohou.")
                    .withStyle(ChatFormatting.RED));
        } else {
            // Send rarity-specific catch message with correct formatting
            sendCatchMessage(player, catchName, rarity);
            
            // Play rarity-specific catch sound and particles
            playCatchEffects(player, rarity);
        }

        return rarity;
    }

    /**
     * Resolves the display name of a caught item.
     *
     * Custom loot is created from a {@link CustomItemDefinition} which never sets
     * {@code CUSTOM_NAME}, so {@code getHoverName()} returns the vanilla base item
     * name ("Netherite Ingot", "Enchanted Book") instead of the configured one
     * ("FireNegrit Zlato", "Kouzelná Kniha: Štěstí Lavy") and the catch message
     * named the wrong item. Vanilla common loot has no definition and keeps its
     * own translated name.
     */
    private String lootDisplayName(ItemStack loot) {
        String type = LavaFishingItems.getLavaFishingItemType(loot);
        if (type == null) {
            return loot.getHoverName().getString();
        }
        CustomItemConfig config = LifeSteal.getCustomItemConfig();
        if (config != null) {
            Optional<CustomItemDefinition> def = config.getItem(type);
            if (def.isPresent() && !def.get().displayName().isBlank()) {
                return def.get().displayName();
            }
        }
        return loot.getHoverName().getString();
    }

    /**
     * Send catch message with rarity-appropriate formatting and label.
     */
    private void sendCatchMessage(ServerPlayer player, String itemName, Rarity rarity) {
        Component message = switch (rarity) {
            case COMMON -> Component.literal("§7You caught: §r" + itemName);
            case RARE -> Component.literal("§9RARE! §rYou caught: §r" + itemName);
            case EPIC -> Component.literal("§dEPIC! §rYou caught: §r" + itemName);
            case LEGENDARY -> Component.literal("§6LEGENDARY! §rYou caught: §r" + itemName);
        };

        player.sendSystemMessage(message);
    }

    /**
     * Play rarity-specific catch sound and particle effects.
     */
    private void playCatchEffects(ServerPlayer player, Rarity rarity) {
        double x = player.getX();
        double y = player.getY();
        double z = player.getZ();
        
        switch (rarity) {
            case COMMON -> {
                // Minimal: just the standard retrieve sound
                player.level().playSound(null, x, y, z,
                        SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.PLAYERS, 1.0F, 1.0F);
                // No extra particles
            }
            case RARE -> {
                // Satisfying item sound + small particle burst
                player.level().playSound(null, x, y, z,
                        SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 1.0F, 1.2F);
                // Small blue particle burst
                player.level().sendParticles(ParticleTypes.ENCHANT, x, y + 1.0, z, 15, 0.3, 0.3, 0.3, 0.1);
            }
            case EPIC -> {
                // Distinct reward sound + impressive particle burst
                player.level().playSound(null, x, y, z,
                        SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 1.0F, 1.0F);
                // Purple particle burst with end rod particles
                player.level().sendParticles(ParticleTypes.END_ROD, x, y + 1.0, z, 30, 0.5, 0.5, 0.5, 0.2);
                player.level().sendParticles(ParticleTypes.ENCHANT, x, y + 1.0, z, 20, 0.4, 0.4, 0.4, 0.1);
            }
            case LEGENDARY -> {
                // Special celebration sound + multiple particle types, larger burst
                player.level().playSound(null, x, y, z,
                        SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1.0F, 1.0F);
                // Multiple particle types for legendary feel
                player.level().sendParticles(ParticleTypes.END_ROD, x, y + 1.0, z, 50, 0.8, 0.8, 0.8, 0.3);
                player.level().sendParticles(ParticleTypes.ENCHANT, x, y + 1.0, z, 40, 0.6, 0.6, 0.6, 0.2);
                player.level().sendParticles(ParticleTypes.FIREWORK, x, y + 1.0, z, 10, 0.4, 0.4, 0.4, 0.1);
                player.level().sendParticles(ParticleTypes.HAPPY_VILLAGER, x, y + 1.0, z, 20, 0.5, 0.5, 0.5, 0.1);
            }
        }
    }

    /**
     * Get the level of Luck of the Lava enchantment on the fishing rod.
     * Package-private for testing.
     */
    int getLuckOfTheLavaLevel(ServerPlayer player, ItemStack rod) {
        if (rod.isEmpty()) return 0;

        // The enchantment lives in the item's custom data (no datapack entry exists)
        return LuckOfTheLavaEnchantment.getLevel(rod);
    }

    /**
     * Calculate probabilities based on enchantment level.
     * Returns array [COMMON, RARE, EPIC, LEGENDARY]
     * Package-private for testing.
     */
    double[] calculateProbabilities(int level) {
        double[] base = {0.60, 0.25, 0.10, 0.05}; // Level 0
        double[] level1 = {0.57, 0.25, 0.12, 0.06};
        double[] level2 = {0.54, 0.25, 0.14, 0.07};
        double[] level3 = {0.51, 0.25, 0.16, 0.08};

        return switch (level) {
            case 1 -> level1;
            case 2 -> level2;
            case 3 -> level3;
            default -> base;
        };
    }

    /**
     * Get random loot item for the given rarity.
     * Package-private for testing.
     */
    ItemStack getRandomLoot(Rarity rarity, RandomSource random, ServerPlayer player) {
        return switch (rarity) {
            case COMMON -> {
                // Common: magma_cream, blaze_powder, magma_block (vanilla items, no custom data needed)
                Item item = switch (random.nextInt(3)) {
                    case 0 -> Items.MAGMA_CREAM;
                    case 1 -> Items.BLAZE_POWDER;
                    default -> Items.MAGMA_BLOCK;
                };
                yield new ItemStack(item);
            }
            case RARE -> new ItemStack(Items.OBSIDIAN);
            case EPIC -> {
                // Epic: FireNegrit Ingot, FireNegrit Upgrade Smithing Template, Concentrated Lava Ball
                ItemStack stack = switch (random.nextInt(3)) {
                    case 0 -> LavaFishingItems.createFireNegritIngot();
                    case 1 -> LavaFishingItems.createFireNegritUpgradeSmithingTemplate();
                    default -> LavaFishingItems.createConcentratedLavaBall();
                };
                yield stack;
            }
            case LEGENDARY -> {
                // Legendary: Luck of the Lava Book (enchanted book with custom data)
                ItemStack book = LavaFishingItems.createLuckOfTheLavaBook();
                // Apply Luck of the Lava enchantment (server-side logic)
                applyLuckOfTheLavaToBook(book, player, random);
                yield book;
            }
        };
    }

    /**
     * Apply Luck of the Lava enchantment to an enchanted book.
     * Random level 1-3.
     * This is handled server-side without custom enchantment registry entry.
     */
    private void applyLuckOfTheLavaToBook(ItemStack book, ServerPlayer player, RandomSource random) {
        int level = random.nextInt(3) + 1; // Level 1-3
        // Merge into the existing custom data so the book keeps its custom item identity
        LuckOfTheLavaEnchantment.setLevel(book, level);
    }

    // ===== Helper Methods =====

    private String formatTimeRemaining(long ticks) {
        long seconds = ticks / 20;
        long hours = seconds / 3600;
        long minutes = (seconds % 3600) / 60;
        if (hours > 0) {
            return hours + "h " + minutes + "m";
        }
        return minutes + "m";
    }

    private void registerEnchantment(MinecraftServer server) {
        // Enchantment registration happens at mod initialization via DeferredRegister
        // This is just a placeholder for any server-side setup needed
        LOGGER.debug("Lava Fishing enchantment registration check");
    }

    // ===== Active Hook Tracking =====

    /**
     * Active hook tracking data.
     * Package-private for access from mixin.
     * biteStartTick: -1 = no active bite, >=0 = tick when bite started
     * nextBiteTick: 0 = no scheduled bite, >0 = tick when next bite should occur
     */
    static record ActiveHook(UUID playerUuid, int hookId, BlockPos hookPos, long biteStartTick, long nextBiteTick) {
        public ActiveHook(UUID playerUuid, int hookId, BlockPos hookPos, long biteStartTick) {
            this(playerUuid, hookId, hookPos, biteStartTick, 0);
        }
    }

    /**
     * Checks if a player already has an active hook with the given hook ID.
     * Public for access from mixin (different package).
     */
    public boolean hasActiveHookWithId(UUID playerUuid, int hookId) {
        ActiveHook existing = activeHooks.get(playerUuid);
        return existing != null && existing.hookId() == hookId;
    }

    // ===== Mixin Support =====

    /**
     * Called from mixin when player reels in fishing rod.
     */
    public static InteractionResult onFishingRodReel(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        if (server == null) return InteractionResult.PASS;

        WeeklyEventManager manager = LifeSteal.getWeeklyEventManager();
        if (manager == null) return InteractionResult.PASS;

        Optional<WeeklyEvent> eventOpt = manager.getEvent(EVENT_ID);
        if (eventOpt.isEmpty()) return InteractionResult.PASS;

        WeeklyEvent event = eventOpt.get();
        if (!(event instanceof LavaFishingEvent lavaEvent)) return InteractionResult.PASS;

        return lavaEvent.onFishingReel(player);
    }

    /**
     * Called from mixin when player casts fishing rod.
     */
    public static void onFishingRodCast(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        if (server == null) return;

        WeeklyEventManager manager = LifeSteal.getWeeklyEventManager();
        if (manager == null) return;

        Optional<WeeklyEvent> eventOpt = manager.getEvent(EVENT_ID);
        if (eventOpt.isEmpty()) return;

        WeeklyEvent event = eventOpt.get();
        if (!(event instanceof LavaFishingEvent lavaEvent)) return;

        lavaEvent.onFishingCast(player);
    }
}