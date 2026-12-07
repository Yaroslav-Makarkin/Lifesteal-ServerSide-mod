package com.jarda.lifesteal.combat;

import com.jarda.lifesteal.config.LifeStealConfig;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

import java.util.Optional;
import java.util.UUID;

/**
 * Převodník z Minecraft DamageSource na čistou logiku DamageAttribution.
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
        DamageSourceClassifier.Classification classification = DamageSourceClassifier.classify(source);

        return new DamageAttribution.DamageContext(
                victimUuid,
                classification.sourceType(),
                classification.directAttacker(),
                classification.projectileOwner(),
                classification.explosionOwner(),
                classification.otherPlayerAttacker()
        );
    }
}
