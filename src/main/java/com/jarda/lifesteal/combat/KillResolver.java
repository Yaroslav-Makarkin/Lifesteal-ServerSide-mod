package com.jarda.lifesteal.combat;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;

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
        DamageSourceClassifier.Classification classification = DamageSourceClassifier.classify(source);
        boolean lastAttackerInWindow = lastAttacker.isPresent();

        KillAttribution.AttackType type = toAttackType(classification.sourceType());

        return new KillAttribution.AttackContext(
                type,
                victimUuid,
                classification.directAttacker(),
                classification.projectileOwner(),
                classification.explosionOwner(),
                lastAttacker.orElse(null),
                lastAttackerInWindow
        );
    }

    private static KillAttribution.AttackType toAttackType(DamageAttribution.DamageSourceType sourceType) {
        return switch (sourceType) {
            case DIRECT_PLAYER -> KillAttribution.AttackType.DIRECT_MELEE;
            case PROJECTILE_ARROW -> KillAttribution.AttackType.PROJECTILE_ARROW;
            case PROJECTILE_TRIDENT -> KillAttribution.AttackType.PROJECTILE_TRIDENT;
            case PROJECTILE_OTHER -> KillAttribution.AttackType.PROJECTILE_OTHER;
            case EXPLOSION_TNT -> KillAttribution.AttackType.EXPLOSION_TNT;
            case EXPLOSION_PLAYER -> KillAttribution.AttackType.EXPLOSION_OTHER;
            case INDIRECT_FIRE -> KillAttribution.AttackType.INDIRECT_FIRE;
            case INDIRECT_FALL -> KillAttribution.AttackType.INDIRECT_FALL;
            case OTHER -> KillAttribution.AttackType.NONE;
        };
    }

}
