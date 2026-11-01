package com.jarda.lifesteal.combat;

import com.jarda.lifesteal.config.LifeStealConfig;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.item.PrimedTnt;

import java.util.Optional;
import java.util.UUID;

/**
 * Adapter pro Minecraft - převádí Minecraft DamageSource na čistou logiku DamageAttribution.
 */
public class DamageTracker {

    /**
     * Aktualizuje záznam o útoku, pokud útočník je hráč a není to oběť sama sebe.
     * Volá se v AFTER_DAMAGE (pouze při přežití).
     */
    public static void recordDamage(LivingEntity victim, DamageSource source, MinecraftServer server) {
        if (!(victim instanceof ServerPlayer victimPlayer)) {
            return;
        }

        DamageAttribution.DamageContext ctx = buildContext(victimPlayer, source);
        DamageAttribution.recordDamage(ctx, server.getTickCount());
    }

    /**
     * Získá UUID posledního útočníka, pokud je stále v časovém okně.
     * Volá se v AFTER_DEATH.
     */
    public static Optional<UUID> getLastAttacker(LivingEntity victim, long currentTick, LifeStealConfig config) {
        if (!(victim instanceof ServerPlayer)) {
            return Optional.empty();
        }

        UUID victimUuid = victim.getUUID();
        long windowTicks = config.getKillAttributionWindowSeconds() * 20L;
        return DamageAttribution.getLastAttacker(victimUuid, currentTick, windowTicks);
    }

    /**
     * Smaže záznam oběti po smrti.
     */
    public static void clearRecord(LivingEntity victim) {
        if (victim instanceof ServerPlayer) {
            DamageAttribution.clearRecord(victim.getUUID());
        }
    }

    private static DamageAttribution.DamageContext buildContext(ServerPlayer victim, DamageSource source) {
        UUID victimUuid = victim.getUUID();
        DamageAttribution.DamageSourceType sourceType = determineSourceType(source);
        UUID directAttacker = getPlayerUuid(source.getEntity());
        UUID projectileOwner = getProjectileOwner(source);
        UUID explosionOwner = getExplosionOwner(source);
        UUID otherPlayerAttacker = getOtherPlayerAttacker(source);

        return new DamageAttribution.DamageContext(
                victimUuid,
                sourceType,
                directAttacker,
                projectileOwner,
                explosionOwner,
                otherPlayerAttacker
        );
    }

    private static DamageAttribution.DamageSourceType determineSourceType(DamageSource source) {
        net.minecraft.world.entity.Entity direct = source.getDirectEntity();
        net.minecraft.world.entity.Entity causing = source.getEntity();

        // Přímý melee hráč
        if (causing instanceof net.minecraft.world.entity.player.Player) {
            // Pokud je direct entity také hráč, je to melee
            if (direct instanceof net.minecraft.world.entity.player.Player) {
                return DamageAttribution.DamageSourceType.DIRECT_PLAYER;
            }
            // Jinak je to exploze způsobená hráčem
            return DamageAttribution.DamageSourceType.EXPLOSION_PLAYER;
        }

        // Projektil
        if (direct != null) {
            String directType = direct.getType().getDescriptionId();
            if (directType.contains("arrow") || directType.contains("spectral_arrow")) {
                return DamageAttribution.DamageSourceType.PROJECTILE_ARROW;
            }
            if (directType.contains("trident")) {
                return DamageAttribution.DamageSourceType.PROJECTILE_TRIDENT;
            }
        }

        // TNT
        if (direct instanceof PrimedTnt) {
            return DamageAttribution.DamageSourceType.EXPLOSION_TNT;
        }

        return DamageAttribution.DamageSourceType.OTHER;
    }

    private static UUID getPlayerUuid(Entity entity) {
        if (entity instanceof Player player) {
            return player.getUUID();
        }
        return null;
    }

    private static UUID getProjectileOwner(DamageSource source) {
        net.minecraft.world.entity.Entity direct = source.getDirectEntity();
        if (direct != null) {
            String directType = direct.getType().getDescriptionId();
            if (directType.contains("arrow") || directType.contains("spectral_arrow")) {
                net.minecraft.world.entity.Entity owner = getArrowOwner(direct);
                if (owner instanceof Player player) {
                    return player.getUUID();
                }
            }
            if (directType.contains("trident")) {
                net.minecraft.world.entity.Entity owner = getTridentOwner(direct);
                if (owner instanceof Player player) {
                    return player.getUUID();
                }
            }
        }
        return null;
    }

    private static UUID getExplosionOwner(DamageSource source) {
        net.minecraft.world.entity.Entity direct = source.getDirectEntity();

        if (direct instanceof PrimedTnt tnt) {
            net.minecraft.world.entity.Entity owner = getTntOwner(tnt);
            if (owner instanceof Player player) {
                return player.getUUID();
            }
        }
        return null;
    }

    private static UUID getOtherPlayerAttacker(DamageSource source) {
        net.minecraft.world.entity.Entity causing = source.getEntity();
        if (causing instanceof Player player) {
            return player.getUUID();
        }
        return null;
    }

    private static net.minecraft.world.entity.Entity getArrowOwner(net.minecraft.world.entity.Entity entity) {
        try {
            return (net.minecraft.world.entity.Entity) entity.getClass().getMethod("getOwner").invoke(entity);
        } catch (Exception e) {
            return null;
        }
    }

    private static net.minecraft.world.entity.Entity getTridentOwner(net.minecraft.world.entity.Entity entity) {
        try {
            return (net.minecraft.world.entity.Entity) entity.getClass().getMethod("getOwner").invoke(entity);
        } catch (Exception e) {
            return null;
        }
    }

    private static net.minecraft.world.entity.Entity getTntOwner(PrimedTnt tnt) {
        try {
            return (net.minecraft.world.entity.Entity) tnt.getClass().getMethod("getOwner").invoke(tnt);
        } catch (Exception e) {
            return null;
        }
    }
}