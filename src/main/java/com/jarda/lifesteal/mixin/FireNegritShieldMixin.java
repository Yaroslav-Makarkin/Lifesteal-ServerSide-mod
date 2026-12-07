package com.jarda.lifesteal.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.jarda.lifesteal.event.FireNegritAbilities;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * Applies the FireNegrit Magma Shield to incoming player damage:
 * fire damage is fully negated, all other damage is reduced by 30%,
 * and melee attackers / arrows are ignited.
 */
@Mixin(LivingEntity.class)
public abstract class FireNegritShieldMixin {

    @Inject(method = "hurtServer", at = @At("HEAD"), cancellable = true)
    private void lifesteal$magmaShield(ServerLevel level, DamageSource source, float amount,
            CallbackInfoReturnable<Boolean> cir) {
        LivingEntity self = (LivingEntity) (Object) this;
        if (!(self instanceof ServerPlayer player) || !FireNegritAbilities.isShieldActive(player)) {
            return;
        }
        FireNegritAbilities.igniteAttacker(source, player);
        if (FireNegritAbilities.isFireDamage(source)) {
            cir.setReturnValue(false);
            return;
        }
        float reduced = amount * FireNegritAbilities.OTHER_DAMAGE_FACTOR;
        if (reduced < amount) {
            if (!FireNegritAbilities.startGuarded(player)) {
                // Recursive re-entry from our own reduction: the outer frame already handled it.
                cir.setReturnValue(false);
                return;
            }
            try {
                player.hurtServer(level, source, reduced);
            } finally {
                FireNegritAbilities.endGuarded(player);
            }
        }
        cir.setReturnValue(false);
    }
}