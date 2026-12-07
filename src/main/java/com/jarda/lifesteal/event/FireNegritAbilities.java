package com.jarda.lifesteal.event;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.jarda.lifesteal.item.LavaFishingItems;

/**
 * FireNegrit full-set abilities.
 *
 * <ul>
 * <li><b>Lava Adaptation</b> — while all four FireNegrit pieces are worn the wearer swims and sees
 * inside lava. Re-applied every server tick, so joining, respawning and piece swaps are covered.
 * <li><b>Magma Shield</b> — sneak + right-click with the full set: for 5 s fire damage is fully
 * negated and all other damage is reduced by 30%; melee attackers and arrows hitting the wearer are
 * ignited for 3 s; then a 6-minute cooldown.
 * </ul>
 */
public final class FireNegritAbilities {
    public static final int SHIELD_DURATION_TICKS = 100; // 5 s
    public static final int SHIELD_COOLDOWN_TICKS = 7200; // 6 min
    public static final float OTHER_DAMAGE_FACTOR = 0.7f; // 30% reduction
    public static final int ATTACKER_IGNITE_TICKS = 60;   // 3 s
    private static final int LAVA_REFRESH_TICKS = 200;
    private static final double ARROW_SCAN_RADIUS = 1.5;

    private static final Set<EquipmentSlot> ARMOR_SLOTS =
            EnumSet.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
    private static final Set<UUID> LAVA_ADAPTED = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Long> SHIELD_END = new ConcurrentHashMap<>();
    private static final Set<Integer> GUARDED = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, Long> COOLDOWN_UNTIL = new ConcurrentHashMap<>();

    private FireNegritAbilities() {
    }

