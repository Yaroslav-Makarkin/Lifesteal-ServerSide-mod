package com.jarda.lifesteal.combat;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;

import java.util.Optional;
import java.util.UUID;

/**
 * Adapter pro Minecraft - převádí Minecraft DamageSource na čistou logiku KillAttribution.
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

        // Kontrola přímého melee: direct entity JE hráč (melee útok)
        if (direct instanceof net.minecraft.world.entity.player.Player) {
            return KillAttribution.AttackType.DIRECT_MELEE;
        }

        // Kontrola projektilů
        if (direct != null) {
            String directType = direct.getType().getDescriptionId();
            if (directType.contains("arrow") || directType.contains("spectral_arrow")) {
                return KillAttribution.AttackType.PROJECTILE_ARROW;
            }
            if (directType.contains("trident")) {
                return KillAttribution.AttackType.PROJECTILE_TRIDENT;
            }
        }

        // Kontrola exploze
        if (direct instanceof net.minecraft.world.entity.item.PrimedTnt) {
            return KillAttribution.AttackType.EXPLOSION_TNT;
        }
        // Ostatní exploze způsobené hráčem (causing = hráč, direct ≠ hráč)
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
        if (direct != null) {
            String directType = direct.getType().getDescriptionId();
            if (directType.contains("arrow") || directType.contains("spectral_arrow")) {
                net.minecraft.world.entity.Entity owner = getArrowOwner(direct);
                if (owner instanceof net.minecraft.world.entity.player.Player player) {
                    return player.getUUID();
                }
            }
            if (directType.contains("trident")) {
                net.minecraft.world.entity.Entity owner = getTridentOwner(direct);
                if (owner instanceof net.minecraft.world.entity.player.Player player) {
                    return player.getUUID();
                }
            }
        }
        return null;
    }

    private static UUID getExplosionOwner(DamageSource source) {
        net.minecraft.world.entity.Entity direct = source.getDirectEntity();

        // TNT - majitel primed TNT
        if (direct instanceof net.minecraft.world.entity.item.PrimedTnt tnt) {
            net.minecraft.world.entity.Entity owner = tnt.getOwner();
            if (owner instanceof net.minecraft.world.entity.player.Player player) {
                return player.getUUID();
            }
        }

        // Ostatní exploze - causing entity
        net.minecraft.world.entity.Entity causing = source.getEntity();
        if (causing instanceof net.minecraft.world.entity.player.Player player) {
            return player.getUUID();
        }

        return null;
    }

    // Pomocné metody pro získání ownerů bez instanceof na třídách, které nejsou v mapování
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
}