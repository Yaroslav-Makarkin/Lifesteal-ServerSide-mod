package com.jarda.lifesteal.combat;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Čistá logika pro sledování posledního útočníka bez závislosti na Minecraft třídách.
 * Slouží pro jednotkové testy.
 */
public final class DamageAttribution {

    private static final class Record {
        final UUID attacker;
        final long tick;

        Record(UUID attacker, long tick) {
            this.attacker = attacker;
            this.tick = tick;
        }
    }

    private static final ConcurrentHashMap<UUID, Record> records = new ConcurrentHashMap<>();

    private DamageAttribution() {}

    /**
     * Typ útoku pro identifikaci zdroje škody.
     */
    public enum DamageSourceType {
        DIRECT_PLAYER,
        PROJECTILE_ARROW,
        PROJECTILE_TRIDENT,
        PROJECTILE_OTHER,
        EXPLOSION_TNT,
        EXPLOSION_PLAYER,
        INDIRECT_FIRE,
        INDIRECT_FALL,
        OTHER
    }

    /**
     * Kontext škody pro čistou logiku.
     */
    public record DamageContext(
            UUID victimUuid,
            DamageSourceType sourceType,
            UUID directAttacker,      // causing entity (player for melee)
            UUID projectileOwner,     // owner of arrow/trident
            UUID explosionOwner,      // owner of TNT
            UUID otherPlayerAttacker  // for explosion caused by player
    ) {}

    /**
     * Aktualizuje záznam o útoku, pokud útočník je hráč a není to oběť sama sebe.
     *
     * @param ctx kontext škody
     * @param currentTick aktuální tik serveru
     */
    public static void recordDamage(DamageContext ctx, long currentTick) {
        UUID attackerUuid = resolveAttacker(ctx);

        if (attackerUuid == null || attackerUuid.equals(ctx.victimUuid())) {
            return; // Žádný hráč, nebo sebevražděná škoda
        }

        records.put(ctx.victimUuid(), new Record(attackerUuid, currentTick));
    }

    /**
     * Získá UUID posledního útočníka, pokud je stále v časovém okně.
     *
     * @param victimUuid UUID oběti
     * @param currentTick aktuální tik serveru
     * @param windowTicks velikost okna v ticích
     * @return Optional s UUID útočníka, nebo prázdný výsledek
     */
    public static Optional<UUID> getLastAttacker(UUID victimUuid, long currentTick, long windowTicks) {
        Record record = records.get(victimUuid);
        if (record == null) {
            return Optional.empty();
        }

        if (currentTick - record.tick > windowTicks) {
            records.remove(victimUuid);
            return Optional.empty();
        }

        return Optional.of(record.attacker);
    }

    /**
     * Smaže záznam oběti po smrti.
     */
    public static void clearRecord(UUID victimUuid) {
        records.remove(victimUuid);
    }

    /**
     * Určuje hráče odpovědného za škodu podle pravidel 1-3.
     * Vrací UUID hráče nebo null.
     */
    private static UUID resolveAttacker(DamageContext ctx) {
        // Pravidlo 1: přímý úder zblízka – entita, která způsobila poškození.
        if (ctx.sourceType() == DamageSourceType.DIRECT_PLAYER && ctx.directAttacker() != null) {
            return ctx.directAttacker();
        }

        // Pravidlo 2: projektil – vlastník střelce.
        if ((ctx.sourceType() == DamageSourceType.PROJECTILE_ARROW
                || ctx.sourceType() == DamageSourceType.PROJECTILE_TRIDENT
                || ctx.sourceType() == DamageSourceType.PROJECTILE_OTHER)
                && ctx.projectileOwner() != null) {
            return ctx.projectileOwner();
        }

        // Pravidlo 3: výbuch TNT – vlastník TNT.
        if (ctx.sourceType() == DamageSourceType.EXPLOSION_TNT && ctx.explosionOwner() != null) {
            return ctx.explosionOwner();
        }

        // Ostatní výbuchy: entita, která je způsobila, pokud jde o hráče.
        if (ctx.sourceType() == DamageSourceType.EXPLOSION_PLAYER && ctx.otherPlayerAttacker() != null) {
            return ctx.otherPlayerAttacker();
        }

        return null;
    }

    /**
     * Vymaže všechny záznamy (pro testy).
     */
    public static void clearAllRecords() {
        records.clear();
    }
}
