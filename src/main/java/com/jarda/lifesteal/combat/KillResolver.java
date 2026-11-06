package com.jarda.lifesteal.combat;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;

import java.util.Optional;
import java.util.UUID;

/**
 * Převodník z Minecraft DamageSource na čistou logiku KillAttribution.
 */
public class KillResolver {

    /**
     * Určuje zodpovědného hráče za smrt.
     *
     * @param victim      oběť
     * @param source      fatální DamageSource
     * @param currentTick aktuální server tick
     * @param lastAttacker UUID posledního útočníka z DamageTracker (nebo empty)
     * @return Optional s UUID vraha, nebo empty pokud není hráč
     */
    public static Optional<UUID> resolve(ServerPlayer victim, DamageSource source, long currentTick, Optional<UUID> lastAttacker) {
        KillAttribution.AttackContext ctx = buildContext(victim, source, lastAttacker);
        return KillAttribution.resolve(ctx);
    }

    private static KillAttribution.AttackContext buildContext(ServerPlayer victim, DamageSource source, Optional<UUID> lastAttacker) {
        UUID victimUuid = victim.getUUID();
        UUID directAttacker = getPlayerUuid(source.getEntity());
        UUID projectileOwner = getProjectileOwner(source);
        UUID explosionOwner = getExplosionOwner(source);
        boolean lastAttackerInWindow = lastAttacker.isPresent();

        KillAttribution.AttackType type = determineAttackType(source);

        return new KillAttribution.AttackContext(
                type,
                victimUuid,
                directAttacker,
                projectileOwner,
                explosionOwner,
                lastAttacker.orElse(null),
                lastAttackerInWindow
        );
    }

    private static KillAttribution.AttackType determineAttackType(DamageSource source) {
        net.minecraft.world.entity.Entity direct = source.getDirectEntity();
        net.minecraft.world.entity.Entity causing = source.getEntity();

        // Přímý úder zblízka: bezprostřední útočník je hráč.
        if (direct instanceof net.minecraft.world.entity.player.Player) {
            return KillAttribution.AttackType.DIRECT_MELEE;
        }

        if (direct instanceof ThrownTrident) {
            return KillAttribution.AttackType.PROJECTILE_TRIDENT;
        }
        if (direct instanceof AbstractArrow) {
            return KillAttribution.AttackType.PROJECTILE_ARROW;
        }
        if (direct instanceof Projectile) {
            return KillAttribution.AttackType.PROJECTILE_OTHER;
        }

        // Kontrola exploze
        if (direct instanceof net.minecraft.world.entity.item.PrimedTnt) {
            return KillAttribution.AttackType.EXPLOSION_TNT;
        }
        // Ostatní výbuchy způsobené hráčem (původce je hráč, bezprostřední entita není hráč).
        if (causing instanceof net.minecraft.world.entity.player.Player) {
            return KillAttribution.AttackType.EXPLOSION_OTHER;
        }

        return KillAttribution.AttackType.NONE;
    }

    private static UUID getPlayerUuid(net.minecraft.world.entity.Entity entity) {
        if (entity instanceof net.minecraft.world.entity.player.Player player) {
            return player.getUUID();
        }
        return null;
    }

    private static UUID getProjectileOwner(DamageSource source) {
        net.minecraft.world.entity.Entity direct = source.getDirectEntity();
        if (direct instanceof Projectile projectile) {
            Entity owner = projectile.getOwner();
            if (owner instanceof net.minecraft.world.entity.player.Player player) {
                return player.getUUID();
            }
        }
        return null;
    }

    private static UUID getExplosionOwner(DamageSource source) {
        net.minecraft.world.entity.Entity direct = source.getDirectEntity();

        // Vlastník aktivované TNT.
        if (direct instanceof net.minecraft.world.entity.item.PrimedTnt tnt) {
            net.minecraft.world.entity.Entity owner = tnt.getOwner();
            if (owner instanceof net.minecraft.world.entity.player.Player player) {
                return player.getUUID();
            }
        }

        // U ostatních výbuchů vrátíme hráče, který je způsobil.
        net.minecraft.world.entity.Entity causing = source.getEntity();
        if (causing instanceof net.minecraft.world.entity.player.Player player) {
            return player.getUUID();
        }

        return null;
    }
}
