package com.jarda.lifesteal.event;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.jarda.lifesteal.LifeSteal;
import com.jarda.lifesteal.config.CustomItemConfig;
import com.jarda.lifesteal.item.FireNegritEnchanting;
import com.jarda.lifesteal.item.LavaFishingItems;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Behavioural tests for the FireNegrit armor abilities: the default Fire Protection level
 * stored on fresh pieces and its anvil upgrade, Lava Adaptation while the full set is worn,
 * Magma Shield activation/cooldown rules, and the damage rules applied while it is up.
 */
class FireNegritAbilitiesTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        bindItems();
    }

    private static void bindItems() {
        DataComponentMap commonComponents = DataComponents.COMMON_ITEM_COMPONENTS;
        for (Item item : List.of(Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE,
                Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS, Items.DIAMOND_BOOTS,
                Items.ENCHANTED_BOOK, Items.FISHING_ROD)) {
            Holder.Reference<Item> holder = (Holder.Reference<Item>) item.builtInRegistryHolder();
            if (holder != null) {
                holder.bindComponents(commonComponents);
            }
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        FireNegritEnchanting.setRegistryAccess(null); // unit tests run without a server registry
        Constructor<CustomItemConfig> constructor = CustomItemConfig.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        CustomItemConfig customItemConfig = constructor.newInstance();
        Method generateDefaults = CustomItemConfig.class.getDeclaredMethod("generateDefaults");
        generateDefaults.setAccessible(true);
        generateDefaults.invoke(customItemConfig);
        Field field = LifeSteal.class.getDeclaredField("customItemConfig");
        field.setAccessible(true);
        field.set(null, customItemConfig);
    }

    // ---------- Fire Protection level (enchantment, not a potion) ----------

    @Test
    void everyPieceShipsAndUpgradesItsFireProtectionLevel() {
        ItemStack helmet = LavaFishingItems.createFireNegritHelmet();
        assertEquals(2, FireNegritEnchanting.storedLevel(helmet),
                "Fire Protection II is the default on a fresh piece");

        ItemStack upgraded = helmet.copy();
        FireNegritEnchanting.storeLevel(upgraded, 3);
        assertEquals(3, FireNegritEnchanting.storedLevel(upgraded), "the stored level is upgradeable");

        assertEquals(3, FireNegritEnchanting.nextLevel(2, 2), "II + II book = III");
        assertEquals(2, FireNegritEnchanting.nextLevel(2, 1), "a weaker book keeps the current level");
        assertEquals(4, FireNegritEnchanting.nextLevel(2, 4), "a stronger book replaces the level");
        assertEquals(4, FireNegritEnchanting.nextLevel(3, 3), "III + III book = IV");
        assertEquals(4, FireNegritEnchanting.nextLevel(4, 3), "IV is the maximum");
        assertEquals(0, FireNegritEnchanting.nextLevel(1, 0), "a book without the level does nothing");

        ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
        ItemStack result = FireNegritEnchanting.anvilUpgrade(helmet, book, 2, 0);
        assertTrue(result.isEmpty() || FireNegritEnchanting.storedLevel(result) > 2,
                "anvil combine must grow the stored level");
        assertTrue(FireNegritEnchanting.anvilUpgrade(helmet, ItemStack.EMPTY, 2, 0).isEmpty(),
                "no book means no upgrade");
    }

    @Test
    void fireProtectionAndRegularProtectionCoexistOnTheSamePiece() {
        ItemStack piece = LavaFishingItems.createFireNegritHelmet();
        ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);

        // Protection applied first: the default Fire Protection II must not be discarded
        ItemStack withProtection = FireNegritEnchanting.anvilUpgrade(piece, book, 0, 3);
        assertEquals(2, FireNegritEnchanting.storedLevel(withProtection), "the default Fire Protection II survives");
        assertEquals(3, FireNegritEnchanting.storedProtectionLevel(withProtection), "regular Protection was applied");

        ItemStack withBoth = FireNegritEnchanting.anvilUpgrade(withProtection, book, 2, 0);
        assertEquals(3, FireNegritEnchanting.storedLevel(withBoth), "Fire Protection grows to III");
        assertEquals(3, FireNegritEnchanting.storedProtectionLevel(withBoth), "Protection III is not discarded");

        // a book that would only lower an enchantment improves nothing at all
        ItemStack lowered = FireNegritEnchanting.anvilUpgrade(withBoth, book, 1, 1);
        assertTrue(lowered.isEmpty(), "a weaker book produces no anvil result");

        // Protection alone also works on a fresh piece
        ItemStack protectionOnly = FireNegritEnchanting.anvilUpgrade(piece, book, 0, 4);
        assertEquals(2, FireNegritEnchanting.storedLevel(protectionOnly), "Fire Protection II is still there");
        assertEquals(4, FireNegritEnchanting.storedProtectionLevel(protectionOnly), "regular Protection IV applied");
    }

    // ---------- Full set detection ----------

    @Test
    void fullSetRequiresAllFourPieces() {
        ServerPlayer full = playerWithArmor(LavaFishingItems.createFireNegritHelmet(),
                LavaFishingItems.createFireNegritChestplate(), LavaFishingItems.createFireNegritLeggings(),
                LavaFishingItems.createFireNegritBoots());
        assertTrue(FireNegritAbilities.wearsFullSet(full));

        ServerPlayer partial = playerWithArmor(LavaFishingItems.createFireNegritHelmet(),
                LavaFishingItems.createFireNegritChestplate(), LavaFishingItems.createFireNegritLeggings(),
                new ItemStack(Items.DIAMOND_BOOTS));
        assertFalse(FireNegritAbilities.wearsFullSet(partial), "a swapped piece removes the set bonus");
    }

    // ---------- Lava Adaptation ----------

    @Test
    void lavaAdaptationAppliesWhileInLavaAndStopsOnRemoval() {
        ServerPlayer player = playerWithArmor(LavaFishingItems.createFireNegritHelmet(),
                LavaFishingItems.createFireNegritChestplate(), LavaFishingItems.createFireNegritLeggings(),
                LavaFishingItems.createFireNegritBoots());
        when(player.isInLava()).thenReturn(true);
        when(player.isSwimming()).thenReturn(false, true);
        when(player.isInWater()).thenReturn(false);

        FireNegritAbilities.tickPlayer(player);
        verify(player).setSwimming(true);
        verify(player, times(2)).addEffect(any(MobEffectInstance.class), any());
        verify(player, never()).removeEffect(MobEffects.DOLPHINS_GRACE);

        // piece removed while standing in lava: adaptation stops immediately
        when(player.getItemBySlot(any(EquipmentSlot.class))).thenReturn(ItemStack.EMPTY);
        FireNegritAbilities.tickPlayer(player);
        verify(player).removeEffect(MobEffects.DOLPHINS_GRACE);
        verify(player).removeEffect(MobEffects.NIGHT_VISION);
        verify(player).setSwimming(false);
    }

    @Test
    void partialSetDoesNotAdapt() {
        ServerPlayer player = playerWithArmor(LavaFishingItems.createFireNegritHelmet(),
                LavaFishingItems.createFireNegritChestplate(), LavaFishingItems.createFireNegritLeggings(),
                new ItemStack(Items.DIAMOND_BOOTS));
        when(player.isInLava()).thenReturn(true);
        FireNegritAbilities.tickPlayer(player);
        verify(player, never()).addEffect(any(MobEffectInstance.class), any());
    }

    // ---------- Magma Shield activation ----------

    @Test
    void shieldActivatesOnlyWithFullSetAndThenCoolsDown() {
        ServerPlayer player = playerWithArmor(LavaFishingItems.createFireNegritHelmet(),
                LavaFishingItems.createFireNegritChestplate(), LavaFishingItems.createFireNegritLeggings(),
                LavaFishingItems.createFireNegritBoots());

        assertTrue(FireNegritAbilities.tryActivate(player), "sneak + right-click with the full set activates");
        assertTrue(FireNegritAbilities.isShieldActive(player));
        assertTrue(FireNegritAbilities.isCoolingDown(player), "a 6-minute cooldown follows activation");
        assertFalse(FireNegritAbilities.tryActivate(player), "cooldown blocks a second activation");

        ServerPlayer bare = mock(ServerPlayer.class);
        when(bare.getItemBySlot(any(EquipmentSlot.class))).thenReturn(ItemStack.EMPTY);
        assertFalse(FireNegritAbilities.tryActivate(bare), "without the full set nothing happens");

        FireNegritAbilities.handleRemove(player);
        assertFalse(FireNegritAbilities.isShieldActive(player));
    }

    @Test
    void shieldEndsWhenTheSetIsBroken() {
        ServerPlayer full = playerWithArmor(LavaFishingItems.createFireNegritHelmet(),
                LavaFishingItems.createFireNegritChestplate(), LavaFishingItems.createFireNegritLeggings(),
                LavaFishingItems.createFireNegritBoots());
        assertTrue(FireNegritAbilities.tryActivate(full));

        when(full.getItemBySlot(any(EquipmentSlot.class))).thenReturn(ItemStack.EMPTY);
        assertFalse(FireNegritAbilities.isShieldActive(full), "removing a piece ends the shield at once");
    }

    // ---------- Damage rules ----------

    @Test
    void damageFactorNegatesFireAndReducesEverythingElse() {
        DamageSource fire = mock(DamageSource.class);
        when(fire.is(DamageTypeTags.IS_FIRE)).thenReturn(true);
        assertTrue(FireNegritAbilities.isFireDamage(fire));
        assertEquals(0f, FireNegritAbilities.damageFactor(fire), "fire damage is fully negated");

        DamageSource melee = mock(DamageSource.class);
        when(melee.is(DamageTypeTags.IS_FIRE)).thenReturn(false);
        assertFalse(FireNegritAbilities.isFireDamage(melee));
        assertEquals(0.7f, FireNegritAbilities.damageFactor(melee), "other damage is reduced by 30%");
    }

    @Test
    void meleeAttackerIsIgnitedButArrowShootersAreNeverIgnited() {
        Entity victim = mock(LivingEntity.class);
        when(victim.getId()).thenReturn(7);
        LivingEntity attacker = mock(LivingEntity.class);
        when(attacker.isAlliedTo(victim)).thenReturn(false);
        DamageSource melee = mock(DamageSource.class);
        when(melee.getDirectEntity()).thenReturn(attacker);
        when(melee.getEntity()).thenReturn(attacker);

        FireNegritAbilities.igniteAttacker(melee, victim);
        verify(attacker).igniteForTicks(FireNegritAbilities.ATTACKER_IGNITE_TICKS);
        verify(victim, never()).igniteForTicks(any(Integer.class));

        // Arrow impact: the projectile is not set on fire at hit time (the shield-area scan
        // already ignited it mid-flight, and vanilla applies the impact ignition), and its
        // shooter must never burn just for having fired it.
        AbstractArrow arrow = mock(AbstractArrow.class);
        Entity shooter = mock(LivingEntity.class);
        DamageSource shot = mock(DamageSource.class);
        when(shot.getDirectEntity()).thenReturn(arrow);
        when(shot.getEntity()).thenReturn(shooter);

        FireNegritAbilities.igniteAttacker(shot, victim);
        verify(arrow, never()).igniteForTicks(any(Integer.class));
        verify(shooter, never()).igniteForTicks(any(Integer.class));
    }

    @Test
    void arrowsFlyingThroughTheShieldAreaAreIgnitedWhileKeepingFlight() {
        ServerPlayer wearer = playerWithArmor(LavaFishingItems.createFireNegritHelmet(),
                LavaFishingItems.createFireNegritChestplate(), LavaFishingItems.createFireNegritLeggings(),
                LavaFishingItems.createFireNegritBoots());
        // Entity#getBoundingBox is final, so the scan area is built from position() in prod code
        ServerLevel level = mock(ServerLevel.class);
        when(wearer.level()).thenReturn(level);
        when(wearer.position()).thenReturn(net.minecraft.world.phys.Vec3.ZERO);

        AbstractArrow arrow = mock(AbstractArrow.class);
        when(arrow.position()).thenReturn(new net.minecraft.world.phys.Vec3(1.2D, 0.5D, 1.2D));
        AbstractArrow far = mock(AbstractArrow.class);
        when(far.position()).thenReturn(new net.minecraft.world.phys.Vec3(50.0D, 0.0D, 50.0D));
        when(level.getEntities(
                org.mockito.ArgumentMatchers.<net.minecraft.world.level.entity.EntityTypeTest<net.minecraft.world.entity.Entity, net.minecraft.world.entity.Entity>>any(),
                org.mockito.ArgumentMatchers.<java.util.function.Predicate<? super net.minecraft.world.entity.Entity>>any()))
                .thenAnswer(invocation -> java.util.List.of(arrow, far));

        assertTrue(FireNegritAbilities.tryActivate(wearer));
        FireNegritAbilities.tickPlayer(wearer);

        verify(arrow).igniteForTicks(FireNegritAbilities.ATTACKER_IGNITE_TICKS);
        verify(far, never()).igniteForTicks(any(Integer.class));
        // the arrow is not stopped, deflected or removed: its motion is untouched and it keeps flying
        verify(arrow, never()).setDeltaMovement(org.mockito.ArgumentMatchers.any(net.minecraft.world.phys.Vec3.class));
        verify(arrow, never()).setDeltaMovement(org.mockito.ArgumentMatchers.anyDouble(), org.mockito.ArgumentMatchers.anyDouble(), org.mockito.ArgumentMatchers.anyDouble());
    }

    // ---------- helpers ----------

    private static ServerPlayer playerWithArmor(ItemStack head, ItemStack chest, ItemStack legs,
            ItemStack feet) {
        ServerPlayer player = mock(ServerPlayer.class);
        when(player.getUUID()).thenReturn(UUID.randomUUID());
        when(player.getItemBySlot(EquipmentSlot.HEAD)).thenReturn(head);
        when(player.getItemBySlot(EquipmentSlot.CHEST)).thenReturn(chest);
        when(player.getItemBySlot(EquipmentSlot.LEGS)).thenReturn(legs);
        when(player.getItemBySlot(EquipmentSlot.FEET)).thenReturn(feet);
        ServerLevel level = mock(ServerLevel.class);
        when(level.getGameTime()).thenReturn(200L);
        when(player.level()).thenReturn(level);
        return player;
    }
}