package com.jarda.lifesteal.combat;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;

import java.util.UUID;

/**
 * Single Minecraft-specific mapping from a DamageSource to LifeSteal attribution data.
 */
public final class DamageSourceClassifier {
    private DamageSourceClassifier() {}

    public record Classification(
            DamageAttribution.DamageSourceType sourceType,
            UUID directAttacker,
            UUID projectileOwner,
            UUID explosionOwner,
            UUID otherPlayerAttacker
    ) {}

    public static Classification classify(DamageSource source) {
        Entity direct = source.getDirectEntity();
        Entity causing = source.getEntity();

        DamageAttribution.DamageSourceType sourceType;
        if (direct instanceof ThrownTrident) {
            sourceType = DamageAttribution.DamageSourceType.PROJECTILE_TRIDENT;
        } else if (direct instanceof AbstractArrow) {
            sourceType = DamageAttribution.DamageSourceType.PROJECTILE_ARROW;
        } else if (direct instanceof Projectile) {
            sourceType = DamageAttribution.DamageSourceType.PROJECTILE_OTHER;
        } else if (causing instanceof Player && direct instanceof Player) {
            sourceType = DamageAttribution.DamageSourceType.DIRECT_PLAYER;
        } else if (direct instanceof PrimedTnt) {
            sourceType = DamageAttribution.DamageSourceType.EXPLOSION_TNT;
        } else if (source.is(DamageTypeTags.IS_EXPLOSION)) {
            sourceType = DamageAttribution.DamageSourceType.EXPLOSION_PLAYER;
        } else if (source.is(DamageTypes.GENERIC_KILL)) {
            // /kill uses minecraft:generic_kill. It is never eligible for
            // stale delayed-PvP attribution.
            sourceType = DamageAttribution.DamageSourceType.OTHER;
        } else if (source.is(DamageTypeTags.IS_FIRE)) {
            sourceType = DamageAttribution.DamageSourceType.INDIRECT_FIRE;
        } else if (source.is(DamageTypeTags.IS_FALL)) {
            sourceType = DamageAttribution.DamageSourceType.INDIRECT_FALL;
        } else {
            sourceType = DamageAttribution.DamageSourceType.OTHER;
        }

        return new Classification(
                sourceType,
                playerUuid(causing),
                projectileOwner(direct),
                explosionOwner(direct, causing),
                playerUuid(causing)
        );
    }

    private static UUID projectileOwner(Entity direct) {
        if (direct instanceof Projectile projectile) {
            return playerUuid(projectile.getOwner());
        }
        return null;
    }

    private static UUID explosionOwner(Entity direct, Entity causing) {
        if (direct instanceof PrimedTnt tnt) {
            UUID owner = playerUuid(tnt.getOwner());
            if (owner != null) return owner;
        }
        return playerUuid(causing);
    }

    private static UUID playerUuid(Entity entity) {
        return entity instanceof Player player ? player.getUUID() : null;
    }
}
