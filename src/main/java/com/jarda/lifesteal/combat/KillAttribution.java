package com.jarda.lifesteal.combat;

import java.util.Optional;
import java.util.UUID;

/**
 * Čistá logika pro přiřazení zabití bez závislosti na Minecraft třídách.
 * Slouží pro jednotkové testy.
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
        INDIRECT_FIRE,
        INDIRECT_FALL,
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
            UUID directAttacker,      // entita, která způsobila poškození zblízka
            UUID projectileOwner,     // vlastník šípu nebo trojzubce
            UUID explosionOwner,      // vlastník TNT
            UUID lastAttacker,        // poslední útočník ze sledování poškození
            boolean lastAttackerInWindow
    ) {}

    /**
     * Určuje vraha podle pravidel 1-6.
     *
     * Pravidla (v pořadí priority):
     * 1. Přímý úder hráče zblízka
     * 2. Projektil (šíp nebo trojzubec) - jeho vlastník
     * 3. Exploze (TNT) - vlastník TNT
     * 4. Nepřímá smrt - poslední útočník v časovém okně
     * 5. Žádný hráč
     * 6. Sebevražda
     *
     * @param ctx kontext útoku
     * @return Optional s UUID vraha, nebo prázdný výsledek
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

        // Pravidlo 1: přímý úder zblízka.
        if (ctx.type() == AttackType.DIRECT_MELEE && ctx.directAttacker() != null
                && !ctx.directAttacker().equals(ctx.victimUuid())) {
            return Optional.of(ctx.directAttacker());
        }

        // Pravidlo 2: projektil.
        if ((ctx.type() == AttackType.PROJECTILE_ARROW || ctx.type() == AttackType.PROJECTILE_TRIDENT
                || ctx.type() == AttackType.PROJECTILE_OTHER)
                && ctx.projectileOwner() != null
                && !ctx.projectileOwner().equals(ctx.victimUuid())) {
            return Optional.of(ctx.projectileOwner());
        }

        // Pravidlo 3: výbuch.
        if ((ctx.type() == AttackType.EXPLOSION_TNT || ctx.type() == AttackType.EXPLOSION_OTHER)
                && ctx.explosionOwner() != null
                && !ctx.explosionOwner().equals(ctx.victimUuid())) {
            return Optional.of(ctx.explosionOwner());
        }

        // Only damage sources known to support delayed attribution may use the
        // previous attacker. Generic sources include command/environmental deaths.
        if ((ctx.type() == AttackType.INDIRECT_FIRE
                || ctx.type() == AttackType.INDIRECT_FALL
                || ctx.type() == AttackType.INDIRECT)
                && ctx.lastAttackerInWindow && ctx.lastAttacker() != null
                && !ctx.lastAttacker().equals(ctx.victimUuid())) {
            return Optional.of(ctx.lastAttacker());
        }

        // Pravidla 5 a 6: bez hráče nebo sebevražda.
        return Optional.empty();
    }
}
