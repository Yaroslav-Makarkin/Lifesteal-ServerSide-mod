package com.jarda.lifesteal.combat;

import java.util.Optional;
import java.util.UUID;

/**
 * Čistá logika pro přiřazení zabití bez závislosti na Minecraft třídách.
 * Slouží pro unit testy.
 */
public final class KillAttribution {

    private KillAttribution() {}

    /**
     * Typ útoku pro potřeby testů.
     */
    public enum AttackType {
        DIRECT_MELEE,
        PROJECTILE_ARROW,
        PROJECTILE_TRIDENT,
        PROJECTILE_OTHER,
        EXPLOSION_TNT,
        EXPLOSION_OTHER,
        INDIRECT,
        NONE,
        SUICIDE
    }

    /**
     * Kontext útoku pro čistou logiku.
     */
    public record AttackContext(
            AttackType type,
            UUID victimUuid,
            UUID directAttacker,      // causing entity (melee)
            UUID projectileOwner,     // owner of arrow/trident
            UUID explosionOwner,      // owner of TNT
            UUID lastAttacker,        // last attacker from damage tracker
            boolean lastAttackerInWindow
    ) {}

    /**
     * Určuje vraha podle pravidel 1-6.
     *
     * Pravidla (v pořadí priority):
     * 1. Přímý melee útok hráče
     * 2. Projektil (šíp/trident) - vlastník střelce
     * 3. Exploze (TNT) - vlastník TNT
     * 4. Nepřímá smrt - poslední útočník v časovém okně
     * 5. Žádný hráč
     * 6. Sebevražda
     *
     * @param ctx kontext útoku
     * @return Optional s UUID vraha, nebo empty
     */
    public static Optional<UUID> resolve(AttackContext ctx) {
        if (ctx.type() == AttackType.SUICIDE
                || ctx.type() == AttackType.DIRECT_MELEE && ctx.victimUuid().equals(ctx.directAttacker())
                || (ctx.type() == AttackType.PROJECTILE_ARROW || ctx.type() == AttackType.PROJECTILE_TRIDENT
                    || ctx.type() == AttackType.PROJECTILE_OTHER)
                    && ctx.victimUuid().equals(ctx.projectileOwner())
                || (ctx.type() == AttackType.EXPLOSION_TNT || ctx.type() == AttackType.EXPLOSION_OTHER)
                    && ctx.victimUuid().equals(ctx.explosionOwner())) {
            return Optional.empty();
        }

        // Pravidlo 1: Přímý melee
        if (ctx.type() == AttackType.DIRECT_MELEE && ctx.directAttacker() != null
                && !ctx.directAttacker().equals(ctx.victimUuid())) {
            return Optional.of(ctx.directAttacker());
        }

        // Pravidlo 2: Projektil
        if ((ctx.type() == AttackType.PROJECTILE_ARROW || ctx.type() == AttackType.PROJECTILE_TRIDENT
                || ctx.type() == AttackType.PROJECTILE_OTHER)
                && ctx.projectileOwner() != null
                && !ctx.projectileOwner().equals(ctx.victimUuid())) {
            return Optional.of(ctx.projectileOwner());
        }

        // Pravidlo 3: Exploze
        if ((ctx.type() == AttackType.EXPLOSION_TNT || ctx.type() == AttackType.EXPLOSION_OTHER)
                && ctx.explosionOwner() != null
                && !ctx.explosionOwner().equals(ctx.victimUuid())) {
            return Optional.of(ctx.explosionOwner());
        }

        // Pravidlo 4: Nepřímá smrt - poslední útočník v okně
        if (ctx.lastAttackerInWindow && ctx.lastAttacker() != null
                && !ctx.lastAttacker().equals(ctx.victimUuid())) {
            return Optional.of(ctx.lastAttacker());
        }

        // Pravidla 5 & 6: Žádný hráč nebo sebevražděná
        return Optional.empty();
    }
}
