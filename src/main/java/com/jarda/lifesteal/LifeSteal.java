package com.jarda.lifesteal;

import com.jarda.lifesteal.combat.CombatTagManager;
import com.jarda.lifesteal.combat.DamageTracker;
import com.jarda.lifesteal.combat.DamageAttribution;
import com.jarda.lifesteal.combat.DamageSourceClassifier;
import com.jarda.lifesteal.combat.KillResolver;
import com.jarda.lifesteal.combat.HeartMath;
import com.jarda.lifesteal.config.CustomItemConfig;
import com.jarda.lifesteal.config.IPLimitConfig;
import com.jarda.lifesteal.config.LifeStealConfig;
import com.jarda.lifesteal.command.LifeStealCommands;
import com.jarda.lifesteal.data.PlayerDataManager;
import com.jarda.lifesteal.event.FlagRushEvent;
import com.jarda.lifesteal.event.GhostModeEvent;
import com.jarda.lifesteal.event.LavaFishingEvent;
import com.jarda.lifesteal.event.WeeklyEventManager;
import com.jarda.lifesteal.event.WeeklyEventManagerImpl;
import com.jarda.lifesteal.event.WeeklyEventRegistry;
import com.jarda.lifesteal.event.WeeklyEventScheduler;
import com.jarda.lifesteal.item.HeartItemUtil;
import com.jarda.lifesteal.event.FireNegritAbilities;
import com.jarda.lifesteal.item.FireNegritEnchanting;
import com.jarda.lifesteal.item.ReinforcedArmorBurner;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public class LifeSteal implements ModInitializer {
    public static final String MOD_ID = "lifesteal";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private static LifeStealConfig config;
    private static CustomItemConfig customItemConfig;
    private static IPLimitConfig ipLimitConfig;
    private static IPLimitManager ipLimitManager;
    private static PlayerDataManager playerDataManager;
    private static CombatTagManager combatTagManager;
    private static WeeklyEventManager weeklyEventManager;
    private static WeeklyEventScheduler weeklyEventScheduler;
    private static MinecraftServer serverInstance;

    @Override
    public void onInitialize() {
        LOGGER.info("LifeSteal SMP mod načten.");

        // Lava Fishing items use vanilla items with CustomModelData - no registration needed
        // Luck of the Lava enchantment is handled server-side without custom registry entry

        // Registrace UseItemCallback pro srdce
        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (!(player instanceof ServerPlayer serverPlayer)) {
                return InteractionResult.PASS;
            }
            // FireNegrit Magma Shield: sneak + right-click activates the shield (full set)
            if (player.isShiftKeyDown() && FireNegritAbilities.tryActivate(serverPlayer)) {
                return InteractionResult.SUCCESS_SERVER;
            }
            return HeartItemUtil.handleHeartUse(serverPlayer, hand, level);
        });

        // Registrace příkazů
        CommandRegistrationCallback.EVENT.register((dispatcher, context, selection) -> LifeStealCommands.register(dispatcher, context, selection));

        // Načtení konfigurace při startu serveru
        ServerLifecycleEvents.SERVER_STARTED.register(this::onServerStarted);

        // Combat Tag tick handler - updates combat tags each tick
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (combatTagManager != null) {
                combatTagManager.tick();
            }
            // Weekly Events tick handler
            if (weeklyEventManager != null) {
                weeklyEventManager.tick(server);
            }
            if (weeklyEventScheduler != null) {
                weeklyEventScheduler.tick(server);
            }
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                ReinforcedArmorBurner.tickPlayer(player);
                FireNegritAbilities.tickPlayer(player);
            }
        });

        // IP Limit check on join - must run before player data initialization
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.getPlayer();
            if (ipLimitManager != null) {
                IPLimitManager.AdmissionResult result = ipLimitManager.tryAdmit(player);
                if (!result.isAdmitted()) {
                    handler.disconnect(IPLimitManager.createRejectionMessage(result.getIp(), result.getLimit()));
                    return;
                }
            }
        });

        // Combat Tag disconnect handler - handles logout during combat
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayer player = handler.getPlayer();
            if (combatTagManager != null && player != null) {
                combatTagManager.onPlayerDisconnect(player);
            }
            if (ipLimitManager != null && player != null) {
                ipLimitManager.onPlayerDisconnect(player);
            }
            // Flag Rush: a carrier who logs out returns the flag to origin.
            if (player != null) {
                FlagRushEvent.onPlayerDisconnect(player);
            }
            // Drop the kill-attribution record: after a logout the attacker is no
            // longer meaningful and the entry would otherwise stay until the next
            // damage/death event for that victim.
            if (player != null) {
                DamageTracker.clearRecord(player);
            }
        });

        // Uložení dat při zastavení serveru
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> persistAllOnShutdown(server));

        // Aplikace srdcí při připojení hráče (join)
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.getPlayer();
            // Skip if player was already disconnected (e.g., rejected by IP limit check)
            if (player.hasDisconnected()) {
                return;
            }
            if (playerDataManager != null) {
                if (playerDataManager.isRecoveryRequired()) {
                    throw new IllegalStateException("Hráčská data vyžadují obnovení ze zálohy; připojení je zablokováno.");
                }
                // Prvně připojený hráč dostane záznam se startovními srdci
                playerDataManager.getOrCreate(player.getUUID(), player.getName().getString());
                playerDataManager.updateLastKnownName(player.getUUID(), player.getName().getString());
                playerDataManager.applyMaxHealth(player);
                removeConsumedHeartItems(player);
                deliverPendingHeartItems(player);
            }
            if (combatTagManager != null) {
                combatTagManager.onPlayerJoin(player);
            }
            if (ipLimitManager != null) {
                ipLimitManager.onPlayerJoin(player);
            }
            if (weeklyEventManager != null) {
                weeklyEventManager.onPlayerJoin(player);
                FireNegritAbilities.restoreCooldown(player.getUUID());
            }
        });

        // Aplikace srdcí při respawnu/změně dimenze
        ServerPlayerEvents.COPY_FROM.register((oldPlayer, newPlayer, alive) -> {
            if (playerDataManager != null) {
                playerDataManager.updateLastKnownName(newPlayer.getUUID(), newPlayer.getName().getString());
                playerDataManager.applyMaxHealth(newPlayer);
            }
            if (combatTagManager != null) {
                combatTagManager.onPlayerRespawn(newPlayer);
            }
            if (weeklyEventManager != null) {
                weeklyEventManager.onPlayerRespawn(newPlayer);
            }
        });

        // Aplikace srdcí při respawnu
        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
            if (playerDataManager != null) {
                playerDataManager.applyMaxHealth(newPlayer);
            }
            if (combatTagManager != null) {
                combatTagManager.onPlayerRespawn(newPlayer);
            }
            if (weeklyEventManager != null) {
                weeklyEventManager.onPlayerRespawn(newPlayer);
            }
        });

        // Sledování poškození pro nepřímé smrt (pravidlo 4) a Combat Tag
        ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, amount, damage, critical) -> {
            if (entity instanceof ServerPlayer victim && playerDataManager != null) {
                // FireNegrit abilities end on death (lava adaptation, active shield)
                FireNegritAbilities.handleRemove(victim);
                DamageTracker.recordDamage(victim, source, serverInstance);

                // Combat Tag: check if this is PvP damage
                if (combatTagManager != null) {
                    Optional<UUID> attackerUuid = combatTagManager.getPvPAttacker(victim, source);
                    if (attackerUuid.isPresent()) {
                        ServerPlayer attacker = serverInstance.getPlayerList().getPlayer(attackerUuid.get());
                        if (attacker != null) {
                            // Pass the actual damage dealt (post-reduction, pre-absorption)
                            combatTagManager.onPvPDamage(victim, attacker, damage);
                        }
                    }
                }
            }
        });

        // Řešení zabití při smrti hráče
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayer victim && playerDataManager != null) {
                long currentTick = serverInstance.getTickCount();
                Optional<UUID> lastAttacker = DamageTracker.getLastAttacker(victim, currentTick, config);
                Optional<UUID> killer = KillResolver.resolve(victim, source, currentTick, lastAttacker);

                // Combat Tag: Check for combat logout attribution first (highest priority for logout deaths)
                if (!killer.isPresent() && combatTagManager != null) {
                    Optional<UUID> logoutAttribution = combatTagManager.takePendingCombatLogoutAttribution(victim.getUUID());
                    if (logoutAttribution.isPresent()) {
                        killer = logoutAttribution;
                        if (config.isDebugLogging()) {
                            LOGGER.info("Hráč {} zemřel (Combat Logout), zodpovědný: {}",
                                victim.getName().getString(), killer.get());
                        }
                    }
                }

                // Combat Tag: if no killer found but victim was combat-tagged, check for delayed attribution
                // ONLY apply combat tag fallback when there IS a valid lastAttacker in the attribution window
                // This prevents purely environmental deaths (lava, fall, fire) from being attributed to combat opponents
                if (!killer.isPresent() && combatTagManager != null && combatTagManager.isTagged(victim.getUUID())) {
                    // Use the already-retrieved lastAttacker - authoritative evidence that a player caused recent damage
                    if (lastAttacker.isPresent()) {
                        // There is a recent player attacker - they may have caused this environmental death
                        // (e.g., knockback into fall, fire aspect, etc.)
                        DamageSourceClassifier.Classification classification = DamageSourceClassifier.classify(source);
                        DamageAttribution.DamageSourceType sourceType = classification.sourceType();
                        // Only use combat tag fallback for damage types that can have delayed player attribution
                        boolean supportsDelayedAttribution = sourceType == DamageAttribution.DamageSourceType.INDIRECT_FIRE
                                || sourceType == DamageAttribution.DamageSourceType.INDIRECT_FALL;
                        if (supportsDelayedAttribution) {
                            // Use the lastAttacker (from DamageTracker) as the killer
                            // This is more accurate than the combat tag's primary opponent
                            killer = lastAttacker;
                            if (config.isDebugLogging()) {
                                LOGGER.info("Hráč {} zemřel (Combat Tag delayed attribution), zodpovědný: {}",
                                    victim.getName().getString(), killer.get());
                            }
                        }
                    }
                    // If no lastAttacker in window, this is a pure environmental death
                    // Combat tag fallback does NOT apply - respects loseHeartOnNonPlayerDeath config
                }

                if (config.isDebugLogging()) {
                    String reason;
                    if (killer.isPresent()) {
                        UUID k = killer.get();
                        // Určení důvodu podle pravidel
                        if (getPlayerUuid(source.getEntity()) != null && getPlayerUuid(source.getEntity()).equals(k)) {
                            reason = "přímý";
                        } else if (getProjectileOwner(source) != null && getProjectileOwner(source).equals(k)) {
                            reason = "projektil";
                        } else if (getExplosionOwner(source) != null && getExplosionOwner(source).equals(k)) {
                            reason = "TNT";
                        } else {
                            reason = "nepřímý";
                        }
                        LOGGER.info("Hráč {} zemřel, zodpovědný: {} (důvod: {})",
                            victim.getName().getString(), k, reason);
                    } else {
                        LOGGER.info("Hráč {} zemřel, zodpovědný: bez hráče", victim.getName().getString());
                    }
                }

                // Získáme data oběti
                PlayerDataManager.PlayerData victimData = playerDataManager.get(victim.getUUID());
                if (victimData == null) {
                    DamageTracker.clearRecord(victim);
                    if (combatTagManager != null) {
                        // Combat tag will be cleared by CombatTagManager.tick() or onPlayerDisconnect
                    }
                    return;
                }

                int heartsLostPerDeath = config.getHeartsLostPerDeath();
                int minHearts = config.getMinHearts();
                int currentHearts = victimData.hearts;

                boolean hasKiller = killer.isPresent();
                
                if (hasKiller) {
                    UUID killerUuid = killer.get();
                    // Oběť ztrácí srdce
                    int newVictimHearts = Math.max(minHearts, currentHearts - heartsLostPerDeath);
                    int actualLoss = currentHearts - newVictimHearts;
                    
                    int heartsGainedPerKill = HeartMath.rewardForPlayerKill(currentHearts, minHearts, config.getHeartsGainedPerKill());
                    playerDataManager.recordPlayerKill(victim.getUUID(), newVictimHearts, killerUuid, heartsGainedPerKill);
                    if (actualLoss > 0) playerDataManager.applyMaxHealth(victim);
                    ServerPlayer killerPlayer = serverInstance.getPlayerList().getPlayer(killerUuid);
                    if (killerPlayer != null) deliverPendingHeartItems(killerPlayer);
                    FlagRushEvent.onPlayerDeath(victim, killerPlayer);
                    // Pokud byla oběť už na minHearts, nic se nestane (žádná ztráta, žádný item, žádný ban)
                } else {
                    // Žádný vrah - loseHeartOnNonPlayerDeath
                    if (config.isLoseHeartOnNonPlayerDeath()) {
                        int newVictimHearts = Math.max(minHearts, currentHearts - heartsLostPerDeath);
                        int actualLoss = currentHearts - newVictimHearts;
                        
                        playerDataManager.recordNonPlayerDeath(victim.getUUID(), newVictimHearts);
                        if (actualLoss > 0) playerDataManager.applyMaxHealth(victim);
                        // Nikdo nedostane srdce
                    } else {
                        playerDataManager.recordNonPlayerDeath(victim.getUUID(), null);
                    }
                }

                // Pravidlo 6: vymazat záznam oběti
                DamageTracker.clearRecord(victim);
                // Combat Tag: clear victim's combat tag
                if (combatTagManager != null) {
                    combatTagManager.clearRecord(victim.getUUID());
                }
            }
        });
    }

    // Pomocné metody pro logování důvodu
    private static java.util.UUID getPlayerUuid(net.minecraft.world.entity.Entity entity) {
        if (entity instanceof net.minecraft.world.entity.player.Player player) {
            return player.getUUID();
        }
        return null;
    }

    private static java.util.UUID getProjectileOwner(net.minecraft.world.damagesource.DamageSource source) {
        if (source.getDirectEntity() instanceof Projectile projectile
                && projectile.getOwner() instanceof net.minecraft.world.entity.player.Player player) {
            return player.getUUID();
        }
        return null;
    }

    private static java.util.UUID getExplosionOwner(net.minecraft.world.damagesource.DamageSource source) {
        net.minecraft.world.entity.Entity direct = source.getDirectEntity();
        if (direct instanceof net.minecraft.world.entity.item.PrimedTnt tnt) {
            net.minecraft.world.entity.Entity owner = tnt.getOwner();
            if (owner instanceof net.minecraft.world.entity.player.Player player) {
                return player.getUUID();
            }
        }
        net.minecraft.world.entity.Entity causing = source.getEntity();
        if (causing instanceof net.minecraft.world.entity.player.Player player) {
            return player.getUUID();
        }
        return null;
    }

    private void onServerStarted(MinecraftServer server) {
        DamageAttribution.clearAllRecords();
        serverInstance = server;
        config = LifeStealConfig.load(server);
        // Enchantment holders are dynamic in 26.3 - resolve them once per server run
        FireNegritEnchanting.setRegistryAccess(server.registryAccess());
        
        // Initialize Custom Item Config
        customItemConfig = CustomItemConfig.load(server);
        
        playerDataManager = new PlayerDataManager(config);
        playerDataManager.load(server);
        if (playerDataManager.isRecoveryRequired()) {
            throw new IllegalStateException("Poškozený soubor hráčských dat byl zálohován; obnovte jej před spuštěním serveru.");
        }

        // Initialize IP Limit Config and Manager
        ipLimitConfig = IPLimitConfig.load(server);
        ipLimitManager = new IPLimitManager(ipLimitConfig);

        // Initialize Combat Tag Manager
        combatTagManager = new CombatTagManager(server, config);
        combatTagManager.load(server);

        // Initialize Weekly Events Framework
        weeklyEventManager = new WeeklyEventManagerImpl(config);
        weeklyEventScheduler = new WeeklyEventScheduler(weeklyEventManager, config);

        // Register Lava Fishing event
        weeklyEventManager.registerEvent(new LavaFishingEvent(config));

        // Register Ghost Mode event
        weeklyEventManager.registerEvent(new GhostModeEvent(config));
        weeklyEventManager.registerEvent(new FlagRushEvent(config));

        // Register all weekly events from the registry
        weeklyEventManager.onServerStart(server);
        weeklyEventScheduler.load(server);

        // Luck of the Lava enchantment is registered via datapack (data/lifesteal/enchantment/luck_of_the_lava.json)

        LOGGER.info("Konfigurace načtena: starting_hearts={}, min_hearts={}, max_hearts={}",
            config.getStartingHearts(), config.getMinHearts(), config.getMaxHearts());
    }

    private void deliverPendingHeartItems(ServerPlayer player) {
        List<PlayerDataManager.PendingHeartItem> rewards = playerDataManager.getPendingHeartItems(player.getUUID());
        if (rewards.isEmpty()) {
            return;
        }

        // Reward ids that already exist as dropped items anywhere in the world.
        // Collected once per delivery pass instead of scanning the world per
        // pending reward, so delivery stays O(rewards + entities).
        Set<UUID> droppedRewardIds = null;
        for (PlayerDataManager.PendingHeartItem reward : rewards) {
            boolean alreadyDelivered = false;
            for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
                if (HeartItemUtil.isHeartReward(player.getInventory().getItem(slot), reward.id)) {
                    alreadyDelivered = true;
                    break;
                }
            }
            if (!alreadyDelivered) {
                if (droppedRewardIds == null) {
                    droppedRewardIds = collectDroppedRewardIds();
                }
                alreadyDelivered = droppedRewardIds.contains(reward.id);
            }
            if (!alreadyDelivered) {
                ItemStack heartStack = HeartItemUtil.createHeart(config, reward.value, reward.id);
                player.getInventory().add(heartStack);
                if (heartStack.isEmpty()) {
                    alreadyDelivered = true;
                } else {
                    ItemEntity dropped = player.drop(heartStack, false, Prediction.SERVER_ONLY);
                    alreadyDelivered = dropped != null && HeartItemUtil.isHeartReward(dropped.getItem(), reward.id);
                }
            }
            if (alreadyDelivered) playerDataManager.acknowledgeHeartItem(player.getUUID(), reward.id);
        }
    }

    private Set<UUID> collectDroppedRewardIds() {
        Set<UUID> ids = new HashSet<>();
        if (serverInstance == null) return ids;
        for (ServerLevel level : serverInstance.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof ItemEntity itemEntity) {
                    UUID rewardId = HeartItemUtil.getHeartItemId(itemEntity.getItem());
                    if (rewardId != null) ids.add(rewardId);
                }
            }
        }
        return ids;
    }

    private void removeConsumedHeartItems(ServerPlayer player) {
        var consumedIds = playerDataManager.getConsumedHeartItemIds(player.getUUID());
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            UUID itemId = HeartItemUtil.getHeartItemId(stack);
            if (itemId != null && consumedIds.contains(itemId)) {
                stack.shrink(1);
                if (!stack.isEmpty()) HeartItemUtil.setHeartItemId(stack, UUID.randomUUID());
                player.getInventory().setItem(slot, stack);
            }
        }
        for (PlayerDataManager.HeartUseRecovery recovery : playerDataManager.getHeartUseRecoveries(player.getUUID())) {
            if (!playerDataManager.isHeartItemConsumed(player.getUUID(), recovery.id)
                    || recovery.slot >= player.getInventory().getContainerSize()) continue;
            ItemStack stack = player.getInventory().getItem(recovery.slot);
            if (HeartItemUtil.isHeart(stack) && HeartItemUtil.getHeartItemId(stack) == null
                    && HeartItemUtil.getHeartValue(stack) == recovery.value) {
                stack.shrink(1);
                if (!stack.isEmpty()) HeartItemUtil.setHeartItemId(stack, UUID.randomUUID());
                player.getInventory().setItem(recovery.slot, stack);
            }
        }
    }

    public static LifeStealConfig getConfig() {
        return config;
    }

    public static IPLimitConfig getIPLimitConfig() {
        return ipLimitConfig;
    }

    public static IPLimitManager getIPLimitManager() {
        return ipLimitManager;
    }

    public static PlayerDataManager getPlayerDataManager() {
        return playerDataManager;
    }

    public static WeeklyEventManager getWeeklyEventManager() {
        return weeklyEventManager;
    }

    public static WeeklyEventScheduler getWeeklyEventScheduler() {
        return weeklyEventScheduler;
    }

    public static CustomItemConfig getCustomItemConfig() {
        return customItemConfig;
    }

    /**
     * Reloads all configuration files without restarting the server.
     * Validates all new configuration before applying it.
     * If any file is invalid, reports the error and preserves the last valid active configuration.
     */
    public static void reloadConfig(CommandSourceStack source) {
        if (serverInstance == null) {
            throw new IllegalStateException("Server instance není dostupná");
        }

        // Phase 1: Load and validate ALL configs into temporary objects FIRST
        // Do not mutate any active state yet
        LifeStealConfig newLifeStealConfig;
        IPLimitConfig newIPLimitConfig;

        try {
            // Reload LifeStealConfig - this validates internally
            newLifeStealConfig = LifeStealConfig.load(serverInstance);
        } catch (Exception e) {
            String msg = "Chyba při načítání lifesteal.json: " + e.getMessage();
            LOGGER.error(msg, e);
            if (source != null) {
                source.sendFailure(Component.literal("§c" + msg).withStyle(ChatFormatting.RED));
            }
            throw new IllegalStateException(msg, e);
        }

        CustomItemConfig newCustomItemConfig;
        try {
            // Reload CustomItemConfig - this validates internally
            newCustomItemConfig = CustomItemConfig.load(serverInstance);
        } catch (Exception e) {
            String msg = "Chyba při načítání custom_items.json: " + e.getMessage();
            LOGGER.error(msg, e);
            if (source != null) {
                source.sendFailure(Component.literal("§c" + msg).withStyle(ChatFormatting.RED));
            }
            throw new IllegalStateException(msg, e);
        }

        try {
            // Reload IPLimitConfig - this validates internally
            newIPLimitConfig = IPLimitConfig.load(serverInstance);
        } catch (Exception e) {
            String msg = "Chyba při načítání lifesteal_iplimits.json: " + e.getMessage();
            LOGGER.error(msg, e);
            if (source != null) {
                source.sendFailure(Component.literal("§c" + msg).withStyle(ChatFormatting.RED));
            }
            throw new IllegalStateException(msg, e);
        }

        // Phase 2: All configs loaded and validated - now apply atomically
        LifeStealConfig oldConfig = config;
        IPLimitConfig oldIPLimitConfig = ipLimitConfig;
        CustomItemConfig oldCustomItemConfig = customItemConfig;

        try {
            config = newLifeStealConfig;
            ipLimitConfig = newIPLimitConfig;
            customItemConfig = newCustomItemConfig;

            // Update IPLimitManager with new config
            if (ipLimitManager != null) {
                ipLimitManager.reload(newIPLimitConfig);
            }

            // Propagate the new LifeStealConfig to every consumer that holds a
            // reference, so reload takes effect without a restart.
            if (playerDataManager != null) {
                playerDataManager.setConfig(newLifeStealConfig);
            }
            if (combatTagManager != null) {
                combatTagManager.setConfig(newLifeStealConfig);
            }
            if (weeklyEventManager != null) {
                weeklyEventManager.setConfig(newLifeStealConfig);
            }
            if (weeklyEventScheduler != null) {
                weeklyEventScheduler.setConfig(newLifeStealConfig);
            }
            for (var registered : weeklyEventManager.getAllEvents()) {
                if (registered instanceof GhostModeEvent ghostModeEvent) {
                    ghostModeEvent.setConfig(newLifeStealConfig);
                } else if (registered instanceof LavaFishingEvent lavaFishingEvent) {
                    lavaFishingEvent.setConfig(newLifeStealConfig);
                }
            }

            // Update CustomItemConfig
            if (customItemConfig != null) {
                customItemConfig.reload(serverInstance);
            }

            // Log success
            LOGGER.info("Konfigurace znovunačtena: starting_hearts={}, min_hearts={}, max_hearts={}, default_iplimit={}",
                config.getStartingHearts(), config.getMinHearts(), config.getMaxHearts(), ipLimitConfig.getDefaultLimit());

            if (source != null) {
                source.sendSuccess(() -> Component.literal("§aKonfigurace LifeSteal, IP limitů a hráčských dat znovunačtena").withStyle(ChatFormatting.GREEN), false);
                source.sendSuccess(() -> Component.literal("§7  Výchozí srdce: " + config.getStartingHearts() + ", Min: " + config.getMinHearts() + ", Max: " + config.getMaxHearts()).withStyle(ChatFormatting.GRAY), false);
                source.sendSuccess(() -> Component.literal("§7  Výchozí IP limit: " + ipLimitConfig.getDefaultLimit() + ", Specifických pravidel: " + ipLimitConfig.getAllLimits().size()).withStyle(ChatFormatting.GRAY), false);
            }

        } catch (Exception e) {
            // Rollback on unexpected error during application
            config = oldConfig;
            ipLimitConfig = oldIPLimitConfig;
            customItemConfig = oldCustomItemConfig;
            LOGGER.error("Chyba při aplikaci konfigurace, původní nastavení obnoveno", e);
            if (source != null) {
                source.sendFailure(Component.literal("§cChyba při aplikaci: " + e.getMessage() + " - původní nastavení obnoveno").withStyle(ChatFormatting.RED));
            }
            throw e;
        }
    }

    /**
     * Shutdown persistence order. Derived/auxiliary state (weekly events, combat
     * tags) is written first so the authoritative player data store is always the
     * LAST thing on disk. If the JVM dies mid-shutdown we then lose only transient
     * combat tags and weekly-event progress, never hearts, kills, deaths or the
     * consumed-item deduplication set. Package-private for the ordering test.
     */
    static void persistAllOnShutdown(MinecraftServer server) {
        // Set shutdown flag BEFORE saving/clearing to prevent combat logout deaths during shutdown
        if (combatTagManager != null) {
            combatTagManager.setServerShuttingDown(true);
        }
        // Weekly Events: stop active event and save state
        if (weeklyEventManager != null) {
            try {
                weeklyEventManager.onServerStop(server);
                LOGGER.info("Weekly events stopped and state saved.");
            } catch (Exception e) {
                // Auxiliary state must never block the authoritative write below.
                LOGGER.error("Weekly events could not be stopped during shutdown", e);
            }
        }
        if (combatTagManager != null) {
            try {
                combatTagManager.save();
                combatTagManager.clearAll();
                LOGGER.info("Combat tag data uložena a vyčištěna.");
            } catch (Exception e) {
                // Auxiliary state must never block the authoritative write below.
                LOGGER.error("Combat tag data could not be saved during shutdown", e);
            }
        }
        // Authoritative store last, and deliberately unguarded: a failure here is
        // a real durability problem and must surface rather than be swallowed.
        if (playerDataManager != null) {
            playerDataManager.save();
            LOGGER.info("Hráčská data uložena.");
        }
    }
}
