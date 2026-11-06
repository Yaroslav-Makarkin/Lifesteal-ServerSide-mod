package com.jarda.lifesteal.combat;

import com.jarda.lifesteal.config.LifeStealConfig;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;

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

        if (direct instanceof ThrownTrident) {
            return DamageAttribution.DamageSourceType.PROJECTILE_TRIDENT;
        }
        if (direct instanceof AbstractArrow) {
            return DamageAttribution.DamageSourceType.PROJECTILE_ARROW;
        }
        if (direct instanceof Projectile) {
            return DamageAttribution.DamageSourceType.PROJECTILE_OTHER;
        }

        if (causing instanceof Player) {
            return direct instanceof Player
                    ? DamageAttribution.DamageSourceType.DIRECT_PLAYER
                    : DamageAttribution.DamageSourceType.EXPLOSION_PLAYER;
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
        if (direct instanceof Projectile projectile) {
            Entity owner = projectile.getOwner();
            if (owner instanceof Player player) {
                return player.getUUID();
            }
        }
        return null;
    }

    private static UUID getExplosionOwner(DamageSource source) {
        net.minecraft.world.entity.Entity direct = source.getDirectEntity();

        if (direct instanceof PrimedTnt tnt) {
            net.minecraft.world.entity.Entity owner = tnt.getOwner();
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

}