    public static boolean wearsFullSet(Player player) {
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            if (!LavaFishingItems.isFireNegritArmor(player.getItemBySlot(slot))) {
                return false;
            }
        }
        return true;
    }

    static long now(Entity entity) {
        return entity.level().getGameTime();
    }

    /**
     * Removes the per-life state when a player dies. The cooldown is deliberately kept: it is
     * wall-clock based and persisted, so dying must not reset or bypass it.
     */
    public static void handleRemove(Entity entity) {
        UUID id = entity.getUUID();
        LAVA_ADAPTED.remove(id);
        SHIELD_END.remove(id);
    }

    /**
     * Restores the persisted cooldown for a joining player. A cooldown that already expired is
     * dropped from both memory and the saved record.
     */
    public static void restoreCooldown(UUID playerUuid) {
        if (playerUuid == null) {
            return;
        }
        long now = System.currentTimeMillis();
        com.jarda.lifesteal.data.PlayerDataManager manager = com.jarda.lifesteal.LifeSteal.getPlayerDataManager();
        long persisted = manager == null ? 0L : manager.getMagmaShieldCooldownUntil(playerUuid);
        if (persisted > now) {
            COOLDOWN_UNTIL.put(playerUuid, persisted);
        } else {
            COOLDOWN_UNTIL.remove(playerUuid);
            if (manager != null) {
                manager.setMagmaShieldCooldownUntil(playerUuid, 0L);
            }
        }
    }

    public static void tickPlayer(Player player) {
        boolean fullSet = wearsFullSet(player);
        long now = now(player);
        tickShield(player, fullSet, now);
        if (!fullSet) {
            stopLavaAdaptation(player);
            return;
        }
        if (!player.isInLava()) {
            stopLavaAdaptation(player);
            return;
        }
        // Lava adaptation: swim pose / speed + underwater-style visibility inside lava.
        player.addEffect(new MobEffectInstance(MobEffects.DOLPHINS_GRACE, LAVA_REFRESH_TICKS, 0, true, false));
        player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, LAVA_REFRESH_TICKS, 0, true, false));
        if (!player.isSwimming()) {
            player.setSwimming(true);
        }
        LAVA_ADAPTED.add(player.getUUID());
    }

    private static void stopLavaAdaptation(Player player) {
        if (!LAVA_ADAPTED.remove(player.getUUID())) {
            return;
        }
        player.removeEffect(MobEffects.DOLPHINS_GRACE);
        player.removeEffect(MobEffects.NIGHT_VISION);
        if (player.isSwimming() && !player.isInWater()) {
            player.setSwimming(false);
        }
    }

    /** Restarts when the set changes, so removed pieces cannot hide a stale "shielded" flag. */
    static void tickShield(Player player, boolean fullSet, long now) {
        UUID id = player.getUUID();
        Long end = SHIELD_END.get(id);
        if (end != null && now >= end) {
            endShield(id);
            return;
        }
        if (end == null) {
            return;
        }
        if (!fullSet) {
            endShield(id);
            return;
        }
        player.setSharedFlagOnFire(true);
        ignitePassingArrows(player);
        if (player.level() instanceof ServerLevel level && player.tickCount % 4 == 0) {
            // position() instead of getX()/getY()/getZ(): the field accessors are final
            Vec3 pos = player.position();
            level.sendParticles(ParticleTypes.FLAME, pos.x, pos.y + 1.0D, pos.z,
                    12, 0.4D, 0.7D, 0.4D, 0.02D);
            level.sendParticles(ParticleTypes.SMALL_FLAME, pos.x, pos.y + 1.0D, pos.z,
                    8, 0.3D, 0.5D, 0.3D, 0.02D);
        }
    }

    public static boolean isShieldActive(Player player) {
        return wearsFullSet(player) && SHIELD_END.containsKey(player.getUUID());
    }

    public static boolean canActivate(Player player) {
        return wearsFullSet(player) && !isShieldActive(player) && !isCoolingDown(player);
    }

    public static boolean isCoolingDown(Player player) {
        Long until = COOLDOWN_UNTIL.get(player.getUUID());
        return until != null && System.currentTimeMillis() < until;
    }

    /**
     * Activates the Magma Shield when allowed. Returns true only when a new shield started.
     * The cooldown is stored as a wall-clock end timestamp against the player's data record,
     * so it survives server restarts, reconnects and piece swaps (shortcut: it is not shared
     * between players and a death does not clear it, matching "a restart must not bypass it").
     */
    public static boolean tryActivate(Player player) {
        if (!canActivate(player)) {
            return false;
        }
        long now = now(player);
        SHIELD_END.put(player.getUUID(), now + SHIELD_DURATION_TICKS);
        setCooldown(player, System.currentTimeMillis() + SHIELD_COOLDOWN_TICKS * 50L);
        return true;
    }

    /** Wall-clock (epoch millis) cooldown end, persisted right away so a restart cannot bypass it. */
    private static void setCooldown(Player player, long epochMillis) {
        COOLDOWN_UNTIL.put(player.getUUID(), epochMillis);
        com.jarda.lifesteal.data.PlayerDataManager manager = com.jarda.lifesteal.LifeSteal.getPlayerDataManager();
        if (manager != null) {
            manager.setMagmaShieldCooldownUntil(player.getUUID(), epochMillis);
        }
    }

    static void endShield(UUID id) {
        SHIELD_END.remove(id);
    }

    /** Fire damage with an active shield: fully negated. */
    public static boolean isFireDamage(DamageSource source) {
        return source.is(DamageTypeTags.IS_FIRE);
    }

    /** Damage factor the Magma Shield applies: 0 for fire, 0.7 (30% reduction) otherwise. */
    public static float damageFactor(DamageSource source) {
        return isFireDamage(source) ? 0.0f : OTHER_DAMAGE_FACTOR;
    }

    /**
     * Marks the entity as "damage reduction in progress" so the recursion inside the reduction
     * cannot double-process the hit; server-side only, the damage mixin never runs on the client.
     */
    public static boolean startGuarded(Entity entity) {
        return GUARDED.add(entity.getId());
    }

    /** Releases the guard installed by {@link #startGuarded(Entity)}. */
    public static void endGuarded(Entity entity) {
        GUARDED.remove(entity.getId());
    }

    /**
     * Melee attackers burn for 3 s. Projectile shooters are never ignited just because they
     * fired an arrow; arrows entering the shield area are ignited by {@link #ignitePassingArrows}
     * and vanilla flaming-arrow behavior then applies at impact.
     */
    public static void igniteAttacker(DamageSource source, Entity victim) {
        Entity direct = source.getDirectEntity();
        if (direct instanceof AbstractArrow) {
            return;
        }
        LivingEntity attacker = getAttacker(source);
        if (attacker == null || attacker == victim || attacker.isAlliedTo(victim)) {
            return;
        }
        attacker.igniteForTicks(ATTACKER_IGNITE_TICKS);
    }

    /**
     * Ignores (matches) every arrow flying through the shield area around the wearer for 3 s.
     * The arrow keeps its direction, velocity and flight: it is not stopped, deflected or
     * removed, and a flaming arrow still ignites its target on impact through vanilla code.
     * The area is derived from the wearer's position because the box accessors are final.
     */
    private static void ignitePassingArrows(Player player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        Vec3 center = player.position();
        AABB area = new AABB(
                center.x - ARROW_SCAN_RADIUS, center.y - ARROW_SCAN_RADIUS, center.z - ARROW_SCAN_RADIUS,
                center.x + ARROW_SCAN_RADIUS, center.y + ARROW_SCAN_RADIUS + 1.0D, center.z + ARROW_SCAN_RADIUS);
        List<? extends AbstractArrow> arrows = level.getEntities(
                EntityTypeTest.forClass(AbstractArrow.class),
                arrow -> arrow.isAlive() && arrow != (Entity) player);
        for (AbstractArrow arrow : arrows) {
            if (area.contains(arrow.position())) {
                arrow.igniteForTicks(ATTACKER_IGNITE_TICKS);
            }
        }
    }

    /**
     * Resolves the entity that hit the player: the direct entity when it is a living melee
     * attacker, otherwise the shooter of a projectile.
     */
    public static LivingEntity getAttacker(DamageSource source) {
        Entity direct = source.getDirectEntity();
        if (direct instanceof LivingEntity living) {
            return living;
        }
        Entity entity = source.getEntity();
        return entity instanceof LivingEntity living ? living : null;
    }
}